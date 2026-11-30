package pl.fajnejava;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.StringJoiner;

/** Proste HTTP: GET/POST, pobieranie plików z weryfikacją SHA-1. */
public final class Net {
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20))
            .build();
    private static final String UA = "juramaksymilian8-wq/fajnejava/" + Main.VERSION + " (github.com/juramaksymilian8-wq/fajnejava)";

    private Net() {}

    public static String get(String url) throws IOException {
        return send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA).GET(), null);
    }

    public static String get(String url, String bearer) throws IOException {
        return send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA)
                .header("Authorization", "Bearer " + bearer).GET(), null);
    }

    public static String postJson(String url, Object body) throws IOException {
        return send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA)
                .header("Content-Type", "application/json").header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body))), url);
    }

    public static String postForm(String url, Map<String, String> form) throws IOException {
        StringJoiner j = new StringJoiner("&");
        form.forEach((k, v) -> j.add(enc(k) + "=" + enc(v)));
        return send(HttpRequest.newBuilder(URI.create(url)).header("User-Agent", UA)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(j.toString())), url);
    }

    public static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private static String send(HttpRequest.Builder rb, String label) throws IOException {
        try {
            HttpResponse<String> r = HTTP.send(rb.timeout(Duration.ofSeconds(60)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (r.statusCode() >= 300) throw new HttpException(r.statusCode(), r.body());
            return r.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Przerwano", e);
        }
    }

    public static final class HttpException extends IOException {
        public final int code;
        public final String body;
        HttpException(int code, String body) {
            super("HTTP " + code + (body == null || body.isBlank() ? "" : ": " + body.substring(0, Math.min(300, body.length()))));
            this.code = code;
            this.body = body;
        }
    }

    /** Pobiera plik, jeśli go brak albo sha1 się nie zgadza. Ponawia 3 razy. */
    public static void download(String url, Path out, String sha1) throws IOException {
        if (Files.exists(out) && (sha1 == null || sha1.equalsIgnoreCase(sha1(out)))) return;
        Files.createDirectories(out.getParent());
        IOException last = null;
        for (int attempt = 0; attempt < 3; attempt++) {
            Path tmp = out.resolveSibling(out.getFileName() + "." + Thread.currentThread().getId() + ".part");
            try {
                HttpResponse<InputStream> r = HTTP.send(HttpRequest.newBuilder(URI.create(url))
                        .header("User-Agent", UA).timeout(Duration.ofMinutes(5)).GET().build(),
                        HttpResponse.BodyHandlers.ofInputStream());
                if (r.statusCode() >= 300) throw new IOException("HTTP " + r.statusCode() + " dla " + url);
                try (InputStream in = r.body()) {
                    Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
                }
                if (sha1 != null && !sha1.equalsIgnoreCase(sha1(tmp))) throw new IOException("Zła suma SHA-1: " + url);
                try {
                    Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException moveErr) {
                    if (!Files.exists(out)) throw moveErr; // inny wątek zdążył zapisać ten sam plik
                    Files.deleteIfExists(tmp);
                }
                return;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Przerwano", e);
            } catch (IOException e) {
                last = e;
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
            }
        }
        throw last;
    }

    public static String sha1(Path p) throws IOException {
        try (InputStream in = Files.newInputStream(p)) {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] buf = new byte[1 << 16];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            return HexFormat.of().formatHex(md.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }
}
