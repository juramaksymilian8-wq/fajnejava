package pl.fajnejava;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Zalogowane konto Microsoft / Minecraft (account.json). */
public final class Account {
    private static final Path FILE = Dirs.ROOT.resolve("account.json");
    public String name;
    public String uuid;
    public String xuid = "";
    public String mcToken;
    public long mcExpires;
    public String msRefresh;

    public boolean tokenValid() {
        return mcToken != null && System.currentTimeMillis() < mcExpires - 5 * 60_000;
    }

    public static Account load() {
        try {
            if (!Files.exists(FILE)) return null;
            Map<String, Object> m = Json.obj(Json.parse(Files.readString(FILE)));
            Account a = new Account();
            a.name = Json.str(m, "name");
            a.uuid = Json.str(m, "uuid");
            a.xuid = Json.str(m, "xuid") == null ? "" : Json.str(m, "xuid");
            a.mcToken = Json.str(m, "mcToken");
            a.mcExpires = Json.num(m, "mcExpires", 0);
            a.msRefresh = Json.str(m, "msRefresh");
            return a.name == null ? null : a;
        } catch (Exception e) {
            return null;
        }
    }

    public void save() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("uuid", uuid);
        m.put("xuid", xuid);
        m.put("mcToken", mcToken);
        m.put("mcExpires", mcExpires);
        m.put("msRefresh", msRefresh);
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, Json.write(m));
        } catch (Exception ignored) {}
    }

    public static void delete() {
        try { Files.deleteIfExists(FILE); } catch (Exception ignored) {}
    }
}
