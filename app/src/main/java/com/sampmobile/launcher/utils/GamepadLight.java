package com.sampmobile.launcher.utils;

import android.content.Context;
import android.graphics.Color;
import android.hardware.input.InputManager;
import android.hardware.lights.Light;
import android.hardware.lights.LightState;
import android.hardware.lights.LightsManager;
import android.hardware.lights.LightsRequest;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.SparseArray;
import android.view.InputDevice;

/** Keeps the lightbar of connected gamepads at the colour chosen in settings while this process is alive. */
public final class GamepadLight {
    private static final String TAG = "GamepadLight";
    private static final SparseArray<LightsManager.LightsSession> sSessions = new SparseArray<>();
    private static Context sContext;
    private static int sColor;

    private GamepadLight() {}

    public static synchronized void start(Context context) {
        if (sContext != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        sContext = context.getApplicationContext();
        sColor = colorOf(ClientSettings.loadLauncher(sContext));
        InputManager inputManager = (InputManager) sContext.getSystemService(Context.INPUT_SERVICE);
        if (inputManager == null) return;
        for (int deviceId : inputManager.getInputDeviceIds()) {
            open(deviceId);
        }
        inputManager.registerInputDeviceListener(new InputManager.InputDeviceListener() {
            @Override
            public void onInputDeviceAdded(int deviceId) {
                open(deviceId);
            }

            @Override
            public void onInputDeviceRemoved(int deviceId) {
                close(deviceId);
            }

            @Override
            public void onInputDeviceChanged(int deviceId) {
                open(deviceId);
            }
        }, new Handler(Looper.getMainLooper()));
    }

    /** Colour from settings with brightness applied, as 0xRRGGBB. */
    public static int colorOf(ClientSettings settings) {
        float brightness = Math.max(0, Math.min(100, settings.getInt("gamepad_light_brightness"))) / 100f;
        return Color.rgb(Math.round(settings.getInt("gamepad_light_r") * brightness),
                Math.round(settings.getInt("gamepad_light_g") * brightness),
                Math.round(settings.getInt("gamepad_light_b") * brightness)) & 0xFFFFFF;
    }

    /** Re-applies the colour from settings to every open session (live preview from the settings page). */
    public static synchronized void apply(ClientSettings settings) {
        sColor = colorOf(settings);
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        for (int i = 0; i < sSessions.size(); i++) {
            int deviceId = sSessions.keyAt(i);
            InputDevice device = InputDevice.getDevice(deviceId);
            if (device != null) {
                sSessions.valueAt(i).requestLights(buildRequest(device.getLightsManager()));
            }
        }
    }

    private static LightsRequest buildRequest(LightsManager lightsManager) {
        LightsRequest.Builder request = new LightsRequest.Builder();
        for (Light light : lightsManager.getLights()) {
            if (light.hasRgbControl()) {
                request.addLight(light, new LightState.Builder().setColor(0xFF000000 | sColor).build());
            }
        }
        return request.build();
    }

    private static synchronized void open(int deviceId) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || sSessions.get(deviceId) != null) return;
        InputDevice device = InputDevice.getDevice(deviceId);
        if (device == null || (device.getSources() & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD) return;
        LightsManager lightsManager = device.getLightsManager();
        boolean hasRgb = false;
        for (Light light : lightsManager.getLights()) {
            hasRgb |= light.hasRgbControl();
        }
        if (!hasRgb) return;
        LightsManager.LightsSession session = lightsManager.openSession();
        session.requestLights(buildRequest(lightsManager));
        sSessions.put(deviceId, session);
        Log.i(TAG, "Lightbar set on " + device.getName());
    }

    private static synchronized void close(int deviceId) {
        LightsManager.LightsSession session = sSessions.get(deviceId);
        if (session == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return;
        session.close();
        sSessions.remove(deviceId);
    }
}
