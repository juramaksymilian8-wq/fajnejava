package pl.fajnejava;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Instaluje Minecraft 1.20.2 + Fabric + Javę + mody FajneJava. */
public final class Installer {
    public static final String MC = "1.20.2";

    public interface Progress { void update(String text, double fraction); }

    /** Wszystko, czego potrzeba do uruchomienia gry. */
    public static final class Spec {
        public String mainClass;
        public final List<Path> classpath = new ArrayList<>();
        public final List<Object> jvmArgs = new ArrayList<>();
        public final List<Object> gameArgs = new ArrayList<>();
        public String assetIndex;
        public String versionId;
        public String versionType = "release";
        public Path java;
        public Path gameDir = Dirs.GAME;
    }

    private record Dl(String url, Path out, String sha1) {}

    private final Progress p;
    private final boolean deep;
    private final Instance inst;
    private final String mc;

    public Installer(Progress p, boolean deep) { this(Instance.defaultInstance(), p, deep); }

    public Installer(Instance inst, Progress p, boolean deep) {
        this.inst = inst; this.mc = inst.mc; this.p = p; this.deep = deep;
    }

    /** Lista wersji Minecraft (wydania) obsługiwanych przez Fabric. */
    public static List<String> fabricGameVersions() throws IOException {
        List<String> out = new ArrayList<>();
        for (Object o : Json.arr(Json.parse(Net.get("https://meta.fabricmc.net/v2/versions/game")))) {
            Map<String, Object> v = Json.obj(o);
            if (Json.bool(v, "stable")) out.add(Json.str(v, "version"));
        }
        return out;
    }

    public Spec install() throws Exception {
        p.update("Sprawdzam Minecraft " + mc + "…", 0.01);
        Map<String, Object> vanilla = vanillaJson();
        Map<String, Object> fabric = fabricJson();

        Spec s = new Spec();
        s.versionId = Json.str(fabric, "id");
        s.gameDir = inst.dir();
        s.mainClass = Json.str(fabric, "mainClass");
        s.assetIndex = Json.str(Json.obj(vanilla, "assetIndex"), "id");
        s.versionType = Json.str(vanilla, "type");

        List<Dl> dls = new ArrayList<>();
        Map<String, Path> libs = new LinkedHashMap<>();
        // Fabric najpierw - jego wersje bibliotek (np. ASM) mają pierwszeństwo
        for (Object o : Json.arr(fabric, "libraries")) {
            Map<String, Object> l = Json.obj(o);
            String name = Json.str(l, "name");
            String rel = mavenPath(name);
            String base = Json.str(l, "url");
            if (base == null) base = "https://maven.fabricmc.net/";
            if (!base.endsWith("/")) base += "/";
            Path out = Dirs.LIBRARIES.resolve(rel);
            dls.add(new Dl(base + rel, out, Json.str(l, "sha1")));
            libs.put(key(name), out);
        }
        for (Object o : Json.arr(vanilla, "libraries")) {
            Map<String, Object> l = Json.obj(o);
            if (!Rules.allowed(Json.arr(l, "rules"), Map.of())) continue;
            Map<String, Object> d = Json.obj(l, "downloads");
            if (d == null || d.get("artifact") == null) continue;
            Map<String, Object> a = Json.obj(d, "artifact");
            Path out = Dirs.LIBRARIES.resolve(Json.str(a, "path"));
            dls.add(new Dl(Json.str(a, "url"), out, Json.str(a, "sha1")));
            libs.putIfAbsent(key(Json.str(l, "name")), out);
        }
        Map<String, Object> client = Json.obj(Json.obj(vanilla, "downloads"), "client");
        Path clientJar = Dirs.VERSIONS.resolve(mc).resolve(mc + ".jar");
        dls.add(new Dl(Json.str(client, "url"), clientJar, Json.str(client, "sha1")));

        s.classpath.addAll(libs.values());
        s.classpath.add(clientJar);

        // argumenty: vanilla + fabric
        Map<String, Object> va = Json.obj(vanilla, "arguments");
        Map<String, Object> fa = Json.obj(fabric, "arguments");
        s.jvmArgs.addAll(Json.arr(va, "jvm"));
        s.gameArgs.addAll(Json.arr(va, "game"));
        if (fa != null) {
            s.jvmArgs.addAll(Json.arr(fa, "jvm"));
            s.gameArgs.addAll(Json.arr(fa, "game"));
        }

        runAll("Pobieram bibliotekę gry", dls, 0.02, 0.30);
        installAssets(Json.obj(vanilla, "assetIndex"));
        s.java = installJava(Json.str(Json.obj(vanilla, "javaVersion"), "component"));
        installGameFiles();
        p.update("Gotowe", 1.0);
        return s;
    }

