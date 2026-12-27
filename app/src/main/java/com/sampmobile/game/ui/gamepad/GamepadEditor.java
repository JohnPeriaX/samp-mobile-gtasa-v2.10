package com.sampmobile.game.ui.gamepad;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sampmobile.launcher.utils.LauncherThemeManager;

import java.io.File;
import java.util.List;

/**
 * Full-screen gamepad window, the same in the launcher and over the game: layout per player state
 * (tap a label, press another button = swap) and binds (PS + button) as a list or on the gamepad picture.
 */
public final class GamepadEditor {
    public static final int TAB_BINDS = GamepadConfig.STATE_COUNT;
    private static final long OPTIONS_HOLD_MS = 700;
    private static final String PREFS = "gamepad_editor";
    private static final String PREF_BINDS_ON_PAD = "binds_on_pad";

    private static GamepadEditor shown;

    private final Activity activity;
    private final GamepadConfig config;
    private final String server;
    private final Runnable onClosed;
    private final int accent;
    private final FrameLayout root;
    private final LinearLayout tabs;
    private final FrameLayout content;

    private int tab;
    private int swapButton = -1;
    private boolean bindsOnPad;
    private int bindsState;
    private GamepadConfig.Bind draft;
    private int draftIndex = -1;
    private boolean capturing;
    private boolean chainEntry;
    private String notice = "";
    private PadView padView;
    private boolean optionsDown;
    private long optionsDownAt;

    private GamepadEditor(Activity activity, File configFile, int tab, String server, Runnable onClosed) {
        this.activity = activity;
        GamepadText.init(activity);
        this.config = GamepadConfig.load(configFile);
        this.server = server == null ? "" : server;
        this.onClosed = onClosed;
        this.accent = LauncherThemeManager.getAccentColor(activity);
        this.tab = tab;
        this.bindsState = tab < GamepadConfig.STATE_COUNT ? tab : 0;
        this.bindsOnPad = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PREF_BINDS_ON_PAD, false);

        root = new FrameLayout(activity);
        root.setBackgroundColor(Color.rgb(7, 6, 8));
        root.setClickable(true);
        root.setFocusable(true);
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(14);
        page.setPadding(pad, dp(10), pad, dp(10));
        root.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(GamepadText.t("Gamepad", "手柄", "จอยเกม", "Геймпад"), 20, accent);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(0, 0, dp(16), 0);
        header.addView(title);
        HorizontalScrollView tabsScroll = new HorizontalScrollView(activity);
        tabsScroll.setHorizontalScrollBarEnabled(false);
        tabs = new LinearLayout(activity);
        tabsScroll.addView(tabs);
        header.addView(tabsScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = button(GamepadText.t("Close", "关闭", "ปิด", "Закрыть"), false);
        close.setOnClickListener(v -> close());
        header.addView(close);
        page.addView(header);
        TextView closeHint = label(GamepadText.t("Close: PS, Circle or hold Options", "关闭：PS、圆圈键或长按 Options",
                "ปิด: PS, วงกลม หรือกด Options ค้างไว้",
                "Закрыть: PS, кружок или удержать Options"), 11, Color.rgb(110, 106, 100));
        closeHint.setGravity(Gravity.END);
        page.addView(closeHint);

        content = new FrameLayout(activity);
        page.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        render();
    }

