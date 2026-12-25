package com.sampmobile.launcher.web;

import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.webkit.WebViewRenderProcess;
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

@RunWith(AndroidJUnit4.class)
public final class WebRendererLifecycleInstrumentedTest {
    @Test
    public void rendererTerminationShowsRecoveryAndDetachesOldWebView() throws Exception {
        assumeTrue("WebView renderer termination requires Android 10+", Build.VERSION.SDK_INT >= 29);

        try (ActivityScenario<WebLauncherActivity> scenario =
                     ActivityScenario.launch(WebLauncherActivity.class)) {
            AtomicReference<WebViewRenderProcess> renderer = new AtomicReference<>();
            AtomicReference<Throwable> inspectionError = new AtomicReference<>();
            long rendererDeadline = SystemClock.uptimeMillis() + 15000;

            while (renderer.get() == null
                    && inspectionError.get() == null
                    && SystemClock.uptimeMillis() < rendererDeadline) {
                scenario.onActivity(activity -> {
                    try {
                        Field field = WebLauncherActivity.class.getDeclaredField("web");
                        field.setAccessible(true);
                        WebView view = (WebView) field.get(activity);
                        if (view != null) renderer.set(view.getWebViewRenderProcess());
                    } catch (Throwable error) {
                        inspectionError.set(error);
                    }
                });
                if (renderer.get() == null) SystemClock.sleep(100);
            }

            if (inspectionError.get() != null) {
                throw new AssertionError("Could not inspect WebView renderer", inspectionError.get());
            }
            assertNotNull("WebView renderer did not become available", renderer.get());

            AtomicBoolean terminateAccepted = new AtomicBoolean(false);
            scenario.onActivity(activity ->
                    terminateAccepted.set(renderer.get().terminate()));
            assertTrue("WebView renderer refused termination", terminateAccepted.get());

            AtomicBoolean recovered = new AtomicBoolean(false);
            AtomicBoolean oldWebViewDetached = new AtomicBoolean(false);
            long recoveryDeadline = SystemClock.uptimeMillis() + 10000;
            while (!recovered.get() && SystemClock.uptimeMillis() < recoveryDeadline) {
                scenario.onActivity(activity -> {
                    recovered.set(containsText(activity.getWindow().getDecorView(),
                            "Web renderer unavailable"));
                    try {
                        Field field = WebLauncherActivity.class.getDeclaredField("web");
                        field.setAccessible(true);
                        oldWebViewDetached.set(field.get(activity) == null);
                    } catch (ReflectiveOperationException error) {
                        throw new AssertionError(error);
                    }
                });
                if (!recovered.get()) SystemClock.sleep(100);
            }

            assertTrue("Renderer crash recovery UI was not displayed", recovered.get());
            assertTrue("Failed WebView remained attached after renderer loss",
                    oldWebViewDetached.get());
        }
    }

    private static boolean containsText(View view, String expected) {
        if (view instanceof TextView
                && expected.contentEquals(((TextView) view).getText())) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsText(group.getChildAt(i), expected)) return true;
            }
        }
        return false;
    }
}
