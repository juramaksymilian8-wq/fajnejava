package pl.fajnejava;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Ustawienia launchera (settings.json). */
public final class Settings {
    private static final Path FILE = Dirs.ROOT.resolve("settings.json");
    public int ramMb = 4096;
    public boolean autoJoin = true;
    public boolean closeOnLaunch = false;
    public boolean showConsole = false;
    public String instance = Instance.DEFAULT_ID;
    public boolean discordRpc = true;
    public String discordAppId = "";

    public static Settings load() {
        Settings s = new Settings();
        try {
            if (Files.exists(FILE)) {
                Map<String, Object> m = Json.obj(Json.parse(Files.readString(FILE)));
                s.ramMb = (int) Json.num(m, "ramMb", s.ramMb);
                if (m.containsKey("autoJoin")) s.autoJoin = Json.bool(m, "autoJoin");
                s.closeOnLaunch = Json.bool(m, "closeOnLaunch");
                s.showConsole = Json.bool(m, "showConsole");
                if (Json.str(m, "instance") != null) s.instance = Json.str(m, "instance");
                if (m.containsKey("discordRpc")) s.discordRpc = Json.bool(m, "discordRpc");
                if (Json.str(m, "discordAppId") != null) s.discordAppId = Json.str(m, "discordAppId");
            }
        } catch (Exception ignored) {}
        return s;
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ramMb", (long) ramMb);
        m.put("autoJoin", autoJoin);
        m.put("closeOnLaunch", closeOnLaunch);
        m.put("showConsole", showConsole);
        m.put("instance", instance);
        m.put("discordRpc", discordRpc);
        m.put("discordAppId", discordAppId);
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, Json.write(m));
        } catch (Exception ignored) {}
    }
}
