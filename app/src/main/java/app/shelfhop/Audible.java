package app.shelfhop;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Talks to Amazon and Audible the same way Audible's own apps do: the user signs in
 * on Amazon's own page, ShelfHop registers itself as one of their devices, then reads
 * the library from each country store. Nothing goes through any other server.
 *
 * There is no public Audible API. These are the endpoints that open-source tools for
 * Audible libraries use; Audible can change them at any time.
 */
final class Audible {
    // The device profile ShelfHop registers as. Amazon only lets known Audible app
    // types sign in this way; this is the one open-source Audible tools use.
    static final String DEVICE_TYPE = "A2CZJZGLK2JJVM";
    static final String APP_VERSION = "4.60";
    static final String OS_VERSION = "26.2";
    static final String SOFTWARE_VERSION = "46000856";

    static final String RESPONSE_GROUPS =
            "contributors,media,product_attrs,product_desc,series,percent_complete,is_finished";

    private Audible() {}

    // ---------------------------------------------------------------- account

    /** One registered sign-in. Stored only on the device, encrypted (see Vault). */
    static final class Account {
        String serial;
        String home;            // market code the user signed in with
        String name = "";
        String adpToken;
        String privateKey;
        String refreshToken;
        String accessToken;
        long accessExpires;     // epoch ms
        String deviceName = "";

        JSONObject toJson() throws JSONException {
            return new JSONObject()
                    .put("serial", serial).put("home", home).put("name", name)
                    .put("adp", adpToken).put("key", privateKey)
                    .put("refresh", refreshToken).put("access", accessToken)
                    .put("expires", accessExpires).put("device", deviceName);
        }

        static Account fromJson(JSONObject o) {
            Account a = new Account();
            a.serial = o.optString("serial");
            a.home = o.optString("home", "us");
            a.name = o.optString("name");
            a.adpToken = o.optString("adp");
            a.privateKey = o.optString("key");
            a.refreshToken = o.optString("refresh");
            a.accessToken = o.optString("access");
            a.accessExpires = o.optLong("expires");
            a.deviceName = o.optString("device");
            return a;
        }

        String label() {
            Market m = Market.byCode(home);
            return (name.isEmpty() ? "Audible account" : name) + " · " + m.flag + " amazon." + m.domain;
        }
    }

    // ---------------------------------------------------------------- sign-in

    /** What the sign-in page needs to remember until Amazon sends the user back. */
    static final class Login {
        String serial;
        String verifier;
        String url;
        Market market;
    }

    static Login startLogin(Market m) {
        Login l = new Login();
        l.market = m;
        l.serial = randomSerial();
        byte[] v = new byte[32];
        new SecureRandom().nextBytes(v);
        l.verifier = b64url(v);
        String challenge = b64url(sha256(l.verifier.getBytes(StandardCharsets.US_ASCII)));
        String[] p = {
                "openid.oa2.response_type", "code",
                "openid.oa2.code_challenge_method", "S256",
                "openid.oa2.code_challenge", challenge,
                "openid.return_to", "https://www.amazon." + m.domain + "/ap/maplanding",
                "openid.assoc_handle", "amzn_audible_ios_" + m.code,
                "openid.identity", "http://specs.openid.net/auth/2.0/identifier_select",
                "pageId", "amzn_audible_ios",
                "accountStatusPolicy", "P1",
                "openid.claimed_id", "http://specs.openid.net/auth/2.0/identifier_select",
                "openid.mode", "checkid_setup",
                "openid.ns.oa2", "http://www.amazon.com/ap/ext/oauth/2",
                "openid.oa2.client_id", "device:" + clientId(l.serial),
                "openid.ns.pape", "http://specs.openid.net/extensions/pape/1.0",
                "marketPlaceId", m.id,
                "openid.oa2.scope", "device_auth_access",
                "forceMobileLayout", "true",
                "openid.ns", "http://specs.openid.net/auth/2.0",
                "openid.pape.max_auth_age", "0",
        };
        l.url = "https://www.amazon." + m.domain + "/ap/signin?" + Http.form(p);
        return l;
    }

