package pl.farmhelper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ustawienia moda, zapisywane w .minecraft/config/farmhelper.json. */
public class FarmConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("farmhelper.json");

    /** Zbieraj dojrzałe marchewki. */
    public boolean harvestCarrots = true;
    /** Zbieraj arbuzy. */
    public boolean harvestMelons = true;
    /** Cena za jedną marchewkę. */
    public double pricePerCarrot = 1.0;
    /** Cena za jeden plaster arbuza. */
    public double pricePerSlice = 2.0;
    /** Jak daleko (w poziomie) szukamy plonów. */
    public int searchRadius = 16;
    /** Sadź nową marchewkę po zebraniu. */
    public boolean replant = true;
    /** Bierz siekierę z paska do niszczenia arbuzów. */
    public boolean autoAxe = true;
    /** Podnoś plony leżące na ziemi. */
    public boolean pickupDrops = true;
    /** Pokazuj panel ze statystykami na ekranie. */
    public boolean showHud = true;

    public static FarmConfig load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE)) {
                    FarmConfig cfg = GSON.fromJson(reader, FarmConfig.class);
                    if (cfg != null) return cfg;
                }
            }
        } catch (Exception e) {
            System.err.println("[FarmHelper] Nie udało się wczytać ustawień: " + e);
        }
        return new FarmConfig();
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception e) {
            System.err.println("[FarmHelper] Nie udało się zapisać ustawień: " + e);
        }
    }
}
