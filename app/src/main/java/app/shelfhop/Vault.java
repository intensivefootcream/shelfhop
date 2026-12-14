package app.shelfhop;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Local storage. Sign-in keys are encrypted with a key that lives in the phone's
 * Android Keystore (it never leaves the device). The library cache is plain JSON in
 * the app's private folder: titles only, no sign-in data.
 */
final class Vault {
    private static final String KEY_ALIAS = "shelfhop-vault";
    private static final String PREFS = "shelfhop";

    private final Context ctx;
    private final SharedPreferences prefs;

    Vault(Context c) {
        ctx = c.getApplicationContext();
        prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------------------------------------------------------------- accounts

    synchronized List<Audible.Account> accounts() {
        List<Audible.Account> list = new ArrayList<>();
        String enc = prefs.getString("accounts", null);
        if (enc == null) return list;
        try {
            JSONArray arr = new JSONArray(decrypt(enc));
            for (int i = 0; i < arr.length(); i++) list.add(Audible.Account.fromJson(arr.getJSONObject(i)));
        } catch (Exception e) {
            // The Keystore key is gone (e.g. app data restored elsewhere): start over.
            prefs.edit().remove("accounts").apply();
        }
        return list;
    }

    synchronized void saveAccounts(List<Audible.Account> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Audible.Account a : list) arr.put(a.toJson());
            prefs.edit().putString("accounts", encrypt(arr.toString())).apply();
        } catch (Exception e) {
            throw new IllegalStateException("Could not save the sign-in securely", e);
        }
    }

    // ---------------------------------------------------------------- settings

    String getString(String k, String def) {
        return prefs.getString(k, def);
    }

    void putString(String k, String v) {
        prefs.edit().putString(k, v).apply();
    }

    int getInt(String k, int def) {
        return prefs.getInt(k, def);
    }

    void putInt(String k, int v) {
        prefs.edit().putInt(k, v).apply();
    }

    boolean getBool(String k, boolean def) {
        return prefs.getBoolean(k, def);
    }

    void putBool(String k, boolean v) {
        prefs.edit().putBoolean(k, v).apply();
    }

    // ---------------------------------------------------------------- library cache

    Library loadLibrary() {
        File f = new File(ctx.getFilesDir(), "library.json");
        if (!f.exists()) return new Library();
        try (FileInputStream in = new FileInputStream(f)) {
            return Library.fromJson(new String(Http.readAll(in, 64 * 1024 * 1024), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new Library();
        }
    }

    void saveLibrary(Library lib) throws Exception {
        File tmp = new File(ctx.getFilesDir(), "library.json.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(lib.toJson().getBytes(StandardCharsets.UTF_8));
        }
        File f = new File(ctx.getFilesDir(), "library.json");
        if (!tmp.renameTo(f)) throw new IllegalStateException("Could not save the library");
    }

    void deleteLibrary() {
        new File(ctx.getFilesDir(), "library.json").delete();
    }

    // ---------------------------------------------------------------- crypto

    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) ks.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    private String encrypt(String plain) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = c.getIV();
        byte[] ct = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] all = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, all, 0, iv.length);
        System.arraycopy(ct, 0, all, iv.length, ct.length);
        return iv.length + ":" + Base64.getEncoder().encodeToString(all);
    }

    private String decrypt(String stored) throws Exception {
        int colon = stored.indexOf(':');
        int ivLen = Integer.parseInt(stored.substring(0, colon));
        byte[] all = Base64.getDecoder().decode(stored.substring(colon + 1));
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, ivLen));
        byte[] pt = c.doFinal(all, ivLen, all.length - ivLen);
        return new String(pt, StandardCharsets.UTF_8);
    }
}