    /** Amazon's landing page after sign-in carries the one-time code in its address. */
    static String codeFromUrl(String url) {
        if (url == null || !url.contains("openid.oa2.authorization_code=")) return null;
        try {
            String q = URI.create(url).getRawQuery();
            if (q == null) return null;
            for (String part : q.split("&")) {
                int eq = part.indexOf('=');
                if (eq > 0 && part.substring(0, eq).equals("openid.oa2.authorization_code")) {
                    return java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8");
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Swaps the one-time code for this device's own keys. */
    static Account register(Login l, String code) throws IOException {
        try {
            JSONObject reg = new JSONObject()
                    .put("domain", "Device")
                    .put("app_version", APP_VERSION)
                    .put("device_serial", l.serial)
                    .put("device_type", DEVICE_TYPE)
                    .put("device_name", "%FIRST_NAME%%FIRST_NAME_POSSESSIVE_STRING%"
                            + "%DUPE_STRATEGY_1ST%ShelfHop")
                    .put("os_version", OS_VERSION)
                    .put("software_version", SOFTWARE_VERSION)
                    .put("device_model", "iPhone")
                    .put("app_name", "Audible");
            JSONObject auth = new JSONObject()
                    .put("client_id", clientId(l.serial))
                    .put("authorization_code", code)
                    .put("code_verifier", l.verifier)
                    .put("code_algorithm", "SHA-256")
                    .put("client_domain", "DeviceLegacy");
            JSONObject body = new JSONObject()
                    .put("requested_token_type", new JSONArray()
                            .put("bearer").put("mac_dms").put("website_cookies")
                            .put("store_authentication_cookie"))
                    .put("cookies", new JSONObject()
                            .put("website_cookies", new JSONArray())
                            .put("domain", ".amazon." + l.market.domain))
                    .put("registration_data", reg)
                    .put("auth_data", auth)
                    .put("requested_extensions", new JSONArray().put("device_info").put("customer_info"));

            Http.Response r = Http.request("POST", "https://api.amazon." + l.market.domain + "/auth/register",
                    body.toString(), "application/json", null);
            if (r.code != 200) throw new IOException("Amazon refused the device: " + Http.brief(r));
            return parseRegistration(new JSONObject(r.body), l.serial, l.market.code);
        } catch (JSONException e) {
            throw new IOException("Unexpected answer from Amazon: " + e.getMessage());
        }
    }

    static Account parseRegistration(JSONObject root, String serial, String home) throws JSONException {
        JSONObject ok = root.getJSONObject("response").getJSONObject("success");
        JSONObject tokens = ok.getJSONObject("tokens");
        Account a = new Account();
        a.serial = serial;
        a.home = home;
        a.adpToken = tokens.getJSONObject("mac_dms").getString("adp_token");
        a.privateKey = tokens.getJSONObject("mac_dms").getString("device_private_key");
        JSONObject bearer = tokens.getJSONObject("bearer");
        a.accessToken = bearer.getString("access_token");
        a.refreshToken = bearer.getString("refresh_token");
        a.accessExpires = System.currentTimeMillis() + bearer.optLong("expires_in", 3600) * 1000L;
        JSONObject ext = ok.optJSONObject("extensions");
        if (ext != null) {
            JSONObject ci = ext.optJSONObject("customer_info");
            if (ci != null) a.name = ci.optString("given_name", ci.optString("name", ""));
            JSONObject di = ext.optJSONObject("device_info");
            if (di != null) a.deviceName = di.optString("device_name", "");
        }
        return a;
    }

    // ---------------------------------------------------------------- tokens

    /** A fresh access token (they last an hour). Returns true if the account changed. */
    static boolean ensureAccessToken(Account a) throws IOException {
        if (a.accessToken != null && !a.accessToken.isEmpty()
                && System.currentTimeMillis() < a.accessExpires - 60_000) return false;
        Market m = Market.byCode(a.home);
        Http.Response r = Http.request("POST", "https://api.amazon." + m.domain + "/auth/token",
                Http.form("app_name", "Audible", "app_version", APP_VERSION,
                        "source_token", a.refreshToken, "requested_token_type", "access_token",
                        "source_token_type", "refresh_token"),
                "application/x-www-form-urlencoded", null);
        if (r.code != 200) throw new IOException("Could not refresh the sign-in: " + Http.brief(r));
        try {
            JSONObject o = new JSONObject(r.body);
            a.accessToken = o.getString("access_token");
            a.accessExpires = System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000L;
            return true;
        } catch (JSONException e) {
            throw new IOException("Unexpected token answer");
        }
    }

    /** Removes ShelfHop from the user's Amazon device list. */
    static void deregister(Account a) throws IOException {
        ensureAccessToken(a);
        Market m = Market.byCode(a.home);
        Map<String, String> h = new HashMap<>();
        h.put("x-amz-access-token", a.accessToken);
        Http.Response r = Http.request("POST", "https://api.amazon." + m.domain + "/auth/deregister",
                "{\"deregister_all_existing_accounts\":false}", "application/json", h);
        if (r.code != 200) throw new IOException(Http.brief(r));
    }

    /**
     * Website sign-in cookies, so the official Audible web player opens already signed in.
     * Returns cookie domain -> list of "name=value; ..." strings. Best effort.
     */
    static Map<String, List<String>> websiteCookies(Account a, Market target) throws IOException {
        Market home = Market.byCode(a.home);
        Http.Response r = Http.request("POST", "https://www.amazon." + home.domain + "/ap/exchangetoken/cookies",
                Http.form("app_name", "Audible", "app_version", APP_VERSION,
                        "source_token", a.refreshToken, "requested_token_type", "auth_cookies",
                        "source_token_type", "refresh_token", "domain", ".amazon." + target.domain),
                "application/x-www-form-urlencoded", null);
        if (r.code != 200) throw new IOException(Http.brief(r));
        Map<String, List<String>> out = new HashMap<>();
        try {
            JSONObject cookies = new JSONObject(r.body).getJSONObject("response")
                    .getJSONObject("tokens").getJSONObject("cookies");
            for (Iterator<String> it = cookies.keys(); it.hasNext(); ) {
                String domain = it.next();
                JSONArray arr = cookies.getJSONArray(domain);
                List<String> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject c = arr.getJSONObject(i);
                    String v = c.optString("Value").replace("\"", "");
                    list.add(c.optString("Name") + "=" + v + "; Domain=" + domain + "; Path="
                            + c.optString("Path", "/") + "; Secure");
                }
                out.put(domain, list);
            }
        } catch (JSONException e) {
            throw new IOException("Unexpected cookie answer");
        }
        return out;
    }

    // ---------------------------------------------------------------- library

    /** All library items of one store, newest purchase first. */
    static List<JSONObject> library(Account a, Market m) throws IOException {
        List<JSONObject> items = new ArrayList<>();
        for (int page = 1; page <= 50; page++) {
            String path = "/1.0/library?num_results=1000&page=" + page
                    + "&response_groups=" + Http.enc(RESPONSE_GROUPS)
                    + "&sort_by=-PurchaseDate";
            Http.Response r = signedGet(a, m, path);
            if (r.code == 401 || r.code == 403) {
                // Fall back to the access token if the signature was not accepted.
                ensureAccessToken(a);
                Map<String, String> h = new HashMap<>();
                h.put("x-amz-access-token", a.accessToken);
                r = Http.request("GET", m.apiBase() + path, null, null, h);
            }
            if (r.code != 200) throw new IOException(Http.brief(r));
            JSONArray arr;
            try {
                arr = new JSONObject(r.body).optJSONArray("items");
            } catch (JSONException e) {
                throw new IOException("Unexpected library answer");
            }
            if (arr == null) break;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) items.add(o);
            }
            if (arr.length() < 1000) break;
        }
        return items;
    }

    /** Where you last were in a book, as Audible's apps and web player saved it. */
    static final class Position {
        long ms;
        String updated = "";
    }

    /** Last listening positions for some titles of one store. Missing titles have none saved. */
    static Map<String, Position> lastPositions(Account a, Market m, List<String> asins) throws IOException {
        String path = "/1.0/annotations/lastpositions?asins=" + Http.enc(String.join(",", asins));
        Http.Response r = signedGet(a, m, path);
        if (r.code != 200) throw new IOException(Http.brief(r));
        return parsePositions(r.body);
    }

    static Map<String, Position> parsePositions(String body) throws IOException {
        Map<String, Position> out = new HashMap<>();
        try {
            JSONArray arr = new JSONObject(body).optJSONArray("asin_last_position_heard_annots");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                JSONObject lp = o.optJSONObject("last_position_heard");
                if (lp == null || !lp.has("position_ms")) continue;
                if (!"Exists".equalsIgnoreCase(lp.optString("status", "Exists"))) continue;
                Position p = new Position();
                p.ms = lp.optLong("position_ms");
                p.updated = lp.isNull("last_updated") ? "" : lp.optString("last_updated", "");
                out.put(o.optString("asin"), p);
            }
        } catch (JSONException e) {
            throw new IOException("Unexpected position answer");
        }
        return out;
    }

