package com.sampmobile.game.ui.gamepad;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sampmobile.launcher.utils.LauncherThemeManager;

/** Opens by itself the first time a gamepad is used in game: where the layout, binds and quick commands are. */
public final class GamepadGuide {
    private static final String PREFS = "gamepad_editor";
    private static final String PREF_SHOWN = "guide_shown";

    private static GamepadGuide shown;

    private final Activity activity;
    private final FrameLayout root;
    private final Runnable openLayout;

    /** Shows the guide once per install; openLayout opens the gamepad window. */
    public static void showOnce(Activity activity, Runnable openLayout) {
        if (shown != null || activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_SHOWN, false)) return;
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PREF_SHOWN, true).apply();
        shown = new GamepadGuide(activity, openLayout);
        ViewGroup parent = activity.findViewById(android.R.id.content);
        parent.addView(shown.root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    public static boolean isShown() {
        return shown != null;
    }

    private GamepadGuide(Activity activity, Runnable openLayout) {
        this.activity = activity;
        this.openLayout = openLayout;
        GamepadText.init(activity);
        int accent = LauncherThemeManager.getAccentColor(activity);

        root = new FrameLayout(activity);
        root.setClickable(true);
        root.setBackgroundColor(Color.argb(190, 0, 0, 0));
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(22), dp(18), dp(22), dp(18));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(245, 18, 17, 21));
        background.setStroke(dp(1), Color.argb(60, 255, 255, 255));
        background.setCornerRadius(dp(16));
        card.setBackground(background);

        TextView title = label(GamepadText.t("Gamepad connected", "手柄已连接", "เชื่อมต่อจอยแล้ว", "Геймпад подключён"), 20, accent);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(title, bottom(10));

        String home = GamepadText.homeName();
        String menu = GamepadText.menuName();
        String[][] lines = {
                {"Hold " + menu, "长按 " + menu, "กด " + menu + " ค้าง", "Удержать " + menu,
                        "button layout: put any action on any button, for walking, car, bike, plane, boat",
                        "按键布局：可为步行、汽车、摩托、飞机、船只把任意动作设到任意按键",
                        "รูปแบบปุ่ม: ตั้งการกระทำใดก็ได้ให้ปุ่มใดก็ได้ ทั้งเดิน รถ มอเตอร์ไซค์ เครื่องบิน เรือ",
                        "раскладка: любое действие на любую кнопку — пешком, в машине, на мотоцикле, в самолёте, в лодке"},
                {home, home, home, home,
                        "binds: your chat commands or keys",
                        "绑定：你的聊天命令或按键",
                        "การผูกปุ่ม: คำสั่งแชทหรือปุ่มคีย์บอร์ดของคุณ",
                        "бинды: свои команды в чат или клавиши"},
                {home + " + button", home + " + 按键", home + " + ปุ่ม", home + " + кнопка",
                        "runs the bind on that button",
                        "执行该按键上的绑定",
                        "ใช้การผูกปุ่มของปุ่มนั้น",
                        "выполнить бинд этой кнопки"},
                {menu, menu, menu, menu,
                        "short press = ESC (closes windows, pause menu)",
                        "短按 = ESC（关闭窗口、暂停菜单）",
                        "กดสั้น = ESC (ปิดหน้าต่าง, เมนูหยุด)",
                        "короткое нажатие = ESC (закрыть окно, меню паузы)"},
                {"CMD", "CMD", "CMD", "CMD",
                        "button in the >> strip: saved commands in one tap (can also be a gamepad bind)",
                        ">> 栏中的按钮：一键发送保存的命令（也可设为手柄绑定）",
                        "ปุ่มในแถบ >>: คำสั่งที่บันทึกไว้ในแตะเดียว (ตั้งเป็นการผูกปุ่มจอยได้ด้วย)",
                        "кнопка в полоске >>: сохранённые команды в одно касание (можно и биндом геймпада)"},
        };
        for (String[] line : lines) {
            LinearLayout row = new LinearLayout(activity);
            TextView key = label(GamepadText.t(line[0], line[1], line[2], line[3]), 15, accent);
            key.setTypeface(null, android.graphics.Typeface.BOLD);
            row.addView(key, new LinearLayout.LayoutParams(dp(150), ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(label(GamepadText.t(line[4], line[5], line[6], line[7]), 15, Color.rgb(236, 232, 226)),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            card.addView(row, bottom(8));
        }
        card.addView(label(GamepadText.t(
                "Buttons work wrong? Launcher → Gamepad → \"Set up another gamepad\". The same settings are in the launcher too.",
                "按键不对？启动器 → 手柄 → “设置其他手柄”。这些设置在启动器中也有。",
                "ปุ่มทำงานผิด? ตัวเรียกเกม → จอยเกม → “ตั้งค่าปุ่มจอยอื่น” การตั้งค่าเหล่านี้มีในตัวเรียกเกมด้วย",
                "Кнопки работают не так? Лаунчер → «Геймпад» → «Настроить другой геймпад». Все эти настройки есть и в лаунчере."),
                13, Color.rgb(160, 156, 150)), bottom(14));

        LinearLayout actions = new LinearLayout(activity);
        TextView ok = button(GamepadText.t("Got it", "知道了", "เข้าใจแล้ว", "Понятно") + "  (" + (GamepadText.isXboxLike() ? "A" : "✕") + ")", accent, true);
        ok.setOnClickListener(v -> close());
        actions.addView(ok, weighted(8));
        TextView open = button(GamepadText.t("Open the layout", "打开按键布局", "เปิดรูปแบบปุ่ม", "Открыть раскладку") + "  (" + (GamepadText.isXboxLike() ? "Y" : "△") + ")", accent, false);
        open.setOnClickListener(v -> {
            close();
            openLayout.run();
        });
        actions.addView(open, weighted(0));
        card.addView(actions);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(card);
        root.addView(scroll, new FrameLayout.LayoutParams(Math.min(dp(680), activity.getResources().getDisplayMetrics().widthPixels - dp(40)),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    private void close() {
        if (shown != this) return;
        shown = null;
        ViewGroup parent = (ViewGroup) root.getParent();
        if (parent != null) parent.removeView(root);
    }

    /** Cross / Circle close it, Triangle opens the layout. */
    public static boolean dispatchKey(KeyEvent event) {
        if (shown == null) return false;
        int button = GamepadEditor.buttonFor(event);
        if (button < 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
            GamepadGuide guide = shown;
            if (button == GamepadConfig.CROSS || button == GamepadConfig.CIRCLE || button == GamepadConfig.OPTIONS) {
                guide.close();
            } else if (button == GamepadConfig.TRIANGLE) {
                guide.close();
                guide.openLayout.run();
            }
        }
        return true;
    }

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, activity.getResources().getDisplayMetrics()));
    }

    private TextView label(String text, float sp, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    private TextView button(String text, int accent, boolean primary) {
        TextView view = label(text, 15, primary ? Color.rgb(21, 17, 10) : Color.rgb(244, 242, 238));
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(primary ? accent : Color.argb(242, 35, 34, 39));
        drawable.setStroke(dp(1), primary ? accent : Color.argb(40, 255, 255, 255));
        drawable.setCornerRadius(dp(10));
        view.setBackground(drawable);
        return view;
    }

    private LinearLayout.LayoutParams bottom(int dpValue) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(dpValue);
        return params;
    }

    private LinearLayout.LayoutParams weighted(int rightMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.rightMargin = dp(rightMarginDp);
        return params;
    }
}
