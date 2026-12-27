package com.sampmobile.game.ui.gamepad;

import android.content.Context;

import com.sampmobile.launcher.utils.LocaleManager;

/** Texts of the gamepad window in the client language (English / Chinese / Thai / Russian, like the launcher). */
final class GamepadText {
    private static String language = LocaleManager.LANG_EN;
    /** Look of the connected pad: GamepadMapping.STYLE_*; kept from the last pad seen when none is connected. */
    static int style = GamepadMapping.STYLE_PS;
    private static final String PREFS = "gamepad_editor";
    private static final String PREF_STYLE = "style";

    static final String[] ACTIONS = {
            "none", "sprint", "jump", "enter_vehicle", "action", "aim", "fire", "weapon_prev", "weapon_next", "crouch",
            "look_behind", "accelerate", "brake", "handbrake", "horn", "exit_vehicle", "vehicle_fire", "vehicle_action",
            "submission", "rudder_left", "rudder_right", "drive_by", "yes", "no", "ctrl_back", "scoreboard", "menu",
            "walk", "camera_view",
    };

    /** Keys whose meaning the game's keyboard handling knows (TouchHud::applyVirtualKey). */
    static final String[] KEY_LABELS = {
            "Y", "N", "H", "F", "G", "2", "C", "Q", "E", "B", "Enter", "Alt", "Ctrl", "Space", "Shift", "Tab", "Esc",
            "Num 8", "Num 2", "Num 4", "Num 6", "F8",
    };
    static final int[] KEY_CODES = {53, 42, 36, 34, 35, 9, 31, 45, 33, 30, 66, 57, 113, 62, 59, 61, 111, 152, 146, 148, 150, 138};

    private GamepadText() {}

    static void init(Context context) {
        language = LocaleManager.currentLanguage(context);
        GamepadMapping.init(context);
        android.content.SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        android.view.InputDevice pad = GamepadMapping.connected();
        style = pad != null ? GamepadMapping.styleOf(pad) : prefs.getInt(PREF_STYLE, GamepadMapping.STYLE_PS);
        prefs.edit().putInt(PREF_STYLE, style).apply();
    }

    /** Text in the client language; {HOME}, {MENU} and {BACK} become the connected pad's button names. */
    static String t(String en, String zh, String th, String ru) {
        String text = LocaleManager.LANG_RU.equals(language) ? ru : LocaleManager.LANG_ZH.equals(language) ? zh
                : LocaleManager.LANG_TH.equals(language) ? th : en;
        if (text.indexOf('{') < 0) return text;
        return text.replace("{HOME}", homeName()).replace("{MENU}", menuName()).replace("{BACK}", backName());
    }

    static boolean isXboxLike() {
        return style != GamepadMapping.STYLE_PS;
    }

    static String homeName() {
        return style == GamepadMapping.STYLE_PS ? "PS" : style == GamepadMapping.STYLE_XBOX ? "Xbox" : "Home";
    }

    static String menuName() {
        return style == GamepadMapping.STYLE_PS ? "Options" : style == GamepadMapping.STYLE_XBOX ? "Menu" : "Start";
    }

    static String viewName() {
        return style == GamepadMapping.STYLE_PS ? "Share" : style == GamepadMapping.STYLE_XBOX ? "View" : "Select";
    }

    private static String backName() {
        if (isXboxLike()) return "B";
        return LocaleManager.LANG_RU.equals(language) ? "кружок" : LocaleManager.LANG_ZH.equals(language) ? "圆圈键"
                : LocaleManager.LANG_TH.equals(language) ? "วงกลม" : "Circle";
    }

    static boolean isKnownAction(String action) {
        for (String known : ACTIONS) {
            if (known.equals(action)) return true;
        }
        return false;
    }

    static String state(int state) {
        switch (state) {
            case 0: return t("On foot", "步行", "เดินเท้า", "Пешком");
            case 1: return t("Car", "汽车", "รถยนต์", "Машина");
            case 2: return t("Bike", "摩托/自行车", "มอเตอร์ไซค์", "Мото/вело");
            case 3: return t("Plane", "飞机", "เครื่องบิน", "Самолёт");
            case 4: return t("Helicopter", "直升机", "เฮลิคอปเตอร์", "Вертолёт");
            case 5: return t("Boat", "船", "เรือ", "Лодка");
            case 6: return t("Passenger", "乘客", "ผู้โดยสาร", "Пассажир");
            default: return "";
        }
    }

