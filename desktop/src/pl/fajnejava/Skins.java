package pl.fajnejava;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Biblioteka skinów, podgląd i zmiana skina przez oficjalne API Minecrafta. */
public final class Skins {
    public static final Path DIR = Dirs.ROOT.resolve("skins");
    private static final String[] STARTER = {"Ametyst", "Gracz_Fajne", "Ognisty", "Lodowy", "Nocny", "Slonecznik"};

    public record Entry(String name, Path file, boolean slim) {}
    public record Current(String url, boolean slim) {}

    private Skins() {}

    /** Kopiuje startowe skiny przy pierwszym uruchomieniu. */
    public static void ensureStarter() {
        try {
            Files.createDirectories(DIR);
            for (String n : STARTER) {
                Path out = DIR.resolve(n + ".png");
                if (Files.exists(out) || Files.exists(DIR.resolve(".usuniete-" + n))) continue;
                try (InputStream in = Skins.class.getResourceAsStream("/bundled/skins/" + n + ".png")) {
                    if (in != null) Files.copy(in, out);
                }
            }
        } catch (IOException ignored) {}
    }

    public static List<Entry> library() {
        ensureStarter();
        List<Entry> l = new ArrayList<>();
        try (var st = Files.list(DIR)) {
            st.filter(p -> p.toString().toLowerCase().endsWith(".png")).sorted().forEach(p -> {
                String n = p.getFileName().toString().replaceAll("(?i)\\.png$", "");
                boolean slim = n.endsWith("_slim");
                l.add(new Entry(n.replaceAll("_slim$", "").replace('_', ' '), p, slim));
            });
        } catch (IOException ignored) {}
        return l;
    }

    public static void delete(Entry e) throws IOException {
        Files.deleteIfExists(e.file());
        String base = e.file().getFileName().toString().replaceAll("(?i)\\.png$", "");
        for (String s : STARTER) if (s.equals(base)) Files.writeString(DIR.resolve(".usuniete-" + s), "");
    }

    /** Sprawdza, czy obraz jest poprawnym skinem (64x64 lub 64x32). */
    public static BufferedImage validate(Path p) throws IOException {
        BufferedImage img = ImageIO.read(p.toFile());
        if (img == null) throw new IOException("To nie jest plik PNG.");
        if (img.getWidth() != 64 || (img.getHeight() != 64 && img.getHeight() != 32))
            throw new IOException("Skin musi mieć 64×64 lub 64×32 piksele (ten ma " + img.getWidth() + "×" + img.getHeight() + ").");
        return img;
    }

    public static Path importFile(Path src, boolean slim) throws IOException {
        validate(src);
        Files.createDirectories(DIR);
        String base = src.getFileName().toString().replaceAll("(?i)\\.png$", "").replaceAll("[^A-Za-z0-9_\\-]", "_");
        Path out = unique(base + (slim ? "_slim" : ""));
        Files.copy(src, out, StandardCopyOption.REPLACE_EXISTING);
        return out;
    }

    /** Pobiera skin dowolnego gracza po nicku (publiczne API Mojang). */
    public static Path fromPlayer(String nick) throws IOException {
        String uuid;
        try {
            uuid = Json.str(Json.obj(Json.parse(Net.get("https://api.mojang.com/users/profiles/minecraft/" + Net.enc(nick)))), "id");
        } catch (Net.HttpException e) {
            throw new IOException("Nie ma gracza o nicku " + nick + ".");
        }
        Map<String, Object> prof = Json.obj(Json.parse(Net.get("https://sessionserver.mojang.com/session/minecraft/profile/" + uuid)));
        for (Object o : Json.arr(prof, "properties")) {
            Map<String, Object> p = Json.obj(o);
            if (!"textures".equals(Json.str(p, "name"))) continue;
            Map<String, Object> tex = Json.obj(Json.parse(new String(Base64.getDecoder().decode(Json.str(p, "value")), StandardCharsets.UTF_8)));
            Map<String, Object> skin = Json.obj(Json.obj(tex, "textures"), "SKIN");
            if (skin == null) throw new IOException(nick + " ma domyślny skin.");
            boolean slim = skin.get("metadata") != null && "slim".equals(Json.str(Json.obj(skin, "metadata"), "model"));
            Path out = unique(nick.replaceAll("[^A-Za-z0-9_]", "_") + (slim ? "_slim" : ""));
            Files.createDirectories(DIR);
            Net.download(Json.str(skin, "url").replace("http://", "https://"), out, null);
            return out;
        }
        throw new IOException("Nie udało się odczytać skina gracza " + nick + ".");
    }

