package com.sampmobile.game.ui.gamepad;

import android.content.Context;
import android.util.Log;
import android.util.SparseIntArray;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.sampmobile.launcher.utils.ModManager;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Which key and axis of a physical gamepad is which GamepadConfig button. DualShock and Xbox pads follow the
 * Android standard; any other pad can be set up once with the wizard, saved per device in SAMP/gamepad_devices.json.
 */
public final class GamepadMapping {
    public static final int STYLE_PS = 0, STYLE_XBOX = 1, STYLE_OTHER = 2;
    /** Axis slots of {@link #axes}. */
    public static final int RIGHT_X = 0, RIGHT_Y = 1, L2 = 2, R2 = 3;
    private static final int VENDOR_SONY = 0x054c, VENDOR_MICROSOFT = 0x045e;
    private static final String TAG = "GamepadMapping";

    private static File file;
    private static JSONObject devices = new JSONObject();

    private GamepadMapping() {}

    public static synchronized void init(Context context) {
        File dir = ModManager.getGameFilesDir(context);
        if (dir == null) return;
        file = new File(dir, "SAMP/gamepad_devices.json");
        devices = new JSONObject();
        try {
            if (file.exists()) {
                JSONObject root = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                JSONObject loaded = root.optJSONObject("devices");
                if (loaded != null) devices = loaded;
            }
        } catch (Exception e) {
            Log.w(TAG, "Cannot read " + file, e);
        }
    }