    static String action(String action, int state) {
        switch (action) {
            case "sprint": return t("Sprint", "冲刺", "วิ่ง", "Бег");
            case "jump": return t("Jump", "跳跃", "กระโดด", "Прыжок");
            case "enter_vehicle":
                return state == 0 ? t("Enter vehicle (hold: passenger)", "上车（长按：乘客）", "ขึ้นรถ (กดค้าง: ผู้โดยสาร)", "Сесть (удерж. — пассажиром)")
                        : t("Enter / exit", "上/下车", "ขึ้น / ลง", "Сесть / выйти");
            case "action": return t("Action", "动作", "แอคชัน", "Действие");
            case "aim": return t("Aim (RMB)", "瞄准（右键）", "เล็ง (RMB)", "Прицел (ПКМ)");
            case "fire": return t("Fire (LMB)", "开火（左键）", "ยิง (LMB)", "Огонь (ЛКМ)");
            case "weapon_prev": return t("Previous weapon", "上一个武器", "อาวุธก่อนหน้า", "Пред. оружие");
            case "weapon_next": return t("Next weapon", "下一个武器", "อาวุธถัดไป", "След. оружие");
            case "crouch": return t("Crouch", "蹲下", "ย่อตัว", "Присесть");
            case "look_behind": return t("Look behind", "向后看", "มองหลัง", "Взгляд назад");
            case "accelerate": return state == 4 ? t("Up", "上升", "ขึ้น", "Вверх") : t("Accelerate", "油门", "เร่ง", "Газ");
            case "brake": return state == 4 ? t("Down", "下降", "ลง", "Вниз") : t("Brake / reverse", "刹车/倒车", "เบรก / ถอย", "Тормоз / назад");
            case "handbrake": return t("Handbrake", "手刹", "เบรกมือ", "Ручник");
            case "horn": return t("Horn / siren", "喇叭/警笛", "แตร / ไซเรน", "Сигнал / сирена");
            case "exit_vehicle": return t("Exit vehicle", "下车", "ลงจากรถ", "Выйти");
            case "vehicle_fire": return t("Vehicle weapon / nitro", "载具武器/氮气", "อาวุธยานพาหนะ / ไนตรัส", "Оружие / нитро");
            case "vehicle_action": return t("Secondary fire", "副武器", "ยิงรอง", "Доп. огонь");
            case "submission": return state == 3 ? t("Landing gear (2)", "起落架 (2)", "ล้อลงจอด (2)", "Шасси (2)") : t("Key 2", "按键 2", "ปุ่ม 2", "Клавиша 2");
            case "rudder_left": return t("Look left / rudder (Q)", "向左看/方向舵 (Q)", "มองซ้าย / หางเสือ (Q)", "Взгляд влево / руль (Q)");
            case "rudder_right": return t("Look right / rudder (E)", "向右看/方向舵 (E)", "มองขวา / หางเสือ (E)", "Взгляд вправо / руль (E)");
            case "drive_by": return t("Drive-by shooting", "车上射击", "ยิงจากรถ", "Стрельба из машины");
            case "yes": return t("Y (yes)", "Y（是）", "Y (ใช่)", "Y (да)");
            case "no": return t("N (no)", "N（否）", "N (ไม่)", "N (нет)");
            case "ctrl_back": return "H";
            case "scoreboard": return t("Player list (TAB)", "玩家列表 (TAB)", "รายชื่อผู้เล่น (TAB)", "Игроки (TAB)");
            case "menu": return t("Menu (ESC)", "菜单 (ESC)", "เมนู (ESC)", "Меню (ESC)");
            case "walk": return t("Walk (ALT)", "慢走 (ALT)", "เดินช้า (ALT)", "Шаг (ALT)");
            case "camera_view": return t("Camera view", "切换视角", "มุมกล้อง", "Вид камеры");
            default: return "—";
        }
    }

    /** Share and Options keep their own two-way meaning and cannot be swapped. */
    static String fixedLabel(int button) {
        if (button == GamepadConfig.SHARE) return t("Tap: camera view · hold: TAB", "短按：视角 · 长按：TAB", "แตะ: มุมกล้อง · กดค้าง: TAB", "Коротко: вид камеры · долго: TAB");
        if (button == GamepadConfig.OPTIONS) return t("Tap: menu · hold: this window", "短按：菜单 · 长按：本窗口", "แตะ: เมนู · กดค้าง: หน้าต่างนี้", "Коротко: меню · удерж.: это окно");
        return null;
    }

    static String key(int keyCode) {
        for (int i = 0; i < KEY_CODES.length; i++) {
            if (KEY_CODES[i] == keyCode) return KEY_LABELS[i];
        }
        return "?";
    }

    static String bindSummary(GamepadConfig.Bind bind) {
        if (bind.isKey) return t("Key ", "按键 ", "ปุ่ม ", "Клавиша ") + key(bind.keyCode);
        if (bind.isPanel) return t("Quick commands", "快捷命令", "คำสั่งด่วน", "Быстрые команды");
        return bind.command.isEmpty() ? t("(empty)", "（空）", "(ว่าง)", "(пусто)") : bind.command;
    }

    static String states(int states) {
        if (states == GamepadConfig.ALL_STATES) return t("Everywhere", "任何状态", "ทุกที่", "Везде");
        StringBuilder out = new StringBuilder();
        for (int state = 0; state < GamepadConfig.STATE_COUNT; state++) {
            if ((states & (1 << state)) == 0) continue;
            if (out.length() > 0) out.append(", ");
            out.append(state(state));
        }
        return out.toString();
    }
}
