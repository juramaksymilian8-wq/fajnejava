package pl.fajnejava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Wyszukiwanie i instalowanie modów z Modrinth (Fabric 1.20.2). */
public final class Modrinth {
    private static final String API = "https://api.modrinth.com/v2";
    private static final Path INDEX = Dirs.GAME.resolve("mods").resolve(".modrinth.json");

    public record Hit(String id, String slug, String title, String author, String description, long downloads, String iconUrl) {}

    private Modrinth() {}

    public static List<Hit> search(String query, int offset) throws IOException {
        String facets = "[[\"versions:" + Installer.MC + "\"],[\"categories:fabric\"],[\"project_type:mod\"]]";
        String url = API + "/search?limit=20&offset=" + offset + "&index=" + (query.isBlank() ? "downloads" : "relevance")
                + "&query=" + Net.enc(query) + "&facets=" + Net.enc(facets);
        Map<String, Object> r = Json.obj(Json.parse(Net.get(url)));
        List<Hit> out = new ArrayList<>();
        for (Object o : Json.arr(r, "hits")) {
            Map<String, Object> h = Json.obj(o);
            out.add(new Hit(Json.str(h, "project_id"), Json.str(h, "slug"), Json.str(h, "title"), Json.str(h, "author"),
                    Json.str(h, "description"), Json.num(h, "downloads", 0), Json.str(h, "icon_url")));
        }
        return out;
    }

    /** Instaluje mod i wymagane zależności. Zwraca listę zainstalowanych nazw. */
    public static List<String> install(String projectId) throws IOException {
        List<String> done = new ArrayList<>();
        install(projectId, new HashSet<>(), done, true);
        return done;
    }

    private static void install(String projectId, Set<String> seen, List<String> done, boolean top) throws IOException {
        if (!seen.add(projectId)) return;
        Map<String, Object> idx = index();
        if (!top && idx.containsKey(projectId) && Files.exists(modsDir().resolve(Json.str(Json.obj(idx, projectId), "file")))) return;
        if (projectId.equals("P7dR8mSH")) return; // Fabric API jest już w paczce
        String url = API + "/project/" + projectId + "/version?game_versions=" + Net.enc("[\"" + Installer.MC + "\"]")
                + "&loaders=" + Net.enc("[\"fabric\"]");
        List<Object> versions = Json.arr(Json.parse(Net.get(url)));
        if (versions.isEmpty()) throw new IOException("Brak wersji tego moda dla Fabric " + Installer.MC);
        Map<String, Object> v = Json.obj(versions.get(0));
        for (Object o : versions) { // preferuj wydanie stabilne
            Map<String, Object> c = Json.obj(o);
            if ("release".equals(Json.str(c, "version_type"))) { v = c; break; }
        }
        Map<String, Object> file = null;
        for (Object o : Json.arr(v, "files")) {
            Map<String, Object> f = Json.obj(o);
            if (file == null || Json.bool(f, "primary")) file = f;
        }
        if (file == null) throw new IOException("Mod nie ma pliku do pobrania");
        String name = Json.str(file, "filename");
        String sha1 = Json.str(Json.obj(file, "hashes"), "sha1");
        // usuń starą wersję tego moda
        if (idx.containsKey(projectId)) {
            String old = Json.str(Json.obj(idx, projectId), "file");
            if (old != null && !old.equals(name)) {
                Files.deleteIfExists(modsDir().resolve(old));
                Files.deleteIfExists(modsDir().resolve(old + ".disabled"));
            }
        }
        Net.download(Json.str(file, "url"), modsDir().resolve(name), sha1);
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("file", name);
        e.put("version", Json.str(v, "version_number"));
        idx.put(projectId, e);
        saveIndex(idx);
        done.add(name);
        for (Object o : Json.arr(v, "dependencies")) {
            Map<String, Object> d = Json.obj(o);
            if ("required".equals(Json.str(d, "dependency_type")) && Json.str(d, "project_id") != null) {
                install(Json.str(d, "project_id"), seen, done, false);
            }
        }
    }

    public static boolean isInstalled(String projectId) {
        Map<String, Object> idx = index();
        if (!idx.containsKey(projectId)) return false;
        String f = Json.str(Json.obj(idx, projectId), "file");
        return f != null && (Files.exists(modsDir().resolve(f)) || Files.exists(modsDir().resolve(f + ".disabled")));
    }

    public static void uninstall(String projectId) throws IOException {
        Map<String, Object> idx = index();
        if (!idx.containsKey(projectId)) return;
        String f = Json.str(Json.obj(idx, projectId), "file");
        Files.deleteIfExists(modsDir().resolve(f));
        Files.deleteIfExists(modsDir().resolve(f + ".disabled"));
        idx.remove(projectId);
        saveIndex(idx);
    }

    /** Usuwa wpis z indeksu, gdy plik usunięto ręcznie. */
    public static void forgetFile(String fileName) {
        Map<String, Object> idx = index();
        String base = fileName.replace(".disabled", "");
        idx.entrySet().removeIf(e -> base.equals(Json.str(Json.obj(e.getValue()), "file")));
        saveIndex(idx);
    }

    private static Path modsDir() { return Dirs.GAME.resolve("mods"); }

    private static Map<String, Object> index() {
        try {
            if (Files.exists(INDEX)) return Json.obj(Json.parse(Files.readString(INDEX)));
        } catch (Exception ignored) {}
        return new LinkedHashMap<>();
    }

    private static void saveIndex(Map<String, Object> idx) {
        try {
            Files.createDirectories(INDEX.getParent());
            Files.writeString(INDEX, Json.write(idx));
        } catch (Exception ignored) {}
    }

    public static String formatDownloads(long n) {
        if (n >= 1_000_000) return String.format("%.1f mln", n / 1_000_000.0).replace('.', ',');
        if (n >= 1_000) return String.format("%.0f tys.", n / 1_000.0);
        return String.valueOf(n);
    }
}
