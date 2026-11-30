package pl.fajnejava;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Składa linię poleceń i uruchamia grę. */
public final class GameLauncher {
    private GameLauncher() {}

    public static List<String> command(Installer.Spec s, Account a, Settings st) throws Exception {
        Files.createDirectories(s.gameDir);
        Files.createDirectories(s.nativesDir);
        Map<String, Boolean> features = new HashMap<>();
        features.put("is_quick_play_multiplayer", st.autoJoin);

        Map<String, String> v = new HashMap<>();
        v.put("auth_player_name", a.name);
        v.put("version_name", s.versionId);
        v.put("game_directory", s.gameDir.toString());
        v.put("assets_root", Dirs.ASSETS.toString());
        v.put("assets_index_name", s.assetIndex);
        v.put("auth_uuid", a.uuid.replace("-", ""));
        v.put("auth_access_token", a.mcToken);
        v.put("clientid", "");
        v.put("auth_xuid", a.xuid == null ? "" : a.xuid);
        v.put("user_type", "msa");
        v.put("version_type", s.versionType == null ? "release" : s.versionType);
        v.put("natives_directory", s.nativesDir.toString());
        v.put("user_properties", "{}");
        v.put("auth_session", "token:" + a.mcToken + ":" + a.uuid.replace("-", ""));
        v.put("game_assets", Dirs.ASSETS.resolve("virtual").resolve("legacy").toString());
        v.put("launcher_name", "FajneJava");
        v.put("launcher_version", Main.VERSION);
        v.put("classpath", s.classpath.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator)));
        v.put("classpath_separator", File.pathSeparator);
        v.put("library_directory", Dirs.LIBRARIES.toString());
        v.put("quickPlayMultiplayer", "fajnemc.pl");

        List<String> cmd = new ArrayList<>();
        cmd.add(s.java.toString());
        cmd.add("-Xmx" + st.ramMb + "M");
        cmd.add("-Xms" + Math.min(1024, st.ramMb) + "M");
        cmd.add("-XX:+UseG1GC");
        cmd.add("-XX:+UnlockExperimentalVMOptions");
        cmd.add("-XX:G1NewSizePercent=20");
        cmd.add("-XX:MaxGCPauseMillis=50");
        cmd.add("-Dfile.encoding=UTF-8");
        expand(s.jvmArgs, features, v, cmd);
        cmd.add(s.mainClass);
        List<String> game = new ArrayList<>();
        expand(s.gameArgs, features, v, game);
        // gdy auto-wejście wyłączone - usuń ewentualne quickPlay
        if (!st.autoJoin) {
            for (int i = 0; i < game.size(); i++) {
                if (game.get(i).startsWith("--quickPlay")) { game.remove(i); if (i < game.size()) game.remove(i); i--; }
            }
        }
        cmd.addAll(game);
        return cmd;
    }

    private static void expand(List<Object> args, Map<String, Boolean> f, Map<String, String> v, List<String> out) {
        for (Object o : args) {
            if (o instanceof String s) out.add(sub(s, v));
            else if (o instanceof Map<?, ?>) {
                Map<String, Object> m = Json.obj(o);
                if (!Rules.allowed(Json.arr(m, "rules"), f)) continue;
                Object val = m.get("value");
                if (val instanceof String s) out.add(sub(s, v));
                else for (Object x : Json.arr(val)) out.add(sub(x.toString(), v));
            }
        }
    }

    private static String sub(String s, Map<String, String> v) {
        StringBuilder b = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            int st = s.indexOf("${", i);
            if (st < 0) { b.append(s, i, s.length()); break; }
            int en = s.indexOf('}', st);
            if (en < 0) { b.append(s, i, s.length()); break; }
            b.append(s, i, st);
            String k = s.substring(st + 2, en);
            b.append(v.getOrDefault(k, ""));
            i = en + 1;
        }
        return b.toString();
    }

    public static Process start(List<String> cmd) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(cmd.isEmpty() ? Dirs.GAME.toFile() : Dirs.GAME.toFile());
        pb.redirectErrorStream(true);
        return pb.start();
    }
}
