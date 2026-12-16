package pl.carrotharvester;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ustawienia moda, zapisywane w .minecraft/config/carrotharvester.json. */
public class CarrotConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("carrotharvester.json");

    /** Cena za jedną marchewkę. */
    public double pricePerCarrot = 1.0;
    /** Jak daleko (w poziomie) szukamy marchewek. */
    public int searchRadius = 16;
    /** Sadź nową marchewkę po zebraniu. */
    public boolean replant = true;
    /** Podnoś marchewki leżące na ziemi. */
    public boolean pickupDrops = true;
    /** Pokazuj panel ze statystykami na ekranie. */
    public boolean showHud = true;

    public static CarrotConfig load() {
        try {
            if (Files.exists(FILE)) {
                try (Reader reader = Files.newBufferedReader(FILE)) {
                    CarrotConfig cfg = GSON.fromJson(reader, CarrotConfig.class);
                    if (cfg != null) return cfg;
                }
            }
        } catch (Exception e) {
            System.err.println("[CarrotHarvester] Nie udało się wczytać ustawień: " + e);
        }
        return new CarrotConfig();
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception e) {
            System.err.println("[CarrotHarvester] Nie udało się zapisać ustawień: " + e);
        }
    }
}