    private static Path unique(String base) {
        Path p = DIR.resolve(base + ".png");
        int i = 2;
        while (Files.exists(p)) p = DIR.resolve(base.replaceAll("_slim$", "") + "_" + (i++) + (base.endsWith("_slim") ? "_slim" : "") + ".png");
        return p;
    }

    // ------------------------------------------------------------ API Minecraft (wymaga zalogowania)

    public static Current current(String token) throws IOException {
        Map<String, Object> prof = Json.obj(Json.parse(Net.get("https://api.minecraftservices.com/minecraft/profile", token)));
        for (Object o : Json.arr(prof, "skins")) {
            Map<String, Object> s = Json.obj(o);
            if ("ACTIVE".equals(Json.str(s, "state")))
                return new Current(Json.str(s, "url").replace("http://", "https://"), "SLIM".equalsIgnoreCase(Json.str(s, "variant")));
        }
        return null;
    }

    /** Ustawia skin z pliku (multipart). */
    public static void upload(String token, Path png, boolean slim) throws IOException {
        validate(png);
        String boundary = "----FajneJava" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String head = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n"
                + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n";
        body.write(head.getBytes(StandardCharsets.UTF_8));
        body.write(Files.readAllBytes(png));
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.minecraftservices.com/minecraft/profile/skins"))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        try {
            HttpResponse<String> r = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 401) throw new IOException("Sesja wygasła - kliknij jeszcze raz.");
            if (r.statusCode() == 429) throw new IOException("Za często zmieniasz skin - odczekaj minutę.");
            if (r.statusCode() >= 300) throw new IOException("Minecraft odrzucił skin (HTTP " + r.statusCode() + ").");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Przerwano");
        }
    }

    // ------------------------------------------------------------ rysowanie podglądu

    /** Rysuje skin od przodu (16×32 "pikseli" skina) w skali s. */
    public static void drawFront(Graphics2D g, BufferedImage skin, boolean slim, int x, int y, int s) {
        if (skin == null) return;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        boolean legacy = skin.getHeight() == 32;
        int aw = slim ? 3 : 4;
        // nogi
        part(g, skin, 4, 20, 4, 12, x + 4 * s, y + 20 * s, s, false);
        part(g, skin, legacy ? 4 : 20, legacy ? 20 : 52, 4, 12, x + 8 * s, y + 20 * s, s, legacy);
        // tułów
        part(g, skin, 20, 20, 8, 12, x + 4 * s, y + 8 * s, s, false);
        // ręce
        part(g, skin, 44, 20, aw, 12, x + (4 - aw) * s, y + 8 * s, s, false);
        part(g, skin, legacy ? 44 : 36, legacy ? 20 : 52, aw, 12, x + 12 * s, y + 8 * s, s, legacy);
        // głowa
        part(g, skin, 8, 8, 8, 8, x + 4 * s, y, s, false);
        // warstwa zewnętrzna
        if (!legacy) {
            part(g, skin, 4, 36, 4, 12, x + 4 * s, y + 20 * s, s, false);
            part(g, skin, 4, 52, 4, 12, x + 8 * s, y + 20 * s, s, false);
            part(g, skin, 20, 36, 8, 12, x + 4 * s, y + 8 * s, s, false);
            part(g, skin, 44, 36, aw, 12, x + (4 - aw) * s, y + 8 * s, s, false);
            part(g, skin, 52, 52, aw, 12, x + 12 * s, y + 8 * s, s, false);
        }
        if (!legacy || hatHasTransparency(skin))
            part(g, skin, 40, 8, 8, 8, x + 4 * s - s / 4, y - s / 4, s + s / 16, false);
    }

    /** Jak w Minecrafcie: w starych skinach 64×32 całkiem nieprzezroczysta czapka jest ignorowana. */
    private static boolean hatHasTransparency(BufferedImage skin) {
        for (int yy = 0; yy < 16; yy++)
            for (int xx = 32; xx < 64; xx++)
                if ((skin.getRGB(xx, yy) >>> 24) < 128) return true;
        return false;
    }

    private static void part(Graphics2D g, BufferedImage skin, int u, int v, int w, int h, int x, int y, int s, boolean mirror) {
        BufferedImage sub = skin.getSubimage(u, v, w, h);
        if (mirror) g.drawImage(sub, x + w * s, y, -w * s, h * s, null);
        else g.drawImage(sub, x, y, w * s, h * s, null);
    }

    public static BufferedImage load(Path p) {
        try { return ImageIO.read(p.toFile()); } catch (Exception e) { return null; }
    }

    public static BufferedImage load(String url) {
        try { return ImageIO.read(URI.create(url).toURL()); } catch (Exception e) { return null; }
    }
}