    static String clock(long ms) {
        long s = ms / 1000, h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format(Locale.US, "%d:%02d:%02d", h, m, sec) : String.format(Locale.US, "%d:%02d", m, sec);
    }

    static Account accountFor(List<Account> accounts, String serial) {
        for (Account a : accounts) if (a.serial.equals(serial)) return a;
        return accounts.isEmpty() ? null : accounts.get(0);
    }

    static Http.Response signedGet(Account a, Market m, String path) throws IOException {
        return Http.request("GET", m.apiBase() + path, null, null, sign("GET", path, "", a));
    }

    // ---------------------------------------------------------------- signing

    static Map<String, String> sign(String method, String path, String body, Account a) throws IOException {
        String date = isoNow();
        String data = method + "\n" + path + "\n" + date + "\n" + body + "\n" + a.adpToken;
        try {
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initSign(privateKey(a.privateKey));
            s.update(data.getBytes(StandardCharsets.UTF_8));
            String sig = Base64.getEncoder().encodeToString(s.sign());
            Map<String, String> h = new HashMap<>();
            h.put("x-adp-token", a.adpToken);
            h.put("x-adp-alg", "SHA256withRSA:1.0");
            h.put("x-adp-signature", sig + ":" + date);
            return h;
        } catch (Exception e) {
            throw new IOException("Could not sign the request: " + e.getMessage());
        }
    }

