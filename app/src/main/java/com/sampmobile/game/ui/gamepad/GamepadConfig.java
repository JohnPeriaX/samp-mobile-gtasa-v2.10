package com.sampmobile.game.ui.gamepad;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * SAMP/gamepad.json, the same file native GamepadInput reads: layout (state x button -> action) and binds.
 * Key names and the default layout mirror Game/GamepadInput.cpp.
 */
public final class GamepadConfig {
    public static final String[] BUTTONS = {
            "cross", "circle", "square", "triangle", "l1", "r1", "l2", "r2", "l3", "r3",
            "share", "options", "touchpad", "dpad_up", "dpad_down", "dpad_left", "dpad_right", "ps",
    };
    public static final int CROSS = 0, CIRCLE = 1, SQUARE = 2, TRIANGLE = 3, L1 = 4, R1 = 5, L2 = 6, R2 = 7,
            L3 = 8, R3 = 9, SHARE = 10, OPTIONS = 11, TOUCHPAD = 12,
            DPAD_UP = 13, DPAD_DOWN = 14, DPAD_LEFT = 15, DPAD_RIGHT = 16, PS = 17, BUTTON_COUNT = 18;
    /** Bind entered as a command list, its button not assigned yet ("button": "none"). */
    public static final int NO_BUTTON = BUTTON_COUNT;

    public static final String[] STATES = {"onfoot", "car", "bike", "plane", "heli", "boat", "passenger"};
    public static final int STATE_COUNT = 7;
    public static final int ALL_STATES = 0x7F;

    public static final class Bind {
        public int button = NO_BUTTON;
        public int states = ALL_STATES;
        public String server = "";
        public boolean isKey;
        public boolean isPanel; // opens the quick commands panel
        public String command = "";
        public int keyCode;

        public Bind copy() {
            Bind bind = new Bind();
            bind.button = button;
            bind.states = states;
            bind.server = server;
            bind.isKey = isKey;
            bind.isPanel = isPanel;
            bind.command = command;
            bind.keyCode = keyCode;
            return bind;
        }

        public boolean worksIn(int state) {
            return (states & (1 << state)) != 0;
        }
    }

    public final String[][] layout = defaultLayout();
    public final List<Bind> binds = new ArrayList<>();
    private final File file;

    private GamepadConfig(File file) {
        this.file = file;
    }

    public static boolean isRemappable(int button) {
        return button != SHARE && button != OPTIONS && button != PS;
    }

    public static String[][] defaultLayout() {
        String[][] layout = new String[STATE_COUNT][BUTTON_COUNT];
        for (String[] row : layout) {
            java.util.Arrays.fill(row, "none");
            row[DPAD_UP] = "yes";
            row[DPAD_DOWN] = "no";
            row[DPAD_LEFT] = "ctrl_back";
            row[TOUCHPAD] = "scoreboard";
            row[OPTIONS] = "menu";
            row[SHARE] = "camera_view";
        }
        String[] onFoot = layout[0];
        onFoot[CROSS] = "sprint";
        onFoot[SQUARE] = "jump";
        onFoot[TRIANGLE] = "enter_vehicle";
        onFoot[CIRCLE] = "action";
        onFoot[L2] = "aim";
        onFoot[R2] = "fire";
        onFoot[L1] = "weapon_prev";
        onFoot[R1] = "weapon_next";
        onFoot[L3] = "crouch";
        onFoot[R3] = "look_behind";
        for (int state = 1; state <= 5; state++) {
            String[] row = layout[state];
            row[R2] = "accelerate";
            row[L2] = "brake";
            row[TRIANGLE] = "exit_vehicle";
            row[R3] = "look_behind";
        }
        for (int state : new int[]{1, 2}) {
            String[] row = layout[state];
            row[R1] = "handbrake";
            row[L3] = "horn";
            row[L1] = "vehicle_fire";
            row[CIRCLE] = "vehicle_action";
            row[SQUARE] = "submission";
            // Q / E: look left / right (with L1 the driver shoots to the side); H is the horn here, already on L3.
            row[DPAD_LEFT] = "rudder_left";
            row[DPAD_RIGHT] = "rudder_right";
        }
        layout[2][CROSS] = "accelerate";
        for (int state : new int[]{3, 4}) {
            String[] row = layout[state];
            row[L1] = "rudder_left";
            row[R1] = "rudder_right";
            row[CIRCLE] = "vehicle_fire";
        }
        layout[3][L3] = "submission";
        layout[4][SQUARE] = "submission";
        String[] boat = layout[5];
        boat[R1] = "handbrake";
        boat[CIRCLE] = "vehicle_fire";
        boat[L3] = "horn";
        String[] passenger = layout[6];
        passenger[TRIANGLE] = "exit_vehicle";
        passenger[L2] = "drive_by";
        passenger[R2] = "fire";
        passenger[L1] = "weapon_prev";
        passenger[R1] = "weapon_next";
        return layout;
    }

