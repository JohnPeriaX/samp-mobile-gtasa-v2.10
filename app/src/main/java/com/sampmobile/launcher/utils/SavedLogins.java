package com.sampmobile.launcher.utils;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Account passwords typed into server password dialogs, remembered per "server|nick|dialogId".
 * Encrypted with an Android Keystore AES key (never leaves the device), stored in app-internal storage.
 */
public final class SavedLogins {
    private static final String TAG = "SavedLogins";
    private static final String KEY_ALIAS = "samp_saved_logins";
    private static final String FILE_NAME = "saved_logins.json";

    private SavedLogins() {
    }

    public static String key(String server, String nick, int dialogId) {
        return server + "|" + nick + "|" + dialogId;
    }

    public static synchronized String get(Context context, String key) {
        try {
            String encrypted = read(context).optString(key, "");
            return encrypted.isEmpty() ? "" : decrypt(encrypted);
        } catch (Exception e) {
            Log.w(TAG, "read failed", e);
            return "";
        }
    }

    public static synchronized void put(Context context, String key, String password) {
        try {
            JSONObject all = read(context);
            if (password == null || password.isEmpty()) all.remove(key);
            else all.put(key, encrypt(password));
            write(context, all);
        } catch (Exception e) {
            Log.w(TAG, "write failed", e);
        }
    }

    public static synchronized int count(Context context) {
        return read(context).length();
    }

    public static synchronized void clear(Context context) {
        new File(context.getFilesDir(), FILE_NAME).delete();
    }

    private static JSONObject read(Context context) {
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            if (!file.exists()) return new JSONObject();
            return new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    private static void write(Context context, JSONObject all) throws Exception {
        File file = new File(context.getFilesDir(), FILE_NAME);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(all.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private static SecretKey secretKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(KEY_ALIAS)) {
            return ((KeyStore.SecretKeyEntry) keyStore.getEntry(KEY_ALIAS, null)).getSecretKey();
        }
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }

    private static String encrypt(String plain) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey());
        byte[] iv = cipher.getIV();
        byte[] body = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = new byte[iv.length + body.length];
        System.arraycopy(iv, 0, out, 0, iv.length);
        System.arraycopy(body, 0, out, iv.length, body.length);
        return Base64.encodeToString(out, Base64.NO_WRAP);
    }

    private static String decrypt(String encoded) throws Exception {
        byte[] data = Base64.decode(encoded, Base64.NO_WRAP);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), new GCMParameterSpec(128, data, 0, 12));
        return new String(cipher.doFinal(data, 12, data.length - 12), StandardCharsets.UTF_8);
    }
}
