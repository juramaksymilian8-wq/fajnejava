package pl.fajnejava;

import java.io.IOException;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Logowanie Microsoft → Xbox Live → Minecraft (oficjalny klient Minecraft dla aplikacji). */
public final class Auth {
    private static final String CLIENT_ID = "00000000402b5328";
    private static final String SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";
    public static final String REDIRECT = "https://login.live.com/oauth20_desktop.srf";
    public static final String LOGIN_URL = "https://login.live.com/oauth20_authorize.srf?client_id=" + CLIENT_ID
            + "&response_type=code&scope=" + Net.enc(SCOPE) + "&redirect_uri=" + Net.enc(REDIRECT) + "&prompt=select_account";

    private static final Pattern CODE = Pattern.compile("[?&]code=([^&#\\s]+)");

    private Auth() {}

    /** Wyciąga kod z adresu strony po zalogowaniu (…oauth20_desktop.srf?code=M.C…). */
    public static String extractCode(String text) {
        if (text == null || !text.contains("oauth20_desktop.srf")) return null;
        Matcher m = CODE.matcher(text.trim());
        return m.find() ? java.net.URLDecoder.decode(m.group(1), java.nio.charset.StandardCharsets.UTF_8) : null;
    }

    public static Account loginWithCode(String code) throws IOException {
        return finish(msToken("authorization_code", "code", code));
    }

    public static Account refresh(Account a) throws IOException {
        if (a.msRefresh == null) throw new IOException("Brak tokenu odświeżania - zaloguj się ponownie.");
        Account n = finish(msToken("refresh_token", "refresh_token", a.msRefresh));
        return n;
    }

    private static String[] msToken(String grant, String key, String value) throws IOException {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("client_id", CLIENT_ID);
        f.put(key, value);
        f.put("grant_type", grant);
        f.put("redirect_uri", REDIRECT);
        f.put("scope", SCOPE);
        Map<String, Object> r = Json.obj(Json.parse(Net.postForm("https://login.live.com/oauth20_token.srf", f)));
        return new String[]{Json.str(r, "access_token"), Json.str(r, "refresh_token")};
    }

    private static Account finish(String[] ms) throws IOException {
        // Xbox Live
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("AuthMethod", "RPS");
        props.put("SiteName", "user.auth.xboxlive.com");
        props.put("RpsTicket", ms[0]);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("Properties", props);
        body.put("RelyingParty", "http://auth.xboxlive.com");
        body.put("TokenType", "JWT");
        Map<String, Object> xbl = Json.obj(Json.parse(Net.postJson("https://user.auth.xboxlive.com/user/authenticate", body)));

        // XSTS
        Map<String, Object> p2 = new LinkedHashMap<>();
        p2.put("SandboxId", "RETAIL");
        p2.put("UserTokens", List.of(Json.str(xbl, "Token")));
        Map<String, Object> b2 = new LinkedHashMap<>();
        b2.put("Properties", p2);
        b2.put("RelyingParty", "rp://api.minecraftservices.com/");
        b2.put("TokenType", "JWT");
        Map<String, Object> xsts;
        try {
            xsts = Json.obj(Json.parse(Net.postJson("https://xsts.auth.xboxlive.com/xsts/authorize", b2)));
        } catch (Net.HttpException e) {
            throw new IOException(xstsError(e), e);
        }
        String uhs = Json.str(Json.obj(Json.arr(Json.obj(xsts, "DisplayClaims"), "xui").get(0)), "uhs");

        // Minecraft
        Map<String, Object> b3 = new LinkedHashMap<>();
        b3.put("identityToken", "XBL3.0 x=" + uhs + ";" + Json.str(xsts, "Token"));
        Map<String, Object> mc = Json.obj(Json.parse(Net.postJson("https://api.minecraftservices.com/authentication/login_with_xbox", b3)));
        String token = Json.str(mc, "access_token");
        long expires = System.currentTimeMillis() + Json.num(mc, "expires_in", 86400) * 1000L;

        Map<String, Object> prof;
        try {
            prof = Json.obj(Json.parse(Net.get("https://api.minecraftservices.com/minecraft/profile", token)));
        } catch (Net.HttpException e) {
            if (e.code == 404) throw new IOException("To konto Microsoft nie ma kupionego Minecraft: Java Edition.");
            throw e;
        }
        Account a = new Account();
        a.name = Json.str(prof, "name");
        String id = Json.str(prof, "id");
        a.uuid = id.length() == 32 ? id.replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5") : id;
        a.xuid = xuid(Json.str(mc, "access_token"));
        a.mcToken = token;
        a.mcExpires = expires;
        a.msRefresh = ms[1];
        return a;
    }

    private static String xuid(String jwt) {
        try {
            String[] parts = jwt.split("\\.");
            Map<String, Object> m = Json.obj(Json.parse(new String(Base64.getUrlDecoder().decode(parts[1]))));
            String x = Json.str(m, "xuid");
            return x == null ? "" : x;
        } catch (Exception e) {
            return "";
        }
    }

    private static String xstsError(Net.HttpException e) {
        String b = e.body == null ? "" : e.body;
        if (b.contains("2148916233")) return "To konto Microsoft nie ma profilu Xbox. Zaloguj się raz na xbox.com i spróbuj ponownie.";
        if (b.contains("2148916235")) return "Xbox Live nie jest dostępny w Twoim kraju.";
        if (b.contains("2148916238")) return "Konto dziecka - dodaj je do rodziny Microsoft przez dorosłego.";
        return "Błąd logowania Xbox (" + e.code + ").";
    }
}