    // ---------------------------------------------------------------- JSON wersji

    private Map<String, Object> vanillaJson() throws IOException {
        Path f = Dirs.VERSIONS.resolve(mc).resolve(mc + ".json");
        try {
            Map<String, Object> manifest = Json.obj(Json.parse(Net.get("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")));
            for (Object o : Json.arr(manifest, "versions")) {
                Map<String, Object> v = Json.obj(o);
                if (mc.equals(Json.str(v, "id"))) {
                    Net.download(Json.str(v, "url"), f, Json.str(v, "sha1"));
                    break;
                }
            }
        } catch (IOException e) {
            if (!Files.exists(f)) throw e; // brak internetu, ale mamy kopię
        }
        return Json.obj(Json.parse(Files.readString(f)));
    }

    private Map<String, Object> fabricJson() throws IOException {
        Path cache = Dirs.VERSIONS.resolve("fabric-" + mc + (inst.loaderVersion != null ? "-" + inst.loaderVersion : "") + ".json");
        try {
            String loader = inst.loaderVersion;
            if (loader == null) {
                List<Object> loaders = Json.arr(Json.parse(Net.get("https://meta.fabricmc.net/v2/versions/loader/" + mc)));
                for (Object o : loaders) {
                    Map<String, Object> l = Json.obj(Json.obj(o), "loader");
                    if (Json.bool(l, "stable")) { loader = Json.str(l, "version"); break; }
                }
                if (loader == null) loader = Json.str(Json.obj(Json.obj(loaders.get(0)), "loader"), "version");
            }
            String json = Net.get("https://meta.fabricmc.net/v2/versions/loader/" + mc + "/" + loader + "/profile/json");
            Files.createDirectories(cache.getParent());
            Files.writeString(cache, json);
        } catch (IOException e) {
            if (!Files.exists(cache)) throw e;
        }
        return Json.obj(Json.parse(Files.readString(cache)));
    }

    // ---------------------------------------------------------------- assety

    private void installAssets(Map<String, Object> idx) throws Exception {
        p.update("Pobieram listę zasobów…", 0.31);
        Path idxFile = Dirs.ASSETS.resolve("indexes").resolve(Json.str(idx, "id") + ".json");
        Net.download(Json.str(idx, "url"), idxFile, Json.str(idx, "sha1"));
        Map<String, Object> objects = Json.obj(Json.obj(Json.parse(Files.readString(idxFile))), "objects");
        List<Dl> dls = new ArrayList<>();
        for (Object o : objects.values()) {
            String h = Json.str(Json.obj(o), "hash");
            String sub = h.substring(0, 2) + "/" + h;
            dls.add(new Dl("https://resources.download.minecraft.net/" + sub, Dirs.ASSETS.resolve("objects").resolve(sub), h));
        }
        runAll("Pobieram dźwięki i tekstury", dls, 0.32, 0.75);
    }

    // ---------------------------------------------------------------- Java

    private Path installJava(String component) throws Exception {
        if (component == null) component = "java-runtime-gamma";
        if (component.equals("jre-legacy")) component = "java-runtime-gamma"; // stare wersje + Fabric działają na 17
        String platform = switch (Dirs.os()) {
            case "windows" -> Dirs.arm64() ? "windows-arm64" : "windows-x64";
            case "osx" -> Dirs.arm64() ? "mac-os-arm64" : "mac-os";
            default -> "linux";
        };
        Path home = Dirs.RUNTIME.resolve(component);
        Path marker = home.resolve(".fajnejava-ok");
        Path javaExe = home.resolve("bin").resolve(Dirs.os().equals("windows") ? "javaw.exe" : "java");
        if (Dirs.os().equals("osx")) javaExe = home.resolve("jre.bundle/Contents/Home/bin/java");
        if (!deep && Files.exists(marker) && Files.exists(javaExe)) return javaExe;

        p.update("Pobieram Javę (" + component + ")…", 0.76);
        Map<String, Object> all = Json.obj(Json.parse(Net.get(
                "https://launchermeta.mojang.com/v1/products/java-runtime/2ec0cc96c44e5a76b9c8b7c39df7210883d12871/all.json")));
        List<Object> entries = Json.arr(Json.obj(all, platform), component);
        if (entries.isEmpty()) throw new IOException("Brak Javy " + component + " dla " + platform);
        Map<String, Object> man = Json.obj(Json.obj(Json.obj(entries.get(0)), "manifest"));
        Map<String, Object> files = Json.obj(Json.obj(Json.parse(Net.get(Json.str(man, "url")))), "files");
        List<Dl> dls = new ArrayList<>();
        List<Path> exec = new ArrayList<>();
        for (Map.Entry<String, Object> e : files.entrySet()) {
            Map<String, Object> f = Json.obj(e.getValue());
            Path out = home.resolve(e.getKey());
            switch (String.valueOf(Json.str(f, "type"))) {
                case "directory" -> Files.createDirectories(out);
                case "file" -> {
                    Map<String, Object> raw = Json.obj(Json.obj(f, "downloads"), "raw");
                    dls.add(new Dl(Json.str(raw, "url"), out, Json.str(raw, "sha1")));
                    if (Json.bool(f, "executable")) exec.add(out);
                }
                default -> { /* linki pomijamy */ }
            }
        }
        runAll("Pobieram Javę", dls, 0.77, 0.95);
        for (Path x : exec) x.toFile().setExecutable(true);
        Files.writeString(marker, "ok");
        return javaExe;
    }

