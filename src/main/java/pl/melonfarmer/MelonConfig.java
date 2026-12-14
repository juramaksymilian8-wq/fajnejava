package pl.melonfarmer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ustawienia moda, zapisywane w .minecraft/config/melonfarmer.json. */
public class MelonConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("melonfarmer.json");

    /** Cena za jeden plaster arbuza. */
    public double pricePerSlice = 2.0;
    /** Jak daleko (w poziomie) szukamy arbuzów. */
    public int searchRadius = 16;
    /** Automatycznie bierz siekierę z paska szybkiego wyboru do niszczenia arbuzów. */
    public boolean autoAxe = true;
    /** Podnoś plastry arbuza leżące na ziemi. */
    public boolean pickupDrops = true;
    /** Pokazuj panel ze statystykami na ekranie. */
    public boolean showHud = true;

    public static MelonConfig load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE)) {
                    MelonConfig cfg = GSON.fromJson(reader, MelonConfig.class);
                    if (cfg != null) return cfg;
                }
            }
        } catch (Exception e) {
            System.err.println("[MelonFarmer] Nie udało się wczytać ustawień: " + e);
        }
        return new MelonConfig();
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception e) {
            System.err.println("[MelonFarmer] Nie udało się zapisać ustawień: " + e);
        }
    }
}
