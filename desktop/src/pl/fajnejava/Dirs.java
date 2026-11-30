package pl.fajnejava;

import java.nio.file.Path;
import java.util.Locale;

/** Foldery launchera. Windows: %APPDATA%\.fajnejava, inne: ~/.fajnejava */
public final class Dirs {
    public static final Path ROOT;
    static {
        String override = System.getProperty("fajnejava.dir");
        if (override != null) ROOT = Path.of(override);
        else {
            String appdata = System.getenv("APPDATA");
            ROOT = (appdata != null && os().equals("windows")) ? Path.of(appdata, ".fajnejava")
                    : Path.of(System.getProperty("user.home"), ".fajnejava");
        }
    }
    public static final Path VERSIONS = ROOT.resolve("versions");
    public static final Path LIBRARIES = ROOT.resolve("libraries");
    public static final Path ASSETS = ROOT.resolve("assets");
    public static final Path RUNTIME = ROOT.resolve("runtime");
    public static final Path GAME = ROOT.resolve("game");
    public static final Path NATIVES = ROOT.resolve("natives");

    private Dirs() {}

    public static String os() {
        String n = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        if (n.contains("win")) return "windows";
        if (n.contains("mac")) return "osx";
        return "linux";
    }

    public static boolean arm64() {
        String a = System.getProperty("os.arch").toLowerCase(Locale.ROOT);
        return a.contains("aarch64") || a.contains("arm64");
    }
}