    // ---------------------------------------------------------------- mody i pliki gry

    private void installGameFiles() throws IOException {
        Path mods = inst.mods();
        Files.createDirectories(mods);
        Path servers = inst.dir().resolve("servers.dat");
        if (!Files.exists(servers)) copyRes("/bundled/servers.dat", servers);
        Path options = inst.dir().resolve("options.txt");
        if (!Files.exists(options)) copyRes("/bundled/options.txt", options);
        if (!inst.bundled) return;
        p.update("Kopiuję mody FajneJava…", 0.96);
        List<String> bundled = new ArrayList<>();
        try (InputStream in = Installer.class.getResourceAsStream("/bundled/mods/list.txt")) {
            if (in != null) for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R"))
                if (!l.isBlank()) bundled.add(l.trim());
        }
        for (String jar : bundled) {
            String prefix = jar.replaceAll("-[0-9].*$", "");
            try (var st = Files.list(mods)) {
                for (Path f : st.toList()) {
                    String n = f.getFileName().toString();
                    if ((n.startsWith(prefix + "-")) && !n.equals(jar) && !n.equals(jar + ".disabled")) Files.deleteIfExists(f);
                }
            }
            Path out = mods.resolve(jar);
            if (!Files.exists(out) && !Files.exists(mods.resolve(jar + ".disabled"))) copyRes("/bundled/mods/" + jar, out);
        }
    }

    public static boolean isBundled(String fileName) {
        try (InputStream in = Installer.class.getResourceAsStream("/bundled/mods/list.txt")) {
            if (in == null) return false;
            String base = fileName.replace(".disabled", "");
            for (String l : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R"))
                if (l.trim().equals(base)) return true;
        } catch (IOException ignored) {}
        return false;
    }

    private static void copyRes(String res, Path out) throws IOException {
        try (InputStream in = Installer.class.getResourceAsStream(res)) {
            if (in == null) return;
            Files.createDirectories(out.getParent());
            Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ---------------------------------------------------------------- pomocnicze

    private void runAll(String label, List<Dl> all, double from, double to) throws Exception {
        List<Dl> todo = new ArrayList<>();
        for (Dl d : all) if (deep || !Files.exists(d.out)) todo.add(d);
        if (todo.isEmpty()) { p.update(label + " - OK", to); return; }
        ExecutorService ex = Executors.newFixedThreadPool(8);
        AtomicInteger done = new AtomicInteger();
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Dl d : todo) fs.add(ex.submit(() -> {
                Net.download(d.url, d.out, d.sha1);
                int n = done.incrementAndGet();
                p.update(label + " (" + n + "/" + todo.size() + ")", from + (to - from) * n / todo.size());
                return null;
            }));
            for (Future<?> f : fs) f.get();
        } finally {
            ex.shutdownNow();
        }
    }

    /** "g.r.p:art:ver[:classifier]" -> g/r/p/art/ver/art-ver[-classifier].jar */
    static String mavenPath(String name) {
        String[] p = name.split(":");
        String file = p[1] + "-" + p[2] + (p.length > 3 ? "-" + p[3] : "") + ".jar";
        return p[0].replace('.', '/') + "/" + p[1] + "/" + p[2] + "/" + file;
    }

    /** klucz biblioteki bez wersji (grupa:artefakt[:klasyfikator]) */
    static String key(String name) {
        String[] p = name.split(":");
        return p[0] + ":" + p[1] + (p.length > 3 ? ":" + p[3] : "");
    }
}