    /** Opens the window over the activity; tab is a player state or TAB_BINDS. */
    public static void show(Activity activity, File configFile, int tab, String server, Runnable onClosed) {
        if (shown != null) shown.close();
        shown = new GamepadEditor(activity, configFile, tab, server, onClosed);
        ViewGroup parent = activity.findViewById(android.R.id.content);
        parent.addView(shown.root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shown.root.requestFocus();
    }

    public static boolean isShown() {
        return shown != null;
    }

    public static void closeShown() {
        if (shown != null) shown.close();
    }

    /** Gamepad press while the window is open; button is a GamepadConfig index. */
    public static void onPadButton(int button, boolean isDown) {
        if (shown != null) shown.handlePad(button, isDown);
    }

    private void close() {
        if (shown != this) return;
        shown = null;
        hideKeyboard();
        ViewGroup parent = (ViewGroup) root.getParent();
        if (parent != null) parent.removeView(root);
        if (onClosed != null) onClosed.run();
    }

    private void handlePad(int button, boolean isDown) {
        if (button == GamepadConfig.OPTIONS) {
            if (isDown) {
                optionsDown = true;
                optionsDownAt = System.currentTimeMillis();
                root.postDelayed(() -> {
                    if (optionsDown && System.currentTimeMillis() - optionsDownAt >= OPTIONS_HOLD_MS) close();
                }, OPTIONS_HOLD_MS);
            } else {
                optionsDown = false;
            }
            return;
        }
        if (!isDown || button < 0 || button >= GamepadConfig.BUTTON_COUNT) return;
        if (padView != null) padView.flash(button);

        if (tab == TAB_BINDS && draft != null && capturing) {
            if (button == GamepadConfig.PS) return; // PS is the modifier itself
            draft.button = button;
            capturing = false;
            notice = "";
            render();
            return;
        }
        if (tab < GamepadConfig.STATE_COUNT && swapButton >= 0) {
            if (button != swapButton && GamepadConfig.isRemappable(button)) {
                config.swap(tab, swapButton, button);
                config.save();
            }
            swapButton = -1;
            render();
            return;
        }
        if (button == GamepadConfig.CIRCLE || button == GamepadConfig.PS) {
            if (draft != null || chainEntry) {
                draft = null;
                chainEntry = false;
                render();
            } else {
                close();
            }
        }
    }

    // ---- Pages ----

    private void render() {
        tabs.removeAllViews();
        for (int i = 0; i <= GamepadConfig.STATE_COUNT; i++) {
            final int index = i;
            TextView view = button(i == TAB_BINDS ? GamepadText.t("Binds", "绑定", "ปุ่มลัด", "Бинды") : GamepadText.state(i), tab == i);
            view.setOnClickListener(v -> {
                tab = index;
                swapButton = -1;
                if (index < GamepadConfig.STATE_COUNT) bindsState = index;
                render();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.rightMargin = dp(6);
            tabs.addView(view, params);
        }
        content.removeAllViews();
        padView = null;
        if (tab == TAB_BINDS) renderBinds();
        else renderLayout();
    }

    private void renderLayout() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        padView = new PadView(activity, accent);
        padView.setSelected(swapButton);
        padView.setLabels(new PadView.Labels() {
            @Override
            public String text(int button) {
                String fixed = GamepadText.fixedLabel(button);
                return fixed != null ? fixed : GamepadText.action(config.layout[tab][button], tab);
            }

            @Override
            public boolean dim(int button) {
                return GamepadText.fixedLabel(button) != null || "none".equals(config.layout[tab][button]);
            }
        });
        padView.setListener(button -> {
            if (!GamepadConfig.isRemappable(button)) return;
            swapButton = swapButton == button ? -1 : button;
            render();
        });
        LinearLayout.LayoutParams padParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        padParams.topMargin = dp(6);
        column.addView(padView, padParams);

        TextView sticks = label(GamepadText.t("Left stick: move / steer  ·  Right stick: camera  ·  PS + button: bind",
                "左摇杆：移动/转向  ·  右摇杆：视角  ·  PS + 按键：绑定",
                "อนาล็อกซ้าย: เดิน / บังคับ  ·  อนาล็อกขวา: กล้อง  ·  PS + ปุ่ม: ปุ่มลัด",
                "Левый стик — ходьба / руль  ·  Правый — камера  ·  PS + кнопка — бинд"), 12, Color.rgb(160, 156, 150));
        sticks.setGravity(Gravity.CENTER);
        column.addView(sticks);

        LinearLayout bottom = new LinearLayout(activity);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(0, dp(6), 0, 0);
        TextView hint = label(swapButton >= 0
                ? GamepadText.t("Now press another gamepad button: their actions swap (press the same one to cancel)",
                "现在按另一个手柄按键：两者功能互换（按同一键取消）",
                "กดปุ่มอื่นบนจอย: การทำงานจะสลับกัน (กดปุ่มเดิมเพื่อยกเลิก)",
                "Теперь нажмите другую кнопку на геймпаде — действия поменяются местами (та же кнопка — отмена)")
                : GamepadText.t("Tap a label, then press another gamepad button to swap their actions. Changes save at once.",
                "点击标签，再按另一个手柄按键即可互换功能。修改立即保存。",
                "แตะป้ายชื่อ แล้วกดปุ่มอื่นบนจอยเพื่อสลับการทำงาน บันทึกทันที",
                "Коснитесь подписи и нажмите другую кнопку на геймпаде — действия поменяются местами. Сохраняется сразу."),
                13, swapButton >= 0 ? accent : Color.rgb(160, 156, 150));
        bottom.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView reset = button(GamepadText.t("Reset to standard", "恢复默认", "คืนค่ามาตรฐาน", "Сбросить к стандартной"), false);
        reset.setOnClickListener(v -> {
            config.resetLayout();
            config.save();
            swapButton = -1;
            render();
        });
        bottom.addView(reset);
        column.addView(bottom);
        content.addView(column);
    }

    private void renderBinds() {
        LinearLayout row = new LinearLayout(activity);
        LinearLayout left = new LinearLayout(activity);
        left.setOrientation(LinearLayout.VERTICAL);
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout toolbar = new LinearLayout(activity);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(0, dp(6), 0, dp(4));
        TextView add = button(GamepadText.t("+ Add bind", "+ 添加绑定", "+ เพิ่มปุ่มลัด", "+ Добавить бинд"), false);
        add.setOnClickListener(v -> startEdit(-1, GamepadConfig.NO_BUTTON));
        toolbar.addView(add, marginRight(8));
        TextView chain = button(GamepadText.t("Commands in a row", "连续输入指令", "คำสั่งต่อเนื่อง", "Команды подряд"), chainEntry);
        chain.setOnClickListener(v -> {
            draft = null;
            chainEntry = true;
            render();
        });
        toolbar.addView(chain, marginRight(8));
        toolbar.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1));
        TextView asList = button(GamepadText.t("List", "列表", "รายการ", "Список"), !bindsOnPad);
        asList.setOnClickListener(v -> setBindsOnPad(false));
        toolbar.addView(asList, marginRight(4));
        TextView asPad = button(GamepadText.t("Gamepad", "手柄", "จอยเกม", "Геймпад"), bindsOnPad);
        asPad.setOnClickListener(v -> setBindsOnPad(true));
        toolbar.addView(asPad);
        left.addView(toolbar);

        if (bindsOnPad) renderBindsPad(left);
        else renderBindsList(left);

        boolean panel = draft != null || chainEntry;
        if (panel) {
            ScrollView editorScroll = new ScrollView(activity);
            editorScroll.setBackground(box(Color.argb(242, 23, 22, 26), Color.argb(36, 255, 255, 255), 14));
            LinearLayout editor = new LinearLayout(activity);
            editor.setOrientation(LinearLayout.VERTICAL);
            editor.setPadding(dp(14), dp(10), dp(14), dp(12));
            editorScroll.addView(editor);
            if (chainEntry) renderChainEditor(editor);
            else renderBindEditor(editor);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, bindsOnPad ? 0.75f : 0.9f);
            params.leftMargin = dp(12);
            row.addView(editorScroll, params);
        }
        content.addView(row);
    }

    private void setBindsOnPad(boolean onPad) {
        bindsOnPad = onPad;
        activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PREF_BINDS_ON_PAD, onPad).apply();
        render();
    }

    private void renderBindsList(LinearLayout left) {
        left.addView(label(GamepadText.t("In game: hold PS + button.  \"?\" = no button yet, tap it to assign",
                "游戏中：按住 PS + 按键。“?” = 未分配按键，点击即可分配",
                "ในเกม: กด PS ค้าง + ปุ่ม  “?” = ยังไม่มีปุ่ม แตะเพื่อกำหนด",
                "В игре: зажать PS + кнопку.  «?» — кнопка не назначена, коснитесь, чтобы назначить"), 12, Color.rgb(160, 156, 150)));
        ScrollView scroll = new ScrollView(activity);
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        left.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (config.binds.isEmpty()) {
            list.addView(label(GamepadText.t("No binds yet", "暂无绑定", "ยังไม่มีปุ่มลัด", "Биндов пока нет"), 14, Color.rgb(160, 156, 150)));
            return;
        }
        String[] groups = {
                GamepadText.t("Everywhere", "任何状态", "ทุกที่", "Везде"),
                GamepadText.t("On foot", "步行", "เดินเท้า", "Пешком"),
                GamepadText.t("In vehicles", "载具中", "ในยานพาหนะ", "В транспорте"),
                GamepadText.t("No button yet", "未分配按键", "ยังไม่มีปุ่ม", "Без кнопки"),
        };
        for (int group = 0; group < groups.length; group++) {
            boolean header = false;
            for (int i = 0; i < config.binds.size(); i++) {
                GamepadConfig.Bind bind = config.binds.get(i);
                if (groupOf(bind) != group) continue;
                if (!header) {
                    TextView title = label(groups[group], 14, accent);
                    title.setPadding(0, dp(10), 0, dp(4));
                    list.addView(title);
                    header = true;
                }
                list.addView(bindRow(i, bind));
            }
        }
    }

    private static int groupOf(GamepadConfig.Bind bind) {
        if (bind.button == GamepadConfig.NO_BUTTON) return 3;
        if (bind.states == GamepadConfig.ALL_STATES) return 0;
        if (bind.worksIn(0)) return 1;
        return 2;
    }

    private View bindRow(int index, GamepadConfig.Bind bind) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), dp(6), dp(8), dp(6));
        boolean selected = draft != null && draftIndex == index;
        row.setBackground(box(selected ? PadView.withAlpha(accent, 60) : Color.argb(235, 23, 22, 26),
                selected ? accent : Color.argb(36, 255, 255, 255), 10));
        row.addView(new ChipView(activity, bind.button), new LinearLayout.LayoutParams(dp(54), dp(30)));
        LinearLayout texts = new LinearLayout(activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(10), 0, dp(6), 0);
        TextView summary = label(GamepadText.bindSummary(bind), 15, Color.rgb(244, 242, 238));
        summary.setSingleLine(true);
        summary.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(summary);
        String details = GamepadText.states(bind.states) + (bind.server.isEmpty()
                ? GamepadText.t(" · all servers", " · 所有服务器", " · ทุกเซิร์ฟเวอร์", " · все серверы")
                : GamepadText.t(" · this server", " · 本服务器", " · เซิร์ฟเวอร์นี้", " · только этот сервер"));
        if (!bind.server.isEmpty() && !bind.server.equals(server)) details += " (" + bind.server + ")";
        TextView detailView = label(details, 12, Color.rgb(160, 156, 150));
        detailView.setSingleLine(true);
        detailView.setEllipsize(TextUtils.TruncateAt.END);
        texts.addView(detailView);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView delete = button(GamepadText.t("Delete", "删除", "ลบ", "Удалить"), false);
        delete.setOnClickListener(v -> {
            config.binds.remove(index);
            config.save();
            draft = null;
            render();
        });
        row.addView(delete);
        row.setOnClickListener(v -> startEdit(index, bind.button));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        row.setLayoutParams(params);
        return row;
    }

    /** Binds on the gamepad picture for one player state: which buttons are taken and by what. */
    private void renderBindsPad(LinearLayout left) {
        HorizontalScrollView statesScroll = new HorizontalScrollView(activity);
        statesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout states = new LinearLayout(activity);
        for (int state = 0; state < GamepadConfig.STATE_COUNT; state++) {
            final int index = state;
            TextView chip = button(GamepadText.state(state), bindsState == state);
            chip.setOnClickListener(v -> {
                bindsState = index;
                render();
            });
            states.addView(chip, marginRight(6));
        }
        statesScroll.addView(states);
        left.addView(statesScroll);

        padView = new PadView(activity, accent);
        padView.setSelected(draft != null && draft.button != GamepadConfig.NO_BUTTON ? draft.button : -1);
        padView.setLabels(new PadView.Labels() {
            @Override
            public String text(int button) {
                if (button == GamepadConfig.OPTIONS || button == GamepadConfig.PS) return GamepadText.t("not for binds", "不可绑定", "ใช้เป็นปุ่มลัดไม่ได้", "не для биндов");
                List<GamepadConfig.Bind> binds = config.bindsFor(button, bindsState, server);
                if (binds.isEmpty()) return GamepadText.t("free", "空闲", "ว่าง", "свободно");
                String first = GamepadText.bindSummary(binds.get(0));
                return binds.size() == 1 ? first : first + " +" + (binds.size() - 1);
            }

            @Override
            public boolean dim(int button) {
                return button == GamepadConfig.OPTIONS || config.bindsFor(button, bindsState, server).isEmpty();
            }

            @Override
            public boolean free(int button) {
                return button != GamepadConfig.OPTIONS && button != GamepadConfig.PS
                        && config.bindsFor(button, bindsState, server).isEmpty();
            }
        });
        padView.setListener(button -> {
            if (button == GamepadConfig.OPTIONS || button == GamepadConfig.PS) return;
            List<GamepadConfig.Bind> binds = config.bindsFor(button, bindsState, server);
            startEdit(binds.isEmpty() ? -1 : config.binds.indexOf(binds.get(0)), button);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        params.topMargin = dp(6);
        left.addView(padView, params);
    }

    private void startEdit(int index, int button) {
        chainEntry = false;
        notice = "";
        if (index >= 0 && index < config.binds.size()) {
            draftIndex = index;
            draft = config.binds.get(index).copy();
        } else {
            draftIndex = -1;
            draft = new GamepadConfig.Bind();
            draft.button = button;
            if (bindsOnPad) draft.states = 1 << bindsState;
        }
        capturing = draft.button == GamepadConfig.NO_BUTTON;
        render();
    }

    private void renderBindEditor(LinearLayout editor) {
        editor.addView(heading(GamepadText.t("Button (with PS held)", "按键（按住 PS 时）", "ปุ่ม (กด PS ค้างไว้)", "Кнопка (вместе с PS)")));
        LinearLayout buttonField = new LinearLayout(activity);
        buttonField.setGravity(Gravity.CENTER);
        buttonField.setPadding(dp(8), dp(6), dp(8), dp(6));
        buttonField.setBackground(box(Color.argb(242, 35, 34, 39), capturing ? accent : Color.argb(40, 255, 255, 255), 10));
        if (capturing || draft.button == GamepadConfig.NO_BUTTON) {
            buttonField.addView(label(capturing ? GamepadText.t("Press a gamepad button…", "请按手柄按键…", "กดปุ่มบนจอย…", "Нажмите кнопку на геймпаде…")
                    : GamepadText.t("Tap, then press a gamepad button", "点击后按手柄按键", "แตะ แล้วกดปุ่มบนจอย", "Коснитесь и нажмите кнопку на геймпаде"),
                    14, capturing ? accent : Color.rgb(160, 156, 150)));
        } else {
            buttonField.addView(new ChipView(activity, draft.button), new LinearLayout.LayoutParams(dp(64), dp(32)));
        }
        buttonField.setOnClickListener(v -> {
            capturing = !capturing;
            render();
        });
        editor.addView(buttonField, fullWidth(10));

        editor.addView(heading(GamepadText.t("What it does", "功能", "การทำงาน", "Что делает")));
        LinearLayout type = new LinearLayout(activity);
        TextView command = button(GamepadText.t("Chat command", "聊天指令", "คำสั่งแชท", "Команда в чат"), !draft.isKey && !draft.isPanel);
        command.setOnClickListener(v -> {
            draft.isKey = false;
            draft.isPanel = false;
            render();
        });
        TextView key = button(GamepadText.t("Keyboard key", "键盘按键", "ปุ่มคีย์บอร์ด", "Клавиша"), draft.isKey);
        key.setOnClickListener(v -> {
            draft.isKey = true;
            draft.isPanel = false;
            render();
        });
        TextView panel = button(GamepadText.t("Quick commands", "快捷命令", "คำสั่งด่วน", "Быстрые команды"), draft.isPanel);
        panel.setOnClickListener(v -> {
            draft.isKey = false;
            draft.isPanel = true;
            render();
        });
        type.addView(command, weighted(6));
        type.addView(key, weighted(6));
        type.addView(panel, weighted(0));
        editor.addView(type, fullWidth(8));
        if (draft.isPanel) {
            editor.addView(label(GamepadText.t("Opens the CMD panel with your saved commands.", "打开保存命令的 CMD 面板。",
                    "เปิดแผง CMD พร้อมคำสั่งที่บันทึกไว้", "Открывает панель CMD с сохранёнными командами."), 12, Color.rgb(160, 156, 150)), fullWidth(10));
        } else if (!draft.isKey) {
            EditText input = new EditText(activity);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
            input.setText(draft.command);
            input.setHint(GamepadText.t("For example /lock", "例如 /lock", "เช่น /lock", "Например /lock"));
            input.setTextColor(Color.rgb(244, 242, 238));
            input.setHintTextColor(Color.rgb(110, 106, 100));
            input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            input.setBackground(box(Color.argb(245, 12, 11, 14), PadView.withAlpha(accent, 180), 10));
            input.setPadding(dp(10), dp(8), dp(10), dp(8));
            input.addTextChangedListener(new SimpleWatcher(text -> draft.command = text.trim()));
            input.setOnEditorActionListener((v, actionId, event) -> {
                hideKeyboard();
                return true;
            });
            editor.addView(input, fullWidth(10));
        } else {
            LinearLayout keys = null;
            for (int i = 0; i < GamepadText.KEY_CODES.length; i++) {
                if (i % 6 == 0) {
                    keys = new LinearLayout(activity);
                    editor.addView(keys, fullWidth(4));
                }
                final int code = GamepadText.KEY_CODES[i];
                TextView option = button(GamepadText.KEY_LABELS[i], draft.keyCode == code);
                option.setOnClickListener(v -> {
                    draft.keyCode = code;
                    render();
                });
                keys.addView(option, weighted(4));
            }
            for (int i = GamepadText.KEY_CODES.length % 6; i > 0 && i < 6; i++) keys.addView(new View(activity), weighted(4));
        }

        editor.addView(heading(GamepadText.t("Works in", "生效状态", "ใช้ได้ใน", "Где работает")));
        LinearLayout statesRow = new LinearLayout(activity);
        TextView everywhere = button(GamepadText.t("Everywhere", "任何状态", "ทุกที่", "Везде"), draft.states == GamepadConfig.ALL_STATES);
        everywhere.setOnClickListener(v -> {
            draft.states = GamepadConfig.ALL_STATES;
            render();
        });
        statesRow.addView(everywhere, weighted(4));
        editor.addView(statesRow, fullWidth(4));
        for (int state = 0; state < GamepadConfig.STATE_COUNT; state++) {
            if ((state + 1) % 4 == 0) {
                statesRow = new LinearLayout(activity);
                editor.addView(statesRow, fullWidth(4));
            }
            final int bit = 1 << state;
            TextView chip = button(GamepadText.state(state), draft.states != GamepadConfig.ALL_STATES && (draft.states & bit) != 0);
            chip.setOnClickListener(v -> {
                draft.states = draft.states == GamepadConfig.ALL_STATES ? bit : draft.states ^ bit;
                render();
            });
            statesRow.addView(chip, weighted(4));
        }

        editor.addView(heading(GamepadText.t("Server", "服务器", "เซิร์ฟเวอร์", "Сервер")));
        LinearLayout scope = new LinearLayout(activity);
        TextView all = button(GamepadText.t("All servers", "所有服务器", "ทุกเซิร์ฟเวอร์", "Все серверы"), draft.server.isEmpty());
        all.setOnClickListener(v -> {
            draft.server = "";
            render();
        });
        String serverLabel = GamepadText.t("Only this server", "仅本服务器", "เฉพาะเซิร์ฟเวอร์นี้", "Только этот сервер");
        TextView only = button(server.isEmpty() ? serverLabel : serverLabel + "\n" + server, !draft.server.isEmpty());
        only.setOnClickListener(v -> {
            if (server.isEmpty()) return;
            draft.server = server;
            render();
        });
        scope.addView(all, weighted(6));
        scope.addView(only, weighted(0));
        editor.addView(scope, fullWidth(10));

        if (!notice.isEmpty()) editor.addView(label(notice, 13, Color.rgb(240, 85, 90)));
        LinearLayout actions = new LinearLayout(activity);
        TextView save = button(GamepadText.t("Save", "保存", "บันทึก", "Сохранить"), true);
        save.setOnClickListener(v -> saveDraft());
        TextView cancel = button(GamepadText.t("Cancel", "取消", "ยกเลิก", "Отмена"), false);
        cancel.setOnClickListener(v -> {
            draft = null;
            hideKeyboard();
            render();
        });
        actions.addView(save, weighted(6));
        actions.addView(cancel, weighted(0));
        editor.addView(actions, fullWidth(0));
    }

    private void saveDraft() {
        if (draft.button == GamepadConfig.NO_BUTTON) {
            notice = GamepadText.t("Choose a button first", "请先选择按键", "เลือกปุ่มก่อน", "Сначала выберите кнопку");
        } else if (draft.isKey ? draft.keyCode == 0 : !draft.isPanel && draft.command.isEmpty()) {
            notice = draft.isKey ? GamepadText.t("Choose a key", "请选择按键", "เลือกปุ่มคีย์บอร์ด", "Выберите клавишу")
                    : GamepadText.t("Type a command", "请输入指令", "พิมพ์คำสั่ง", "Введите команду");
        } else if (draft.states == 0) {
            notice = GamepadText.t("Choose where it works", "请选择生效状态", "เลือกว่าใช้ได้ที่ไหน", "Выберите, где работает");
        } else {
            if (draft.isKey || draft.isPanel) draft.command = "";
            if (draftIndex >= 0 && draftIndex < config.binds.size()) config.binds.set(draftIndex, draft);
            else config.binds.add(draft);
            config.save();
            draft = null;
            notice = "";
            hideKeyboard();
        }
        render();
    }

    /** Several commands at once, one per line; their buttons are assigned later (the "?" rows). */
    private void renderChainEditor(LinearLayout editor) {
        editor.addView(heading(GamepadText.t("Commands, one per line", "指令，每行一条", "คำสั่ง บรรทัดละหนึ่งคำสั่ง", "Команды, по одной на строку")));
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        input.setMinLines(6);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setHint("/lock\n/engine\n/time");
        input.setTextColor(Color.rgb(244, 242, 238));
        input.setHintTextColor(Color.rgb(110, 106, 100));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setBackground(box(Color.argb(245, 12, 11, 14), PadView.withAlpha(accent, 180), 10));
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        editor.addView(input, fullWidth(10));
        editor.addView(label(GamepadText.t("Then tap a \"?\" row and press its button on the gamepad.",
                "然后点击“?”行并按下手柄上的按键。", "จากนั้นแตะแถว “?” แล้วกดปุ่มบนจอย", "Потом коснитесь строки «?» и нажмите для неё кнопку на геймпаде."),
                12, Color.rgb(160, 156, 150)));
        LinearLayout actions = new LinearLayout(activity);
        actions.setPadding(0, dp(10), 0, 0);
        TextView add = button(GamepadText.t("Add", "添加", "เพิ่ม", "Добавить"), true);
        add.setOnClickListener(v -> {
            for (String line : input.getText().toString().split("\n")) {
                String command = line.trim();
                if (command.isEmpty()) continue;
                GamepadConfig.Bind bind = new GamepadConfig.Bind();
                bind.command = command;
                config.binds.add(bind);
            }
            config.save();
            chainEntry = false;
            hideKeyboard();
            render();
        });
        TextView cancel = button(GamepadText.t("Cancel", "取消", "ยกเลิก", "Отмена"), false);
        cancel.setOnClickListener(v -> {
            chainEntry = false;
            hideKeyboard();
            render();
        });
        actions.addView(add, weighted(6));
        actions.addView(cancel, weighted(0));
        editor.addView(actions);
    }

    // ---- Small view helpers ----

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, activity.getResources().getDisplayMetrics()));
    }

    private GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(Math.max(1, dp(1)), stroke);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private TextView label(String text, float sp, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    private TextView heading(String text) {
        TextView view = label(text, 13, accent);
        view.setPadding(0, dp(4), 0, dp(4));
        return view;
    }

    private TextView button(String text, boolean selected) {
        TextView view = label(text, 14, selected ? Color.rgb(21, 17, 10) : Color.rgb(244, 242, 238));
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(12), dp(7), dp(12), dp(7));
        view.setBackground(box(selected ? accent : Color.argb(242, 35, 34, 39), selected ? accent : Color.argb(40, 255, 255, 255), 10));
        return view;
    }

    private LinearLayout.LayoutParams marginRight(int dpValue) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(dpValue);
        return params;
    }

    private LinearLayout.LayoutParams weighted(int rightMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.rightMargin = dp(rightMarginDp);
        return params;
    }

    private LinearLayout.LayoutParams fullWidth(int bottomMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(bottomMarginDp);
        return params;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    private interface TextSink {
        void accept(String text);
    }

    private static final class SimpleWatcher implements android.text.TextWatcher {
        private final TextSink sink;

        SimpleWatcher(TextSink sink) {
            this.sink = sink;
        }

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {}

        @Override
        public void afterTextChanged(android.text.Editable s) {
            sink.accept(s.toString());
        }
    }

    @SuppressLint("ViewConstructor")
    private final class ChipView extends View {
        private final int button;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);

        ChipView(Context context, int button) {
            super(context);
            this.button = button;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            PadView.drawChip(canvas, new RectF(2, 2, getWidth() - 2, getHeight() - 2), button, paint, text, accent);
        }
    }

    /** Gamepad key from KeyEvent; returns a GamepadConfig index or -1. */
    public static int buttonFor(KeyEvent event) {
        switch (event.getKeyCode()) {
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

    /** Activity key hook while the window is open: gamepad keys go to the window, nothing else is taken. */
    public static boolean dispatchKey(KeyEvent event) {
        if (shown == null) return false;
        int source = event.getSource();
        boolean fromPad = (source & android.view.InputDevice.SOURCE_GAMEPAD) == android.view.InputDevice.SOURCE_GAMEPAD
                || (source & android.view.InputDevice.SOURCE_JOYSTICK) == android.view.InputDevice.SOURCE_JOYSTICK
                || (source & android.view.InputDevice.SOURCE_DPAD) == android.view.InputDevice.SOURCE_DPAD
                    && event.getDevice() != null && (event.getDevice().getSources() & android.view.InputDevice.SOURCE_GAMEPAD) != 0;
        if (!fromPad) return false;
        int button = buttonFor(event);
        if (button < 0) return false;
        if (event.getRepeatCount() == 0) onPadButton(button, event.getAction() == KeyEvent.ACTION_DOWN);
        return true;
    }
}