    public static boolean isGamepad(InputDevice device) {
        return device != null && (device.getSources() & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD;
    }

    public static int styleOf(InputDevice device) {
        if (device == null || device.getVendorId() == VENDOR_SONY) return STYLE_PS;
        return device.getVendorId() == VENDOR_MICROSOFT ? STYLE_XBOX : STYLE_OTHER;
    }

    /** First connected gamepad, or null. */
    public static InputDevice connected() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (isGamepad(device)) return device;
        }
        return null;
    }

    /** A pad that is neither DualShock nor Xbox and was never set up (or skipped) in the wizard. */
    public static synchronized boolean needsWizard(InputDevice device) {
        return isGamepad(device) && styleOf(device) == STYLE_OTHER && file != null && !devices.has(device.getDescriptor());
    }

    private static synchronized JSONObject entry(InputDevice device) {
        return device == null ? null : devices.optJSONObject(device.getDescriptor());
    }

    /** GamepadConfig button of a key, or -1. */
    public static int button(InputDevice device, int keyCode) {
        JSONObject entry = entry(device);
        JSONObject keys = entry == null ? null : entry.optJSONObject("keys");
        if (keys != null) {
            int button = keys.optInt(String.valueOf(keyCode), -1);
            if (button >= 0) return button;
            if (isFaceOrShoulderKey(keyCode)) return -1; // the wizard gave this key another place or none
        }
        return standardButton(keyCode);
    }

    private static boolean isFaceOrShoulderKey(int keyCode) {
        return keyCode >= KeyEvent.KEYCODE_BUTTON_A && keyCode <= KeyEvent.KEYCODE_BUTTON_MODE
                || keyCode >= KeyEvent.KEYCODE_BUTTON_1 && keyCode <= KeyEvent.KEYCODE_BUTTON_16;
    }

    public static int standardButton(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_BUTTON_A: return GamepadConfig.CROSS;
            case KeyEvent.KEYCODE_BUTTON_B: return GamepadConfig.CIRCLE;
            case KeyEvent.KEYCODE_BUTTON_X: return GamepadConfig.SQUARE;
            case KeyEvent.KEYCODE_BUTTON_Y: return GamepadConfig.TRIANGLE;
            case KeyEvent.KEYCODE_BUTTON_L1: return GamepadConfig.L1;
            case KeyEvent.KEYCODE_BUTTON_R1: return GamepadConfig.R1;
            case KeyEvent.KEYCODE_BUTTON_L2: return GamepadConfig.L2;
            case KeyEvent.KEYCODE_BUTTON_R2: return GamepadConfig.R2;
            case KeyEvent.KEYCODE_BUTTON_THUMBL: return GamepadConfig.L3;
            case KeyEvent.KEYCODE_BUTTON_THUMBR: return GamepadConfig.R3;
            case KeyEvent.KEYCODE_BUTTON_SELECT: return GamepadConfig.SHARE;
            case KeyEvent.KEYCODE_BUTTON_START: return GamepadConfig.OPTIONS;
            case KeyEvent.KEYCODE_BUTTON_MODE: return GamepadConfig.PS;
            case KeyEvent.KEYCODE_DPAD_UP: return GamepadConfig.DPAD_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN: return GamepadConfig.DPAD_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT: return GamepadConfig.DPAD_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return GamepadConfig.DPAD_RIGHT;
            default: return -1;
        }
    }

    /** Axes for the right stick and the analog triggers: {RIGHT_X, RIGHT_Y, L2, R2}, -1 = none (see {@link #inverted}). */
    public static int[] axes(InputDevice device) {
        JSONObject entry = entry(device);
        JSONObject saved = entry == null ? null : entry.optJSONObject("axes");
        if (saved != null) {
            return new int[]{saved.optInt("right_x", -1), saved.optInt("right_y", -1), saved.optInt("l2", -1), saved.optInt("r2", -1)};
        }
        if (device == null || styleOf(device) == STYLE_PS) {
            return new int[]{MotionEvent.AXIS_Z, MotionEvent.AXIS_RZ, MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_RTRIGGER};
        }
        boolean rightOnZ = has(device, MotionEvent.AXIS_Z) && has(device, MotionEvent.AXIS_RZ) || !has(device, MotionEvent.AXIS_RX);
        int rightX = rightOnZ ? MotionEvent.AXIS_Z : MotionEvent.AXIS_RX;
        int rightY = rightOnZ ? MotionEvent.AXIS_RZ : MotionEvent.AXIS_RY;
        int l2 = has(device, MotionEvent.AXIS_LTRIGGER) ? MotionEvent.AXIS_LTRIGGER
                : has(device, MotionEvent.AXIS_BRAKE) ? MotionEvent.AXIS_BRAKE : !rightOnZ && has(device, MotionEvent.AXIS_Z) ? MotionEvent.AXIS_Z : -1;
        int r2 = has(device, MotionEvent.AXIS_RTRIGGER) ? MotionEvent.AXIS_RTRIGGER
                : has(device, MotionEvent.AXIS_GAS) ? MotionEvent.AXIS_GAS : !rightOnZ && has(device, MotionEvent.AXIS_RZ) ? MotionEvent.AXIS_RZ : -1;
        return new int[]{rightX, rightY, l2, r2};
    }

    /** Right stick axis that the wizard saw moving the other way (slot RIGHT_X or RIGHT_Y). */
    public static boolean inverted(InputDevice device, int slot) {
        JSONObject entry = entry(device);
        JSONObject saved = entry == null ? null : entry.optJSONObject("axes");
        return saved != null && saved.optBoolean(slot == RIGHT_X ? "right_x_invert" : "right_y_invert", false);
    }

    private static boolean has(InputDevice device, int axis) {
        return device.getMotionRange(axis) != null;
    }

    /** Saves the wizard result; keys maps key code to GamepadConfig button, axes as in {@link #axes}. */
    public static synchronized void save(InputDevice device, SparseIntArray keys, int[] axes, boolean invertX, boolean invertY) {
        try {
            JSONObject entry = new JSONObject();
            entry.put("name", device.getName());
            JSONObject keyMap = new JSONObject();
            for (int i = 0; i < keys.size(); i++) keyMap.put(String.valueOf(keys.keyAt(i)), keys.valueAt(i));
            entry.put("keys", keyMap);
            JSONObject axisMap = new JSONObject();
            axisMap.put("right_x", axes[RIGHT_X]).put("right_y", axes[RIGHT_Y]).put("l2", axes[L2]).put("r2", axes[R2])
                    .put("right_x_invert", invertX).put("right_y_invert", invertY);
            entry.put("axes", axisMap);
            devices.put(device.getDescriptor(), entry);
            write();
        } catch (Exception e) {
            Log.w(TAG, "Cannot save mapping", e);
        }
    }

    /** "Use the standard layout": remembered, so the wizard does not ask again for this pad. */
    public static synchronized void saveStandard(InputDevice device) {
        try {
            devices.put(device.getDescriptor(), new JSONObject().put("name", device.getName()).put("standard", true));
            write();
        } catch (Exception e) {
            Log.w(TAG, "Cannot save mapping", e);
        }
    }

    private static void write() throws Exception {
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        Files.write(file.toPath(), new JSONObject().put("devices", devices).toString(2).getBytes(StandardCharsets.UTF_8));
    }
}
