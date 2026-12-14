package app.shelfhop;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

/** Offline checks of the sign-in and request-signing code. */
public class AudibleTest {

    @Test
    public void clientIdIsHexOfSerialAndDeviceType() {
        assertEquals("616263234132435a4a5a474c4b324a4a564d", Audible.clientId("abc"));
    }

    @Test
    public void serialIs40Alphanumerics() {
        String s = Audible.randomSerial();
        assertEquals(40, s.length());
        assertTrue(s.matches("[A-Za-z0-9]{40}"));
    }

    @Test
    public void loginUrlHasPkceAndMarketplace() {
        Audible.Login l = Audible.startLogin(Market.byCode("uk"));
        assertTrue(l.url.startsWith("https://www.amazon.co.uk/ap/signin?"));
        assertTrue(l.url.contains("openid.oa2.code_challenge_method=S256"));
        assertTrue(l.url.contains("marketPlaceId=A2I9A3Q2GNFNGQ"));
        assertTrue(l.url.contains("openid.assoc_handle=amzn_audible_ios_uk"));
        assertTrue(l.url.contains(Http.enc("https://www.amazon.co.uk/ap/maplanding")));
        String challenge = Audible.b64url(Audible.sha256(l.verifier.getBytes(StandardCharsets.US_ASCII)));
        assertTrue(l.url.contains("openid.oa2.code_challenge=" + challenge));
    }

    @Test
    public void codeIsReadFromLandingUrl() {
        String url = "https://www.amazon.com/ap/maplanding?openid.assoc_handle=amzn_audible_ios_us"
                + "&openid.oa2.authorization_code=ANabc%2Bdef&openid.mode=id_res";
        assertEquals("ANabc+def", Audible.codeFromUrl(url));
        assertNull(Audible.codeFromUrl("https://www.amazon.com/ap/signin?x=1"));
    }

    @Test
    public void signsWithPkcs1KeyLikeAmazonSends() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        byte[] pkcs8 = kp.getPrivate().getEncoded();
        byte[] pkcs1 = Arrays.copyOfRange(pkcs8, 26, pkcs8.length);
        assertTrue("re-wrapping gives the same key", Arrays.equals(pkcs8, Audible.pkcs1ToPkcs8(pkcs1)));
        String pem = "-----BEGIN RSA PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pkcs1)
                + "\n-----END RSA PRIVATE KEY-----\n";

        Audible.Account a = new Audible.Account();
        a.adpToken = "{enc:abc}{key:def}";
        a.privateKey = pem;
        Map<String, String> h = Audible.sign("GET", "/1.0/library?x=1", "", a);
        assertEquals("SHA256withRSA:1.0", h.get("x-adp-alg"));
        assertEquals(a.adpToken, h.get("x-adp-token"));
        String[] parts = h.get("x-adp-signature").split(":", 2);
        String data = "GET\n/1.0/library?x=1\n" + parts[1] + "\n\n" + a.adpToken;
        Signature v = Signature.getInstance("SHA256withRSA");
        v.initVerify(kp.getPublic());
        v.update(data.getBytes(StandardCharsets.UTF_8));
        assertTrue(v.verify(Base64.getDecoder().decode(parts[0])));
    }

    @Test
    public void readsRegistrationAnswer() throws Exception {
        String json = "{\"response\":{\"success\":{\"tokens\":{"
                + "\"mac_dms\":{\"adp_token\":\"ADP\",\"device_private_key\":\"KEY\"},"
                + "\"bearer\":{\"access_token\":\"Atna|x\",\"refresh_token\":\"Atnr|y\",\"expires_in\":\"3600\"}},"
                + "\"extensions\":{\"customer_info\":{\"given_name\":\"Sam\"},"
                + "\"device_info\":{\"device_name\":\"Sam's ShelfHop\"}}}}}";
        Audible.Account a = Audible.parseRegistration(new JSONObject(json), "SERIAL", "us");
        assertEquals("ADP", a.adpToken);
        assertEquals("KEY", a.privateKey);
        assertEquals("Atnr|y", a.refreshToken);
        assertEquals("Sam", a.name);
        assertTrue(a.accessExpires > System.currentTimeMillis());
        Audible.Account back = Audible.Account.fromJson(a.toJson());
        assertEquals("Atnr|y", back.refreshToken);
        assertEquals("us", back.home);
    }

    @Test
    public void playerUrlPointsAtTheRightStore() {
        assertEquals("https://www.audible.co.uk/webplayer?asin=B0TEST&contentDeliveryType=MultiPartBook"
                        + "&initialCPLaunch=true&isSample=false&overrideLph=false",
                Market.byCode("uk").playerUrl("B0TEST", "MultiPartBook"));
    }

    @Test
    public void readsLastPositions() throws Exception {
        String body = "{\"asin_last_position_heard_annots\":[{\"asin\":\"B0A\",\"last_position_heard\":"
                + "{\"last_updated\":\"2026-12-14 21:00:00.000\",\"position_ms\":11524000,\"status\":\"Exists\"}},"
                + "{\"asin\":\"B0B\",\"last_position_heard\":{\"status\":\"DoesNotExist\"}}]}";
        Map<String, Audible.Position> p = Audible.parsePositions(body);
        assertEquals(1, p.size());
        assertEquals(11524000L, p.get("B0A").ms);
        assertEquals("3:12:04", Audible.clock(11524000L));
        assertEquals("4:05", Audible.clock(245000L));
    }
}
