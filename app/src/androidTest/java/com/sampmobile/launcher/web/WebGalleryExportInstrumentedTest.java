package com.sampmobile.launcher.web;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class WebGalleryExportInstrumentedTest {
    @Test
    public void exportsCompleteScreenshotToPublishedMediaStoreRow() throws Exception {
        assertTrue("MediaStore export requires Android 10+", Build.VERSION.SDK_INT >= 29);
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File external = context.getExternalFilesDir(null);
        assertTrue("External app storage unavailable", external != null);

        File screens = new File(new File(external, "SAMP"), "screens");
        assertTrue("Could not create screenshot directory", screens.mkdirs() || screens.isDirectory());
        String name = String.format(Locale.ROOT, "qa-gallery-export-%x.png", System.nanoTime());
        File fixture = new File(screens, name);
        Uri exported = null;
        WebGallery gallery = new WebGallery();

        try {
            Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            try (FileOutputStream out = new FileOutputStream(fixture)) {
                bitmap.eraseColor(0xff38a6d8);
                assertTrue("PNG encode failed", bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
            } finally {
                bitmap.recycle();
            }

            JSONObject page = gallery.snapshot(context, new JSONObject().put("offset", 0));
            JSONArray items = page.getJSONArray("items");
            assertTrue("Fixture missing from gallery snapshot", items.length() > 0);
            JSONObject first = items.getJSONObject(0);
            assertEquals(name, first.getString("name"));
            String id = first.getString("id");

            byte[] preview = gallery.image(id, true);
            assertTrue("Preview decode returned no data", preview.length > 0);

            JSONObject result = gallery.export(context,
                    new JSONObject().put("id", id).put("confirmed", true));
            assertTrue("Export did not report success", result.getBoolean("saved"));

            String relativePath = Environment.DIRECTORY_PICTURES + "/SAMP-Mobile/";
            String[] columns = {
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.IS_PENDING,
                    MediaStore.Images.Media.SIZE
            };
            try (Cursor cursor = context.getContentResolver().query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    columns,
                    MediaStore.Images.Media.DISPLAY_NAME + "=? AND "
                            + MediaStore.Images.Media.RELATIVE_PATH + "=?",
                    new String[]{name, relativePath},
                    null)) {
                assertTrue("Exported MediaStore row missing", cursor != null && cursor.moveToFirst());
                assertEquals("Export still pending", 0, cursor.getInt(1));
                assertEquals("Exported byte size mismatch", fixture.length(), cursor.getLong(2));
                exported = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0));
            }

            long copied = 0;
            try (InputStream in = context.getContentResolver().openInputStream(exported)) {
                assertTrue("MediaStore stream unavailable", in != null);
                byte[] buffer = new byte[8192];
                int count;
                while ((count = in.read(buffer)) != -1) copied += count;
            }
            assertEquals("Exported file is incomplete", fixture.length(), copied);
        } finally {
            String relativePath = Environment.DIRECTORY_PICTURES + "/SAMP-Mobile/";
            if (exported != null) {
                context.getContentResolver().delete(exported, null, null);
            } else {
                context.getContentResolver().delete(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        MediaStore.Images.Media.DISPLAY_NAME + "=? AND "
                                + MediaStore.Images.Media.RELATIVE_PATH + "=?",
                        new String[]{name, relativePath});
            }
            gallery.close();
            //noinspection ResultOfMethodCallIgnored
            fixture.delete();
        }
    }
}