    private static int indexOf(String[] keys, String key) {
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equals(key)) return i;
        }
        return -1;
    }

    public static GamepadConfig load(File file) {
        GamepadConfig config = new GamepadConfig(file);
        JSONObject root;
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int offset = 0;
            while (offset < data.length) {
                int read = in.read(data, offset, data.length - offset);
                if (read < 0) break;
                offset += read;
            }
            root = new JSONObject(new String(data, 0, offset, StandardCharsets.UTF_8));
        } catch (Exception missingOrBroken) {
            return config;
        }
        JSONObject layout = root.optJSONObject("layout");
        for (int state = 0; layout != null && state < STATE_COUNT; state++) {
            JSONObject row = layout.optJSONObject(STATES[state]);
            for (int button = 0; row != null && button < BUTTON_COUNT; button++) {
                String action = row.optString(BUTTONS[button], null);
                if (action != null && GamepadText.isKnownAction(action)) config.layout[state][button] = action;
            }
        }
        JSONArray binds = root.optJSONArray("binds");
        for (int i = 0; binds != null && i < binds.length(); i++) {
            JSONObject entry = binds.optJSONObject(i);
            if (entry == null) continue;
            String buttonName = entry.optString("button");
            int button = "none".equals(buttonName) ? NO_BUTTON : indexOf(BUTTONS, buttonName);
            if (button < 0) continue;
            Bind bind = new Bind();
            bind.button = button;
            JSONArray states = entry.optJSONArray("states");
            if (states != null) {
                bind.states = 0;
                for (int s = 0; s < states.length(); s++) {
                    int state = indexOf(STATES, states.optString(s));
                    if (state >= 0) bind.states |= 1 << state;
                }
            }
            bind.server = entry.optString("server", "");
            bind.isKey = "key".equals(entry.optString("type"));
            bind.isPanel = "panel".equals(entry.optString("type"));
            if (bind.isKey) bind.keyCode = entry.optInt("key");
            else if (!bind.isPanel) bind.command = entry.optString("command", "");
            if (bind.states != 0) config.binds.add(bind);
        }
        return config;
    }

    public boolean save() {
        try {
            JSONObject root = new JSONObject();
            JSONObject layoutJson = new JSONObject();
            for (int state = 0; state < STATE_COUNT; state++) {
                JSONObject row = new JSONObject();
                for (int button = 0; button < BUTTON_COUNT; button++) row.put(BUTTONS[button], layout[state][button]);
                layoutJson.put(STATES[state], row);
            }
            root.put("layout", layoutJson);
            JSONArray bindsJson = new JSONArray();
            for (Bind bind : binds) {
                JSONObject entry = new JSONObject();
                entry.put("button", bind.button == NO_BUTTON ? "none" : BUTTONS[bind.button]);
                if (bind.states == ALL_STATES) {
                    entry.put("states", "all");
                } else {
                    JSONArray states = new JSONArray();
                    for (int state = 0; state < STATE_COUNT; state++) {
                        if (bind.worksIn(state)) states.put(STATES[state]);
                    }
                    entry.put("states", states);
                }
                entry.put("server", bind.server);
                entry.put("type", bind.isKey ? "key" : bind.isPanel ? "panel" : "command");
                if (bind.isKey) entry.put("key", bind.keyCode);
                else if (!bind.isPanel) entry.put("command", bind.command);
                bindsJson.put(entry);
            }
            root.put("binds", bindsJson);
            File parent = file.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) return false;
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(root.toString(4).getBytes(StandardCharsets.UTF_8));
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void swap(int state, int first, int second) {
        String action = layout[state][first];
        layout[state][first] = layout[state][second];
        layout[state][second] = action;
    }

    public void resetLayout() {
        String[][] defaults = defaultLayout();
        for (int state = 0; state < STATE_COUNT; state++) {
            System.arraycopy(defaults[state], 0, layout[state], 0, BUTTON_COUNT);
        }
    }

    /** Binds that fire for this button in this state on this server (PS + button). */
    public List<Bind> bindsFor(int button, int state, String server) {
        List<Bind> out = new ArrayList<>();
        for (Bind bind : binds) {
            if (bind.button != button || !bind.worksIn(state)) continue;
            if (!bind.server.isEmpty() && !bind.server.equals(server)) continue;
            out.add(bind);
        }
        return out;
    }
}