    static String isoNow() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    /** Reads the device key Amazon hands out (PEM, PKCS#1 or PKCS#8). */
    static PrivateKey privateKey(String pem) throws Exception {
        boolean pkcs1 = pem.contains("BEGIN RSA PRIVATE KEY");
        String b64 = pem.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(b64);
        if (pkcs1) der = pkcs1ToPkcs8(der);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    static byte[] pkcs1ToPkcs8(byte[] pkcs1) {
        byte[] algId = {0x30, 0x0d, 0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86,
                (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00};
        byte[] version = {0x02, 0x01, 0x00};
        ByteArrayOutputStream inner = new ByteArrayOutputStream();
        inner.write(version, 0, version.length);
        inner.write(algId, 0, algId.length);
        byte[] oct = derTlv((byte) 0x04, pkcs1);
        inner.write(oct, 0, oct.length);
        return derTlv((byte) 0x30, inner.toByteArray());
    }

    private static byte[] derTlv(byte tag, byte[] value) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = value.length;
        if (len < 0x80) {
            out.write(len);
        } else if (len < 0x100) {
            out.write(0x81);
            out.write(len);
        } else if (len < 0x10000) {
            out.write(0x82);
            out.write(len >> 8);
            out.write(len & 0xff);
        } else {
            out.write(0x83);
            out.write(len >> 16);
            out.write((len >> 8) & 0xff);
            out.write(len & 0xff);
        }
        out.write(value, 0, value.length);
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- helpers

    static String randomSerial() {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom r = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 40; i++) sb.append(alphabet.charAt(r.nextInt(alphabet.length())));
        return sb.toString();
    }

    static String clientId(String serial) {
        byte[] b = (serial + "#" + DEVICE_TYPE).getBytes(StandardCharsets.US_ASCII);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(Locale.US, "%02x", x));
        return sb.toString();
    }

    static byte[] sha256(byte[] in) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(in);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    static String b64url(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }
}
