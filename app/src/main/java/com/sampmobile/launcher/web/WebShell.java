package com.sampmobile.launcher.web;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Backing store for the XiaoNiao glass shell: a small key-value store,
 * the music picker, and the nine singleplayer save slots.
 * All paths stay inside the app's private external files directory.
 */
final class WebShell {
    private static final String PREFS = "xn_shell_store";
    private static final int MAX_VALUE = 512 * 1024;      // 512 KB per stored value
    private static final int MAX_MUSIC = 16 * 1024 * 1024; // 16 MB per audio file
    private static final int SAVE_SLOTS = 9;

    private WebShell() {}

    /* ---------- key-value store ---------- */

    static JSONObject storeGet(Context c, JSONObject args) throws Exception {
        String key = key(args);
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String value = prefs.getString(key, null);
        return new JSONObject().put("value", value == null ? JSONObject.NULL : value);
    }

    static JSONObject storeSet(Context c, JSONObject args) throws Exception {
        String key = key(args);
        Object raw = args.opt("value");
        if (!(raw instanceof String)) throw new IllegalArgumentException("value");
        String value = (String) raw;
        if (value.length() > MAX_VALUE) throw new IllegalArgumentException("value too large");
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.edit().putString(key, value).commit())
            throw new IllegalStateException("store write not verified");
        return new JSONObject().put("ok", true);
    }

    static JSONObject storeRemove(Context c, JSONObject args) throws Exception {
        String key = key(args);
        SharedPreferences prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        prefs.edit().remove(key).commit();
        return new JSONObject().put("ok", true);
    }

    /* ---------- blob store (wallpaper / music payloads are far larger than a pref) ---------- */

    private static final int MAX_BLOB = 24 * 1024 * 1024;

    private static File blobDir(Context c) {
        File root = c.getExternalFilesDir(null);
        if (root == null) root = new File(c.getFilesDir(), "ext");
        File dir = new File(root, "shell_blobs");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    private static File blobFile(Context c, String key) {
        if (key.isEmpty() || key.length() > 120 || !key.matches("[A-Za-z0-9._-]+"))
            throw new IllegalArgumentException("key");
        return new File(blobDir(c), key + ".bin");
    }

    static JSONObject blobSet(Context c, JSONObject args) throws Exception {
        String key = key(args);
        Object raw = args.opt("value");
        if (!(raw instanceof String)) throw new IllegalArgumentException("value");
        String value = (String) raw;
        byte[] bytes = value.getBytes("UTF-8");
        if (bytes.length > MAX_BLOB) throw new IllegalArgumentException("value too large");
        File file = blobFile(c, key);
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
        }
        if (!file.isFile() || file.length() != bytes.length)
            throw new IllegalStateException("blob write not verified");
        return new JSONObject().put("ok", true).put("bytes", bytes.length);
    }

    static JSONObject blobGet(Context c, JSONObject args) throws Exception {
        File file = blobFile(c, key(args));
        if (!file.isFile()) return new JSONObject().put("value", JSONObject.NULL);
        byte[] bytes = new byte[(int) file.length()];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0, read;
            while (offset < bytes.length && (read = in.read(bytes, offset, bytes.length - offset)) > 0)
                offset += read;
        }
        return new JSONObject().put("value", new String(bytes, "UTF-8"));
    }

    static JSONObject blobRemove(Context c, JSONObject args) throws Exception {
        File file = blobFile(c, key(args));
        if (file.isFile()) file.delete();
        return new JSONObject().put("ok", true);
    }

    private static String key(JSONObject args) {
        String key = args.optString("key", "");
        if (key.isEmpty() || key.length() > 120 || !key.matches("[A-Za-z0-9._-]+"))
            throw new IllegalArgumentException("key");
        return key;
    }

    /* ---------- music ---------- */

    /** Reads a picked audio document into a data: URL the WebView can play. */
    static JSONObject musicRead(Context c, Uri uri) throws Exception {
        if (uri == null || !"content".equals(uri.getScheme()))
            throw new IllegalArgumentException("Invalid document");
        String name = displayName(c, uri);
        String mime = c.getContentResolver().getType(uri);
        if (mime == null || !mime.startsWith("audio/")) mime = "audio/mpeg";
        byte[] bytes = readLimited(c, uri, MAX_MUSIC);
        String encoded = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP);
        JSONObject track = new JSONObject();
        track.put("name", name);
        track.put("size", bytes.length);
        track.put("src", "data:" + mime + ";base64," + encoded);
        return track;
    }

    private static String displayName(Context c, Uri uri) {
        String name = null;
        try (android.database.Cursor cursor = c.getContentResolver()
                .query(uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (index >= 0) name = cursor.getString(index);
            }
        } catch (Exception ignored) {}
        if (name == null || name.trim().isEmpty()) name = "Track";
        return name.length() > 120 ? name.substring(0, 120) : name;
    }

    private static byte[] readLimited(Context c, Uri uri, int limit) throws Exception {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IllegalStateException("Document unavailable");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[64 * 1024];
            int total = 0, read;
            while ((read = in.read(buffer)) > 0) {
                total += read;
                if (total > limit) throw new IllegalStateException("File is too large");
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    /* ---------- singleplayer saves ---------- */

    private static File savesDir(Context c) {
        File root = c.getExternalFilesDir(null);
        if (root == null) root = new File(c.getFilesDir(), "ext");
        File dir = new File(root, "savegames");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    private static File slotFile(Context c, int slot) {
        if (slot < 1 || slot > SAVE_SLOTS) throw new IllegalArgumentException("slot");
        return new File(savesDir(c), "slot" + slot + ".b");
    }

    static JSONObject savesList(Context c) throws Exception {
        JSONArray slots = new JSONArray();
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        for (int i = 1; i <= SAVE_SLOTS; i++) {
            File file = slotFile(c, i);
            JSONObject row = new JSONObject();
            row.put("slot", i);
            row.put("exists", file.isFile());
            row.put("name", file.isFile() ? file.getName() : "");
            row.put("size", file.isFile() ? formatBytes(file.length()) : "");
            row.put("modified", file.isFile() ? format.format(new Date(file.lastModified())) : "");
            slots.put(row);
        }
        return new JSONObject().put("slots", slots);
    }

    static JSONObject savesDelete(Context c, JSONObject args) throws Exception {
        File file = slotFile(c, args.getInt("slot"));
        if (file.isFile() && !file.delete()) throw new IllegalStateException("Could not delete save");
        return savesList(c);
    }

    /** Copies an imported save document into the slot. */
    static JSONObject savesImport(Context c, int slot, Uri uri) throws Exception {
        if (uri == null || !"content".equals(uri.getScheme()))
            throw new IllegalArgumentException("Invalid document");
        File target = slotFile(c, slot);
        byte[] bytes = readLimited(c, uri, 4 * 1024 * 1024);
        try (FileOutputStream out = new FileOutputStream(target)) {
            out.write(bytes);
        }
        if (!target.isFile() || target.length() != bytes.length)
            throw new IllegalStateException("Save write not verified");
        return savesList(c);
    }

    /** Hands the slot file to the system share sheet through FileProvider. */
    static JSONObject savesShare(Context c, JSONObject args) throws Exception {
        File file = slotFile(c, args.getInt("slot"));
        if (!file.isFile()) throw new IllegalStateException("No save in this slot");
        Uri uri = androidx.core.content.FileProvider.getUriForFile(
                c, c.getPackageName() + ".provider", file);
        android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("application/octet-stream")
                .putExtra(android.content.Intent.EXTRA_STREAM, uri)
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        android.content.Intent chooser = android.content.Intent.createChooser(send, "Export save");
        chooser.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(chooser);
        return new JSONObject().put("ok", true);
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }
}
