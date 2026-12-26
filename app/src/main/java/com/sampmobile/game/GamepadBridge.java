package com.sampmobile.game;

import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;

import com.sampmobile.game.ui.gamepad.GamepadMapping;

/**
 * Routes a physical gamepad to native GamepadInput instead of the stock GTA pad path.
 * Button indexes match GamepadInput::Button in GamepadInput.h.
 */
final class GamepadBridge {
    interface Sink {
        void button(int button, boolean isDown);
        void axes(float leftX, float leftY, float rightX, float rightY, float l2, float r2);

        /** A pad that is neither DualShock nor Xbox and has no saved mapping yet: offer the mapping wizard. */
        void unknownGamepad();
    }

    static final int CROSS = 0, CIRCLE = 1, SQUARE = 2, TRIANGLE = 3, L1 = 4, R1 = 5, L2 = 6, R2 = 7,
            L3 = 8, R3 = 9, SHARE = 10, OPTIONS = 11, TOUCHPAD = 12,
            DPAD_UP = 13, DPAD_DOWN = 14, DPAD_LEFT = 15, DPAD_RIGHT = 16, PS = 17;
    private static final int SONY_VENDOR_ID = 0x054c;

    private final Sink sink;
    private int hatX;
    private int hatY;
    private boolean touchpadDown;
    private final boolean[] held = new boolean[PS + 1];
    private int axesDeviceId = -1;
    private int[] axes;
    private boolean invertX, invertY;
    private int askedDeviceId = -1;

    GamepadBridge(Sink sink) {
        this.sink = sink;
    }

    private static boolean isGamepad(int source) {
        return (source & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                || (source & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
    }

    /** Key from a gamepad, including the D-pad keys Android makes from its HAT axes. */
    static boolean isPadKey(KeyEvent event) {
        if (isGamepad(event.getSource())) return true;
        InputDevice device = event.getDevice();
        return device != null && isGamepad(device.getSources());
    }

    /** Returns true if consumed. While a Java dialog/keyboard has focus, presses go to Android (dialog navigation). */
    boolean onKey(KeyEvent event, boolean uiFocused) {
        if (!isGamepad(event.getSource())) return false;
        int keyCode = event.getKeyCode();
        boolean isDpad = keyCode >= KeyEvent.KEYCODE_DPAD_UP && keyCode <= KeyEvent.KEYCODE_DPAD_RIGHT;
        if (isDpad) return !uiFocused; // the D-pad comes from the HAT axes in onMotion
        int button = GamepadMapping.button(event.getDevice(), keyCode);
        if (button < 0) return false;
        askWizardIfUnknown(event.getDevice());
        boolean isDown = event.getAction() == KeyEvent.ACTION_DOWN;
        if (isDown && event.getRepeatCount() > 0) return !uiFocused;
        if (isDown && uiFocused) return false;
        held[button] = isDown;
        sink.button(button, isDown);
        return !uiFocused;
    }

    boolean onMotion(MotionEvent event, boolean uiFocused) {
        if (isPadTouchpad(event)) return onTouchpad(event);
        if (!isGamepad(event.getSource()) || event.getAction() != MotionEvent.ACTION_MOVE) return false;
        if (event.getDeviceId() != axesDeviceId) {
            InputDevice device = event.getDevice();
            axesDeviceId = event.getDeviceId();
            axes = GamepadMapping.axes(device);
            invertX = GamepadMapping.inverted(device, GamepadMapping.RIGHT_X);
            invertY = GamepadMapping.inverted(device, GamepadMapping.RIGHT_Y);
            askWizardIfUnknown(device);
        }
        sink.axes(event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y),
                axis(event, GamepadMapping.RIGHT_X) * (invertX ? -1 : 1), axis(event, GamepadMapping.RIGHT_Y) * (invertY ? -1 : 1),
                Math.max(0f, axis(event, GamepadMapping.L2)), Math.max(0f, axis(event, GamepadMapping.R2)));
        int newHatX = Math.round(event.getAxisValue(MotionEvent.AXIS_HAT_X));
        int newHatY = Math.round(event.getAxisValue(MotionEvent.AXIS_HAT_Y));
        if (newHatX != hatX) {
            if (hatX != 0) sink.button(hatX < 0 ? DPAD_LEFT : DPAD_RIGHT, false);
            if (newHatX != 0 && !uiFocused) sink.button(newHatX < 0 ? DPAD_LEFT : DPAD_RIGHT, true);
            hatX = newHatX;
        }
        if (newHatY != hatY) {
            if (hatY != 0) sink.button(hatY < 0 ? DPAD_UP : DPAD_DOWN, false);
            if (newHatY != 0 && !uiFocused) sink.button(newHatY < 0 ? DPAD_UP : DPAD_DOWN, true);
            hatY = newHatY;
        }
        return !uiFocused;
    }

    private float axis(MotionEvent event, int slot) {
        return axes[slot] < 0 ? 0f : event.getAxisValue(axes[slot]);
    }

    private void askWizardIfUnknown(InputDevice device) {
        if (device == null || device.getId() == askedDeviceId || !GamepadMapping.needsWizard(device)) return;
        askedDeviceId = device.getId();
        sink.unknownGamepad();
    }

    /** A mapping was saved or the pad changed: read axes again on the next motion event. */
    void mappingChanged() {
        axesDeviceId = -1;
    }

    /** Lets go of everything the game still sees pressed (the gamepad window takes the pad over). */
    void releaseAll() {
        for (int button = 0; button < held.length; button++) {
            if (held[button]) sink.button(button, false);
            held[button] = false;
        }
        if (hatX != 0) sink.button(hatX < 0 ? DPAD_LEFT : DPAD_RIGHT, false);
        if (hatY != 0) sink.button(hatY < 0 ? DPAD_UP : DPAD_DOWN, false);
        hatX = 0;
        hatY = 0;
        if (touchpadDown) sink.button(TOUCHPAD, false);
        touchpadDown = false;
        sink.axes(0, 0, 0, 0, 0, 0);
    }

    /** The DS4 touchpad is a separate pointer device; its click must not become a tap on the screen. */
    boolean onTouch(MotionEvent event) {
        return isPadTouchpad(event) && onTouchpad(event);
    }

    private static boolean isPadTouchpad(MotionEvent event) {
        InputDevice device = event.getDevice();
        if (device == null || device.getVendorId() != SONY_VENDOR_ID) return false;
        return (event.getSource() & InputDevice.SOURCE_TOUCHSCREEN) != InputDevice.SOURCE_TOUCHSCREEN
                && (event.getSource() & InputDevice.SOURCE_CLASS_POINTER) != 0;
    }

    private boolean onTouchpad(MotionEvent event) {
        boolean down = (event.getButtonState() & MotionEvent.BUTTON_PRIMARY) != 0;
        if (down != touchpadDown) {
            touchpadDown = down;
            sink.button(TOUCHPAD, down);
        }
        return true;
    }
}
