package pl.fajnejava;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Reguły z plików wersji Minecraft (system, architektura, funkcje). */
public final class Rules {
    private Rules() {}

    public static boolean allowed(List<Object> rules, Map<String, Boolean> features) {
        if (rules == null || rules.isEmpty()) return true;
        boolean result = false;
        for (Object o : rules) {
            Map<String, Object> r = Json.obj(o);
            if (matches(r, features)) result = "allow".equals(Json.str(r, "action"));
        }
        return result;
    }

    private static boolean matches(Map<String, Object> r, Map<String, Boolean> features) {
        Map<String, Object> os = Json.obj(r, "os");
        if (os != null) {
            String name = Json.str(os, "name");
            if (name != null && !name.equals(Dirs.os())) return false;
            String arch = Json.str(os, "arch");
            if (arch != null) {
                boolean x86 = System.getProperty("os.arch").contains("86") && !System.getProperty("os.arch").contains("64");
                if (arch.equals("x86") && !x86) return false;
            }
            String ver = Json.str(os, "version");
            if (ver != null && !Pattern.compile(ver).matcher(System.getProperty("os.version")).find()) return false;
        }
        Map<String, Object> f = Json.obj(r, "features");
        if (f != null) {
            for (Map.Entry<String, Object> e : f.entrySet()) {
                boolean want = Boolean.TRUE.equals(e.getValue());
                if (features.getOrDefault(e.getKey(), false) != want) return false;
            }
        }
        return true;
    }
}
