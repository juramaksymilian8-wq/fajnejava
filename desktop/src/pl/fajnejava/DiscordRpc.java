package pl.fajnejava;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Discord Rich Presence przez lokalne IPC Discorda (bez dodatkowych bibliotek). */
public final class DiscordRpc implements Closeable {
    private interface Pipe { void write(byte[] b) throws IOException; byte[] read(int n) throws IOException; void close() throws IOException; }

    private Pipe pipe;

    /** Łączy się z działającym Discordem. Zwraca null, jeśli Discord nie działa. */
    public static DiscordRpc connect(String clientId) {
        if (clientId == null || !clientId.matches("\\d{15,25}")) return null;
        for (int i = 0; i < 10; i++) {
            try {
                Pipe p = open(i);
                if (p == null) continue;
                DiscordRpc r = new DiscordRpc();
                r.pipe = p;
                Map<String, Object> hs = new LinkedHashMap<>();
                hs.put("v", 1L);
                hs.put("client_id", clientId);
                r.send(0, hs);
                r.receive();
                return r;
            } catch (Exception ignored) {}
        }
        return null;
    }

    private static Pipe open(int i) throws IOException {
        if (Dirs.os().equals("windows")) {
            RandomAccessFile f;
            try { f = new RandomAccessFile("\\\\.\\pipe\\discord-ipc-" + i, "rw"); } catch (IOException e) { return null; }
            return new Pipe() {
                public void write(byte[] b) throws IOException { f.write(b); }
                public byte[] read(int n) throws IOException { byte[] b = new byte[n]; f.readFully(b); return b; }
                public void close() throws IOException { f.close(); }
            };
        }
        String base = System.getenv("XDG_RUNTIME_DIR");
        if (base == null) base = System.getenv("TMPDIR");
        if (base == null) base = "/tmp";
        Path sock = Path.of(base, "discord-ipc-" + i);
        if (!Files.exists(sock)) return null;
        SocketChannel ch = SocketChannel.open(StandardProtocolFamily.UNIX);
        ch.connect(UnixDomainSocketAddress.of(sock));
        return new Pipe() {
            public void write(byte[] b) throws IOException { ByteBuffer bb = ByteBuffer.wrap(b); while (bb.hasRemaining()) ch.write(bb); }
            public byte[] read(int n) throws IOException { ByteBuffer bb = ByteBuffer.allocate(n); while (bb.hasRemaining()) if (ch.read(bb) < 0) throw new IOException("EOF"); return bb.array(); }
            public void close() throws IOException { ch.close(); }
        };
    }

    private void send(int op, Object payload) throws IOException {
        byte[] json = Json.write(payload).getBytes(StandardCharsets.UTF_8);
        ByteBuffer b = ByteBuffer.allocate(8 + json.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(op).putInt(json.length).put(json);
        pipe.write(b.array());
    }

    private String receive() throws IOException {
        ByteBuffer h = ByteBuffer.wrap(pipe.read(8)).order(ByteOrder.LITTLE_ENDIAN);
        h.getInt();
        int len = h.getInt();
        return new String(pipe.read(len), StandardCharsets.UTF_8);
    }

    /** Ustawia status „Gra w …”. */
    public void setActivity(String details, String state, long startMillis) {
        try {
            Map<String, Object> ts = new LinkedHashMap<>();
            ts.put("start", startMillis / 1000);
            Map<String, Object> assets = new LinkedHashMap<>();
            assets.put("large_image", "logo");
            assets.put("large_text", "FajneJava " + Main.VERSION);
            Map<String, Object> btn = new LinkedHashMap<>();
            btn.put("label", "Pobierz FajneJava");
            btn.put("url", "https://github.com/juramaksymilian8-wq/fajnejava/releases");
            Map<String, Object> act = new LinkedHashMap<>();
            act.put("details", details);
            act.put("state", state);
            act.put("timestamps", ts);
            act.put("assets", assets);
            act.put("buttons", List.of(btn));
            Map<String, Object> args = new LinkedHashMap<>();
            args.put("pid", ProcessHandle.current().pid());
            args.put("activity", act);
            Map<String, Object> cmd = new LinkedHashMap<>();
            cmd.put("cmd", "SET_ACTIVITY");
            cmd.put("args", args);
            cmd.put("nonce", UUID.randomUUID().toString());
            send(1, cmd);
            receive();
        } catch (Exception ignored) {}
    }

    @Override public void close() {
        try { pipe.close(); } catch (Exception ignored) {}
    }
}
