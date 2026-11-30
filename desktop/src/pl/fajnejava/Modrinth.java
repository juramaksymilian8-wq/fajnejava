package pl.fajnejava;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Modrinth: wyszukiwanie i instalacja modów, shaderów i modpacków (Fabric). */
public final class Modrinth {
    private static final String API = "https://api.modrinth.com/v2";
    public static final String FABRIC_API = "P7dR8mSH";
    public static final String IRIS = "YL57xq9U";
    public static final String SODIUM = "AANobbMI";
    public static final String KEO = "keo-optimized";
    public static final String LEGACY_FABRIC_API = "legacy-fabric-api";

    public enum Type {
        MOD("mod", "fabric"), MODPACK("modpack", "fabric"), SHADER("shader", "iris");
        final String projectType, category;
        Type(String pt, String cat) { projectType = pt; category = cat; }
    }

    public record Hit(String id, String slug, String title, String author, String description, long downloads, String iconUrl) {}

    public interface Progress { void update(String text, double fraction); }

    private Modrinth() {}

    // ------------------------------------------------------------ wyszukiwanie

    public static List<Hit> search(Type type, String query, String mc, int offset) throws IOException {
        return search(type, query, mc, null, offset);
    }

    public static List<Hit> search(Type type, String query, String mc, String loader, int offset) throws IOException {
        String cat = type == Type.SHADER || loader == null ? type.category : loader;
        StringBuilder f = new StringBuilder("[[\"project_type:" + type.projectType + "\"],[\"categories:" + cat + "\"]");
        if (mc != null) f.append(",[\"versions:").append(mc).append("\"]");
        f.append("]");
        String url = API + "/search?limit=20&offset=" + offset + "&index=" + (query.isBlank() ? "downloads" : "relevance")
                + "&query=" + Net.enc(query) + "&facets=" + Net.enc(f.toString());
        Map<String, Object> r = Json.obj(Json.parse(Net.get(url)));
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(r, "hits")) {
            Map<String, Object> h = Json.obj(o);
            out.add(new Hit(Json.str(h, "project_id"), Json.str(h, "slug"), Json.str(h, "title"), Json.str(h, "author"),
                    Json.str(h, "description"), Json.num(h, "downloads", 0), Json.str(h, "icon_url")));
        }
        return out;
    }

    /** Zgodność: mody dla głównej instancji. */
    public static List<Hit> search(String query, int offset) throws IOException {
        return search(Type.MOD, query, Installer.MC, offset);
    }

    private static Map<String, Object> bestVersion(String projectId, String mc, String loader) throws IOException {
        String url = API + "/project/" + projectId + "/version?"
                + (mc != null ? "game_versions=" + Net.enc("[\"" + mc + "\"]") + "&" : "")
                + (loader != null ? "loaders=" + Net.enc("[\"" + loader + "\"]") : "");
        List<Object> versions = Json.arr(Json.parse(Net.get(url)));
        if (versions.isEmpty()) return null;
        for (Object o : versions) {
            Map<String, Object> c = Json.obj(o);
            if ("release".equals(Json.str(c, "version_type"))) return c;
        }
        return Json.obj(versions.get(0));
    }

    private static Map<String, Object> primaryFile(Map<String, Object> v) {
        Map<String, Object> file = null;
        for (Object o : Json.arr(v, "files")) {
            Map<String, Object> f = Json.obj(o);
            if (file == null || Json.bool(f, "primary")) file = f;
        }
        return file;
    }

    // ------------------------------------------------------------ mody i shadery

    public static List<String> install(String projectId) throws IOException { return install(Instance.defaultInstance(), projectId); }
    public static boolean isInstalled(String projectId) { return isInstalled(Instance.defaultInstance(), projectId); }
    public static void uninstall(String projectId) throws IOException { uninstall(Instance.defaultInstance(), projectId); }
    public static void forgetFile(String fileName) { forgetFile(Instance.defaultInstance(), fileName); }

    /** Instaluje mod z wymaganymi zależnościami do instancji. */
    public static List<String> install(Instance inst, String projectId) throws IOException {
        List<String> done = new ArrayList<>();
        install(inst, projectId, new HashSet<>(), done, true, Type.MOD);
        return done;
    }

    /** Instaluje shader do instancji i dokłada Iris + Sodium. */
    public static List<String> installShader(Instance inst, String projectId) throws IOException {
        List<String> done = new ArrayList<>();
        install(inst, projectId, new HashSet<>(), done, true, Type.SHADER);
        if (!"fabric".equals(inst.loader)) throw new IOException("Shadery (Iris) działają tylko z Fabric.");
        if (!isInstalled(inst, IRIS)) done.addAll(install(inst, IRIS));
        if (!isInstalled(inst, SODIUM)) done.addAll(install(inst, SODIUM));
        return done;
    }

    private static void install(Instance inst, String projectId, Set<String> seen, List<String> done, boolean top, Type type) throws IOException {
        if (!seen.add(projectId)) return;
        if (projectId.equals(FABRIC_API) && inst.bundled) return; // już w paczce FajneJava
        if (projectId.equals(FABRIC_API) && "legacy-fabric".equals(inst.loader)) projectId = LEGACY_FABRIC_API;
        Map<String, Object> idx = index(inst);
        if (!top && idx.containsKey(projectId) && Files.exists(targetDir(inst, idx, projectId).resolve(Json.str(Json.obj(idx, projectId), "file")))) return;
        if (!inst.modded()) throw new IOException("Ta wersja jest bez modów (vanilla). Utwórz wersję z Fabric.");
        Map<String, Object> v = bestVersion(projectId, inst.mc, type == Type.SHADER ? null : inst.modrinthLoader());
        if (v == null && type == Type.SHADER) v = bestVersion(projectId, null, null); // shadery zwykle działają na wielu wersjach
        if (v == null) throw new IOException("Brak wersji dla Fabric " + inst.mc);
        Map<String, Object> file = primaryFile(v);
        if (file == null) throw new IOException("Brak pliku do pobrania");
        String name = Json.str(file, "filename");
        Path dir = type == Type.SHADER ? inst.shaders() : inst.mods();
        if (idx.containsKey(projectId)) {
            String old = Json.str(Json.obj(idx, projectId), "file");
            if (old != null && !old.equals(name)) {
                Files.deleteIfExists(dir.resolve(old));
                Files.deleteIfExists(dir.resolve(old + ".disabled"));
            }
        }
        Net.download(Json.str(file, "url"), dir.resolve(safeName(name)), Json.str(Json.obj(file, "hashes"), "sha1"));
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("file", safeName(name));
        e.put("type", type.projectType);
        e.put("version", Json.str(v, "version_number"));
        idx.put(projectId, e);
        saveIndex(inst, idx);
        done.add(name);
        if (type == Type.MOD) {
            for (Object o : Json.arr(v, "dependencies")) {
                Map<String, Object> d = Json.obj(o);
                if ("required".equals(Json.str(d, "dependency_type")) && Json.str(d, "project_id") != null)
                    install(inst, Json.str(d, "project_id"), seen, done, false, Type.MOD);
            }
        }
    }

    private static Path targetDir(Instance inst, Map<String, Object> idx, String projectId) {
        return "shader".equals(Json.str(Json.obj(idx, projectId), "type")) ? inst.shaders() : inst.mods();
    }

    public static boolean isInstalled(Instance inst, String projectId) {
        Map<String, Object> idx = index(inst);
        if (!idx.containsKey(projectId)) return false;
        String f = Json.str(Json.obj(idx, projectId), "file");
        Path d = targetDir(inst, idx, projectId);
        return f != null && (Files.exists(d.resolve(f)) || Files.exists(d.resolve(f + ".disabled")));
    }

    public static void uninstall(Instance inst, String projectId) throws IOException {
        Map<String, Object> idx = index(inst);
        if (!idx.containsKey(projectId)) return;
        Path d = targetDir(inst, idx, projectId);
        String f = Json.str(Json.obj(idx, projectId), "file");
        Files.deleteIfExists(d.resolve(f));
        Files.deleteIfExists(d.resolve(f + ".disabled"));
        idx.remove(projectId);
        saveIndex(inst, idx);
    }

    public static void forgetFile(Instance inst, String fileName) {
        Map<String, Object> idx = index(inst);
        String base = fileName.replace(".disabled", "");
        idx.entrySet().removeIf(e -> base.equals(Json.str(Json.obj(e.getValue()), "file")));
        saveIndex(inst, idx);
    }

    private static Path indexFile(Instance inst) { return inst.mods().resolve(".modrinth.json"); }

    private static Map<String, Object> index(Instance inst) {
        try {
            Path f = indexFile(inst);
            if (Files.exists(f)) return Json.obj(Json.parse(Files.readString(f)));
        } catch (Exception ignored) {}
        return new LinkedHashMap<>();
    }

    private static void saveIndex(Instance inst, Map<String, Object> idx) {
        try {
            Files.createDirectories(inst.mods());
            Files.writeString(indexFile(inst), Json.write(idx));
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------ modpacki (.mrpack)

    /** Instaluje modpack jako nową instancję. */
    public static Instance installModpack(String projectId, String title, Progress p) throws Exception {
        p.update("Szukam wersji modpacka…", 0.02);
        Map<String, Object> v = bestVersion(projectId, null, "fabric");
        if (v == null) throw new IOException("Ten modpack nie ma wersji dla Fabric.");
        Path pack = downloadPack(v);
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            Map<String, Object> index = readIndex(zip);
            Map<String, Object> deps = Json.obj(index, "dependencies");
            String mc = Json.str(deps, "minecraft");
            String loader = Json.str(deps, "fabric-loader");
            if (mc == null || loader == null) throw new IOException("Ten modpack nie jest dla Fabric.");
            Instance inst = Instance.create(title, mc, loader, title);
            applyPack(zip, index, inst, p, true);
            return inst;
        } finally {
            Files.deleteIfExists(pack);
        }
    }

    /** Dodaje mody z Keo Optimized (dla wersji instancji) do istniejącej instancji. */
    public static List<String> addKeoOptimized(Instance inst, Progress p) throws Exception {
        if (!"fabric".equals(inst.loader)) throw new IOException("Keo Optimized działa tylko z Fabric (1.20+).");
        p.update("Szukam Keo Optimized dla " + inst.mc + "…", 0.02);
        Map<String, Object> v = bestVersion(KEO, inst.mc, "fabric");
        if (v == null) throw new IOException("Keo Optimized nie ma wersji dla Minecraft " + inst.mc + ".");
        Path pack = downloadPack(v);
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            return applyPack(zip, readIndex(zip), inst, p, false);
        } finally {
            Files.deleteIfExists(pack);
        }
    }

    private static Path downloadPack(Map<String, Object> v) throws IOException {
        Map<String, Object> f = primaryFile(v);
        if (f == null) throw new IOException("Modpack nie ma pliku .mrpack");
        Path tmp = Files.createTempFile("fajnejava-pack", ".mrpack");
        Files.deleteIfExists(tmp);
        Net.download(Json.str(f, "url"), tmp, Json.str(Json.obj(f, "hashes"), "sha1"));
        return tmp;
    }

    private static Map<String, Object> readIndex(ZipFile zip) throws IOException {
        ZipEntry e = zip.getEntry("modrinth.index.json");
        if (e == null) throw new IOException("Uszkodzony modpack (brak modrinth.index.json)");
        try (InputStream in = zip.getInputStream(e)) {
            return Json.obj(Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        }
    }

    private static List<String> applyPack(ZipFile zip, Map<String, Object> index, Instance inst, Progress p, boolean overwriteConfigs) throws Exception {
        Path root = inst.dir().toAbsolutePath().normalize();
        List<String> names = new ArrayList<>();
        List<Object[]> todo = new ArrayList<>();
        for (Object o : Json.arr(index, "files")) {
            Map<String, Object> f = Json.obj(o);
            Map<String, Object> env = Json.obj(f, "env");
            if (env != null && "unsupported".equals(Json.str(env, "client"))) continue;
            Path out = root.resolve(Json.str(f, "path")).normalize();
            if (!out.startsWith(root)) continue; // ochrona przed ../
            List<Object> urls = Json.arr(f, "downloads");
            if (urls.isEmpty()) continue;
            if (inst.bundled && out.getFileName().toString().startsWith("fabric-api-")) continue;
            todo.add(new Object[]{urls.get(0).toString(), out, Json.str(Json.obj(f, "hashes"), "sha1")});
            names.add(out.getFileName().toString());
        }
        ExecutorService ex = Executors.newFixedThreadPool(6);
        AtomicInteger n = new AtomicInteger();
        try {
            List<Future<?>> fs = new ArrayList<>();
            for (Object[] t : todo) fs.add(ex.submit(() -> {
                Net.download((String) t[0], (Path) t[1], (String) t[2]);
                int k = n.incrementAndGet();
                p.update("Pobieram mody (" + k + "/" + todo.size() + ")", 0.05 + 0.85 * k / Math.max(1, todo.size()));
                return null;
            }));
            for (Future<?> f : fs) f.get();
        } finally {
            ex.shutdownNow();
        }
        // zapamiętaj, które projekty Modrinth przyszły z paczki (żeby nie dublować np. Iris/Sodium)
        Map<String, Object> idx = index(inst);
        java.util.regex.Pattern pid = java.util.regex.Pattern.compile("/data/([A-Za-z0-9]{8})/versions/");
        for (Object[] t : todo) {
            java.util.regex.Matcher m = pid.matcher((String) t[0]);
            Path out = (Path) t[1];
            String rel = root.relativize(out).toString().replace('\\', '/');
            if (!m.find() || !(rel.startsWith("mods/") || rel.startsWith("shaderpacks/"))) continue;
            String projectId = m.group(1);
            Map<String, Object> old = idx.containsKey(projectId) ? Json.obj(idx, projectId) : null;
            String oldFile = old == null ? null : Json.str(old, "file");
            String newFile = out.getFileName().toString();
            if (oldFile != null && !oldFile.equals(newFile)) Files.deleteIfExists(out.getParent().resolve(oldFile));
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("file", newFile);
            e.put("type", rel.startsWith("shaderpacks/") ? "shader" : "mod");
            idx.put(projectId, e);
        }
        saveIndex(inst, idx);
        p.update("Kopiuję ustawienia modpacka…", 0.93);
        for (String prefix : new String[]{"overrides/", "client-overrides/"}) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                if (e.isDirectory() || !e.getName().startsWith(prefix)) continue;
                Path out = root.resolve(e.getName().substring(prefix.length())).normalize();
                if (!out.startsWith(root)) continue;
                if (!overwriteConfigs && Files.exists(out)) continue;
                if (out.getFileName().toString().equals("options.txt") && Files.exists(out)) continue;
                Files.createDirectories(out.getParent());
                try (InputStream in = zip.getInputStream(e)) {
                    Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        p.update("Gotowe", 1.0);
        return names;
    }

    private static String safeName(String n) { return n.replace("/", "_").replace("\\", "_").replace("..", "_"); }

    public static String formatDownloads(long n) {
        if (n >= 1_000_000) return String.format("%.1f mln", n / 1_000_000.0).replace('.', ',');
        if (n >= 1_000) return String.format("%.0f tys.", n / 1_000.0);
        return String.valueOf(n);
    }
}
