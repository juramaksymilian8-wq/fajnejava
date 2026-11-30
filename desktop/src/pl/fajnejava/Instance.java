package pl.fajnejava;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Instancja gry: wersja Minecraft + Fabric + własny folder (mody, światy, shadery). */
public final class Instance {
    public static final String DEFAULT_ID = "fajnejava";
    private static final Path DIR = Dirs.ROOT.resolve("instances");

    public String id;
    public String name;
    public String mc;
    public String loaderVersion; // null = najnowszy stabilny
    public String loader = "fabric"; // fabric | legacy-fabric | vanilla
    public boolean bundled;      // domyślna instancja FajneJava (Easyfajne itd.)
    public String pack;          // nazwa modpacka, jeśli z modpacka

    public Path dir() { return DEFAULT_ID.equals(id) ? Dirs.GAME : DIR.resolve(id); }
    public Path mods() { return dir().resolve("mods"); }
    public Path shaders() { return dir().resolve("shaderpacks"); }

    @Override public String toString() { return name + "  ·  " + mc + (loader.equals("fabric") ? "" : loader.equals("vanilla") ? " (vanilla)" : " (Legacy Fabric)"); }

    public boolean modded() { return !"vanilla".equals(loader); }

    /** Nazwa loadera w API Modrinth. */
    public String modrinthLoader() { return "legacy-fabric".equals(loader) ? "legacy-fabric" : "fabric"; }

    public static String loaderLabel(String l) {
        return switch (l) { case "legacy-fabric" -> "Legacy Fabric"; case "vanilla" -> "Vanilla (bez modów)"; default -> "Fabric"; };
    }

    public static Instance defaultInstance() {
        Instance i = new Instance();
        i.id = DEFAULT_ID;
        i.name = "FajneJava";
        i.mc = Installer.MC;
        i.bundled = true;
        return i;
    }

    public static List<Instance> list() {
        List<Instance> l = new ArrayList<>();
        l.add(defaultInstance());
        try {
            if (Files.isDirectory(DIR)) try (var st = Files.list(DIR)) {
                for (Path p : st.sorted().toList()) {
                    Instance i = read(p.resolve("instance.json"));
                    if (i != null) l.add(i);
                }
            }
        } catch (Exception ignored) {}
        return l;
    }

    public static Instance get(String id) {
        for (Instance i : list()) if (i.id.equals(id)) return i;
        return defaultInstance();
    }

    public static Instance create(String name, String mc, String loaderVersion, String pack) throws Exception {
        return create(name, mc, "fabric", loaderVersion, pack);
    }

    public static Instance create(String name, String mc, String loader, String loaderVersion, String pack) throws Exception {
        Instance i = new Instance();
        i.loader = loader;
        String base = name.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        if (base.isEmpty()) base = "instancja";
        String id = base;
        int n = 2;
        while (Files.exists(DIR.resolve(id)) || id.equals(DEFAULT_ID)) id = base + "-" + n++;
        i.id = id;
        i.name = name;
        i.mc = mc;
        i.loaderVersion = loaderVersion;
        i.pack = pack;
        Files.createDirectories(i.mods());
        i.save();
        return i;
    }

    public void save() throws Exception {
        if (DEFAULT_ID.equals(id)) return;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("mc", mc);
        m.put("loaderVersion", loaderVersion);
        m.put("pack", pack);
        m.put("loader", loader);
        Files.createDirectories(dir());
        Files.writeString(dir().resolve("instance.json"), Json.write(m));
    }

    public void delete() throws Exception {
        if (DEFAULT_ID.equals(id)) throw new IllegalStateException("Nie można usunąć głównej instancji FajneJava.");
        try (var st = Files.walk(dir())) {
            for (Path p : st.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }

    private static Instance read(Path f) {
        try {
            if (!Files.exists(f)) return null;
            Map<String, Object> m = Json.obj(Json.parse(Files.readString(f)));
            Instance i = new Instance();
            i.id = Json.str(m, "id");
            i.name = Json.str(m, "name");
            i.mc = Json.str(m, "mc");
            i.loaderVersion = Json.str(m, "loaderVersion");
            i.pack = Json.str(m, "pack");
            if (Json.str(m, "loader") != null) i.loader = Json.str(m, "loader");
            return i.id == null || i.mc == null ? null : i;
        } catch (Exception e) {
            return null;
        }
    }
}
