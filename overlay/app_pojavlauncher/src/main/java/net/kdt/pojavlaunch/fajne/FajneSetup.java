package net.kdt.pojavlaunch.fajne;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.util.Log;
import android.widget.Toast;

import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.modloaders.FabricVersion;
import net.kdt.pojavlaunch.modloaders.FabriclikeUtils;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * FajneJava: przy starcie przygotowuje gotowy profil Fabric 1.20.2 z modami
 * (Easyfajne, Fabric API) i serwerem fajnemc.pl.
 */
public final class FajneSetup {
    private static final String TAG = "FajneJava";
    public static final String PROFILE_KEY = "fajnejava";
    private static final String PROFILE_NAME = "FajneJava 1.20.2";
    private static final String GAME_DIR = "fajnejava";
    private static final String MC_VERSION = "1.20.2";
    private static final String FALLBACK_LOADER = "0.16.10";
    private static final String PREF_VERSION_ID = "fajne_version_id";

    private static volatile boolean running = false;

    private FajneSetup() {}

    public static void run(Activity activity) {
        if (running) return;
        running = true;
        new Thread(() -> {
            boolean created = false;
            try {
                File gameDir = new File(Tools.DIR_GAME_HOME, GAME_DIR);
                copyAssets(activity.getAssets(), gameDir);
                created = ensureProfile(activity);
                if (created) {
                    activity.runOnUiThread(() -> {
                        Toast.makeText(activity, "FajneJava gotowe! Zaloguj się i kliknij Graj.", Toast.LENGTH_LONG).show();
                        if (!activity.isFinishing()) activity.recreate();
                    });
                }
            } catch (Throwable t) {
                Log.e(TAG, "Setup failed", t);
                activity.runOnUiThread(() -> Toast.makeText(activity,
                        "FajneJava: nie udało się przygotować profilu (" + t.getMessage() + "). Sprawdź internet i uruchom ponownie.",
                        Toast.LENGTH_LONG).show());
            } finally {
                running = false;
            }
        }, "FajneSetup").start();
    }

    /** Kopiuje mody i servers.dat z APK do folderu gry. Mody FajneJava są zawsze nadpisywane (aktualizacje). */
    private static void copyAssets(AssetManager am, File gameDir) throws Exception {
        File mods = new File(gameDir, "mods");
        if (!mods.isDirectory() && !mods.mkdirs()) throw new IllegalStateException("Brak dostępu do " + mods);
        String[] jars = am.list("fajne/mods");
        if (jars != null) {
            // usuń starsze wersje naszych modów
            File[] existing = mods.listFiles();
            if (existing != null) {
                for (File f : existing) {
                    String n = f.getName();
                    for (String jar : jars) {
                        String prefix = jar.replaceAll("-[0-9].*$", "");
                        if (n.startsWith(prefix + "-") && !n.equals(jar)) {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                        }
                    }
                }
            }
            for (String jar : jars) {
                File out = new File(mods, jar);
                if (!out.exists()) copy(am, "fajne/mods/" + jar, out);
            }
        }
        File servers = new File(gameDir, "servers.dat");
        if (!servers.exists()) copy(am, "fajne/servers.dat", servers);
        File options = new File(gameDir, "options.txt");
        if (!options.exists()) copy(am, "fajne/options.txt", options);
    }

    private static void copy(AssetManager am, String asset, File out) throws Exception {
        try (InputStream in = am.open(asset); OutputStream os = new FileOutputStream(out)) {
            byte[] buf = new byte[64 * 1024];
            int r;
            while ((r = in.read(buf)) > 0) os.write(buf, 0, r);
        }
    }

    /** @return true jeśli profil został utworzony teraz (trzeba odświeżyć ekran). */
    private static boolean ensureProfile(Activity activity) throws Exception {
        LauncherProfiles.load();
        SharedPreferences prefs = LauncherPreferences.DEFAULT_PREF;
        String versionId = prefs.getString(PREF_VERSION_ID, null);
        MinecraftProfile existing = LauncherProfiles.mainProfileJson.profiles.get(PROFILE_KEY);
        if (existing != null && versionId != null
                && new File(Tools.DIR_HOME_VERSION, versionId + "/" + versionId + ".json").exists()) {
            return false;
        }

        String loader = FALLBACK_LOADER;
        try {
            FabricVersion[] loaders = FabriclikeUtils.FABRIC_UTILS.downloadLoaderVersions(MC_VERSION);
            if (loaders != null) {
                for (FabricVersion v : loaders) {
                    if (v.stable) { loader = v.version; break; }
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Nie udało się pobrać listy loaderów, używam " + FALLBACK_LOADER, e);
        }

        String json = DownloadUtils.downloadString(FabriclikeUtils.FABRIC_UTILS.createJsonDownloadUrl(MC_VERSION, loader));
        versionId = new JSONObject(json).getString("id");
        File dir = new File(Tools.DIR_HOME_VERSION, versionId);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Brak dostępu do " + dir);
        Tools.write(new File(dir, versionId + ".json").getAbsolutePath(), json);

        MinecraftProfile p = existing != null ? existing : MinecraftProfile.createTemplate();
        p.name = PROFILE_NAME;
        p.lastVersionId = versionId;
        p.gameDir = GAME_DIR;
        p.icon = FabriclikeUtils.FABRIC_UTILS.getIconName();
        LauncherProfiles.mainProfileJson.profiles.put(PROFILE_KEY, p);
        LauncherProfiles.write();

        prefs.edit()
                .putString(PREF_VERSION_ID, versionId)
                .putString(LauncherPreferences.PREF_KEY_CURRENT_PROFILE, PROFILE_KEY)
                .apply();
        return true;
    }
}
