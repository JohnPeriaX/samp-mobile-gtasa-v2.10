package com.sampmobile.game.ui.gamepad;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sampmobile.launcher.utils.LauncherThemeManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Saved chat lines opened from the CMD button of the RP strip (or a gamepad bind): one tap sends.
 * Tiles in user-arranged columns over the whole screen, so nothing needs scrolling; tabs for roles (mechanic,
 * police...). A line may be a command or plain chat text; several lines are sent one by one with a pause;
 * {myid}, {nick}, {time} are filled in; any other {placeholder} opens the chat with the text before it.
 * Stored in SAMP/quick_commands.json.
 */
public final class QuickCommands {
    public interface Host {
        void send(String text);

        void openChat(String text);
    }

    private static final class Entry {
        String text;
        boolean keepOpen; // send without closing the panel, for lines sent one after another
        String server = ""; // "" = every server, else "host:port"
        int delayMs = 1000; // pause between the lines of a multi-line entry

        Entry(String text) {
            this.text = text;
        }
    }

    private static final class Tab {
        String name;
        final List<List<Entry>> columns = new ArrayList<>();

        Tab(String name) {
            this.name = name;
        }
    }

    private static final int MODE_LIST = 0;
    private static final int MODE_EDIT = 1;
    private static final int MODE_FORM = 2;
    private static final int MODE_TAB_NAME = 3;
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]*)\\}");
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());

    private static QuickCommands shown;

    private final Activity activity;
    private final File file;
    private final Host host;
    private final String server;
    private final int playerId;
    private final String nick;
    private final int accent;
    private final List<Tab> tabs = new ArrayList<>();
    private int tab; // current tab
    private int startTab = -1; // tab opened first: -1 = the last used one
    private final FrameLayout root;
    private final LinearLayout page;
    private int mode = MODE_LIST;
    private Entry picked; // edit mode: tile being moved / changed
    private Entry editing; // form: entry being changed, null = new
    private boolean renamingTab;
    private int selColumn, selRow; // gamepad selection in the grid
    private final List<List<TextView>> tiles = new ArrayList<>(); // visible tiles per column (list mode)
    private final List<List<Entry>> visible = new ArrayList<>();

    public static boolean isShown() {
        return shown != null;
    }

    /** Opens the panel, or closes it when it is already open; host null = launcher (edit only, nothing is sent). */
    public static void toggle(Activity activity, File file, String server, int playerId, String nick, Host host) {
        if (shown != null) {
            shown.close();
            return;
        }
        shown = new QuickCommands(activity, file, server, playerId, nick, host);
        ViewGroup parent = activity.findViewById(android.R.id.content);
        parent.addView(shown.root, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private QuickCommands(Activity activity, File file, String server, int playerId, String nick, Host host) {
        this.activity = activity;
        this.file = file;
        this.server = server == null ? "" : server;
        this.playerId = playerId;
        this.nick = nick == null ? "" : nick;
        this.host = host;
        this.accent = LauncherThemeManager.getAccentColor(activity);
        GamepadText.init(activity);
        load();

        root = new FrameLayout(activity);
        root.setClickable(true);
        root.setBackgroundColor(Color.argb(170, 0, 0, 0));
        page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(14), dp(10), dp(14), dp(10));
        root.addView(page, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.post(this::render); // the grid needs the real size
    }

    private void close() {
        if (shown != this) return;
        shown = null;
        hideKeyboard();
        ViewGroup parent = (ViewGroup) root.getParent();
        if (parent != null) parent.removeView(root);
    }

    // ---- Storage ----

    private static String mainTabName() {
        return GamepadText.t("Main", "主要", "หลัก", "Основная");
    }

    private void load() {
        tabs.clear();
        int lastTab = 0;
        try {
            if (file.isFile()) {
                JSONObject json = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
                JSONArray list = json.optJSONArray("tabs");
                for (int t = 0; list != null && t < list.length(); t++) {
                    JSONObject item = list.getJSONObject(t);
                    Tab loaded = new Tab(item.optString("name", mainTabName()));
                    JSONArray columns = item.optJSONArray("columns");
                    for (int c = 0; columns != null && c < columns.length(); c++) {
                        loaded.columns.add(readEntries(columns.optJSONArray(c)));
                    }
                    if (item.has("commands")) loaded.columns.add(readEntries(item.optJSONArray("commands"))); // first test format
                    tabs.add(loaded);
                }
                lastTab = json.optInt("lastTab", 0);
                startTab = json.optInt("startTab", -1);
            }
        } catch (Exception ignored) {
            // unreadable file: start with one empty tab
        }
        if (tabs.isEmpty()) tabs.add(new Tab(mainTabName()));
        if (startTab >= tabs.size()) startTab = -1;
        tab = Math.max(0, Math.min(startTab >= 0 ? startTab : lastTab, tabs.size() - 1));
    }

    private static List<Entry> readEntries(JSONArray array) {
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; array != null && i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) continue;
            String text = item.optString("text", "").trim();
            if (text.isEmpty()) continue;
            Entry entry = new Entry(text);
            entry.keepOpen = item.optBoolean("keepOpen", false);
            entry.server = item.optString("server", "");
            entry.delayMs = Math.max(0, item.optInt("delayMs", 1000));
            entries.add(entry);
        }
        return entries;
    }

    private void save() {
        try {
            JSONArray list = new JSONArray();
            for (Tab saved : tabs) {
                JSONArray columns = new JSONArray();
                for (List<Entry> column : saved.columns) {
                    JSONArray entries = new JSONArray();
                    for (Entry entry : column) {
                        entries.put(new JSONObject().put("text", entry.text).put("keepOpen", entry.keepOpen)
                                .put("server", entry.server).put("delayMs", entry.delayMs));
                    }
                    columns.put(entries);
                }
                list.put(new JSONObject().put("name", saved.name).put("columns", columns));
            }
            File dir = file.getParentFile();
            if (dir != null) dir.mkdirs();
            JSONObject json = new JSONObject().put("tabs", list).put("lastTab", tab).put("startTab", startTab);
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            // nothing to do without storage
        }
    }

    // ---- Grid geometry ----

    private int gridWidth() {
        return root.getWidth() - page.getPaddingLeft() - page.getPaddingRight();
    }

    /** About 190 dp per column: 6 columns on a 10" tablet, 3-4 on a phone. */
    private int columnsOnScreen() {
        return Math.max(1, gridWidth() / dp(190));
    }

    private boolean shownHere(Entry entry) {
        return entry.server.isEmpty() || entry.server.equals(server);
    }

    // ---- Pages ----

    private void render() {
        page.removeAllViews();
        tiles.clear();
        visible.clear();
        if (mode == MODE_FORM) {
            renderForm();
            return;
        }
        if (mode == MODE_TAB_NAME) {
            renderTabName();
            return;
        }
        renderTopBar();
        if (mode == MODE_EDIT) renderEditBar();
        renderGrid();
    }

    private void renderTopBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tabRow = new LinearLayout(activity);
        for (int i = 0; i < tabs.size(); i++) {
            final int index = i;
            TextView chip = button(tabs.get(i).name, i == tab);
            chip.setOnClickListener(v -> {
                tab = index;
                picked = null;
                save(); // remembers the last used tab
                render();
            });
            tabRow.addView(chip, marginRight(6));
        }
        TextView addTab = button("+", false);
        addTab.setOnClickListener(v -> {
            renamingTab = false;
            mode = MODE_TAB_NAME;
            render();
        });
        tabRow.addView(addTab);
        HorizontalScrollView tabScroll = new HorizontalScrollView(activity);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabRow);
        bar.addView(tabScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView add = button(GamepadText.t("Add", "添加", "เพิ่ม", "Добавить"), mode == MODE_LIST);
        add.setOnClickListener(v -> openForm(null));
        bar.addView(add, marginLeft(6));
        TextView edit = button(mode == MODE_EDIT ? GamepadText.t("Done", "完成", "เสร็จ", "Готово")
                : GamepadText.t("Edit", "编辑", "แก้ไข", "Редактировать"), mode == MODE_EDIT);
        edit.setOnClickListener(v -> {
            mode = mode == MODE_EDIT ? MODE_LIST : MODE_EDIT;
            picked = null;
            render();
        });
        bar.addView(edit, marginLeft(6));
        TextView close = button(GamepadText.t("Close", "关闭", "ปิด", "Закрыть"), false);
        close.setOnClickListener(v -> close());
        bar.addView(close, marginLeft(6));
        page.addView(bar, fullWidth(8));
    }

    /** Edit mode: what to do with the picked tile, and the tab settings. */
    private void renderEditBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        if (picked != null) {
            TextView change = small(GamepadText.t("Change", "修改", "แก้ไข", "Изменить"), false);
            change.setOnClickListener(v -> openForm(picked));
            bar.addView(change, marginRight(6));
            TextView delete = small(GamepadText.t("Delete", "删除", "ลบ", "Удалить"), false);
            delete.setTextColor(Color.rgb(240, 120, 100));
            delete.setOnClickListener(v -> {
                for (List<Entry> column : tabs.get(tab).columns) column.remove(picked);
                picked = null;
                save();
                render();
            });
            bar.addView(delete, marginRight(10));
            bar.addView(label(GamepadText.t("Tap another tile or a free cell to move it there.", "点击其他方块或空格即可移到该处。",
                    "แตะช่องอื่นหรือช่องว่างเพื่อย้ายไปที่นั่น", "Коснитесь другой плитки или пустой клетки — команда переедет туда."),
                    12, Color.rgb(160, 156, 150)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            bar.addView(label(GamepadText.t("Tap a tile to change, delete or move it.", "点击方块可修改、删除或移动。",
                    "แตะช่องเพื่อแก้ไข ลบ หรือย้าย", "Коснитесь плитки, чтобы изменить, удалить или переставить."),
                    12, Color.rgb(160, 156, 150)), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView rename = small(GamepadText.t("Rename tab", "重命名标签", "เปลี่ยนชื่อแท็บ", "Переименовать вкладку"), false);
            rename.setOnClickListener(v -> {
                renamingTab = true;
                mode = MODE_TAB_NAME;
                render();
            });
            bar.addView(rename, marginLeft(6));
            if (tabs.size() > 1) {
                TextView delete = small(GamepadText.t("Delete tab", "删除标签", "ลบแท็บ", "Удалить вкладку"), false);
                delete.setTextColor(Color.rgb(240, 120, 100));
                delete.setOnClickListener(v -> {
                    tabs.remove(tab);
                    if (startTab == tab) startTab = -1;
                    else if (startTab > tab) startTab--;
                    tab = Math.min(tab, tabs.size() - 1);
                    save();
                    render();
                });
                bar.addView(delete, marginLeft(6));
            }
            bar.addView(label(GamepadText.t("Open first:", "打开时：", "เปิดครั้งแรก:", "При открытии:"), 12,
                    Color.rgb(160, 156, 150)), marginLeft(14));
            TextView last = small(GamepadText.t("Last tab", "上次的标签", "แท็บล่าสุด", "Последняя"), startTab < 0);
            last.setOnClickListener(v -> {
                startTab = -1;
                save();
                render();
            });
            bar.addView(last, marginLeft(6));
            TextView thisTab = small(GamepadText.t("This tab", "此标签", "แท็บนี้", "Эта вкладка"), startTab == tab);
            thisTab.setOnClickListener(v -> {
                startTab = tab;
                save();
                render();
            });
            bar.addView(thisTab, marginLeft(6));
        }
        page.addView(bar, fullWidth(8));
    }

    private void renderGrid() {
        Tab current = tabs.get(tab);
        boolean edit = mode == MODE_EDIT;
        // Edit mode shows every column that fits plus free cells, so a tile can be put anywhere.
        int columnCount = Math.max(current.columns.size() + (edit ? 1 : 0), edit ? columnsOnScreen() : 1);
        int width = gridWidth() / columnsOnScreen();
        int tileH = dp(46);
        int gap = dp(6);

        LinearLayout grid = new LinearLayout(activity);
        int total = 0;
        for (int c = 0; c < columnCount; c++) {
            List<Entry> source = c < current.columns.size() ? current.columns.get(c) : new ArrayList<>();
            List<Entry> shownEntries = new ArrayList<>();
            for (Entry entry : source) if (edit || shownHere(entry)) shownEntries.add(entry);
            if (!edit && shownEntries.isEmpty()) continue;
            visible.add(shownEntries);
            List<TextView> columnTiles = new ArrayList<>();
            tiles.add(columnTiles);
            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setPadding(0, 0, gap, 0);
            final int columnIndex = c;
            for (Entry entry : shownEntries) {
                TextView tile = tile(entry);
                tile.setOnClickListener(v -> onTile(entry, columnIndex));
                columnTiles.add(tile);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tileH);
                params.bottomMargin = gap;
                column.addView(tile, params);
                total++;
            }
            if (edit) {
                TextView free = label(picked != null ? "↓" : "", 16, Color.rgb(160, 156, 150));
                free.setGravity(Gravity.CENTER);
                free.setBackground(box(Color.argb(60, 255, 255, 255), Color.argb(50, 255, 255, 255), 10));
                free.setOnClickListener(v -> moveTo(columnIndex, null));
                column.addView(free, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, tileH));
            }
            grid.addView(column, new LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (total == 0 && !edit) {
            page.addView(label(GamepadText.t("No commands yet. Tap \"Add\".", "还没有命令。点击“添加”。",
                    "ยังไม่มีคำสั่ง แตะ “เพิ่ม”", "Команд пока нет. Нажмите «Добавить»."), 14, Color.rgb(200, 196, 190)));
            return;
        }
        // Scrolling only as the last resort: more columns than the screen holds, or a column taller than it.
        HorizontalScrollView horizontal = new HorizontalScrollView(activity);
        horizontal.addView(grid);
        ScrollView vertical = new ScrollView(activity);
        vertical.addView(horizontal);
        page.addView(vertical, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        highlight();
    }

    private TextView tile(Entry entry) {
        String[] lines = entry.text.split("\n");
        String mark = (hasOpenPlaceholder(entry.text) ? "✎ " : "") + (entry.keepOpen ? "↻ " : "");
        TextView tile = label(mark + lines[0].trim() + (lines.length > 1 ? "  (" + lines.length + ")" : ""), 13, Color.rgb(244, 242, 238));
        tile.setGravity(Gravity.CENTER);
        tile.setMaxLines(2);
        tile.setEllipsize(TextUtils.TruncateAt.END);
        tile.setPadding(dp(6), dp(2), dp(6), dp(2));
        boolean otherServer = !shownHere(entry);
        tile.setBackground(box(Color.argb(otherServer ? 150 : 235, 35, 34, 39), entry == picked ? accent : Color.argb(45, 255, 255, 255), 10));
        if (otherServer) tile.setTextColor(Color.rgb(130, 126, 120));
        return tile;
    }

    private void onTile(Entry entry, int column) {
        if (mode == MODE_LIST) {
            if (host == null) openForm(entry); // launcher: nothing to send to, a tap changes the command
            else send(entry);
            return;
        }
        if (picked == null || picked == entry) {
            picked = picked == entry ? null : entry;
            render();
            return;
        }
        moveTo(column, entry);
    }

    /** Moves the picked tile in front of `before` (or to the end of the column when null). */
    private void moveTo(int column, Entry before) {
        if (picked == null) return;
        List<List<Entry>> columns = tabs.get(tab).columns;
        for (List<Entry> list : columns) list.remove(picked);
        while (columns.size() <= column) columns.add(new ArrayList<>());
        List<Entry> target = columns.get(column);
        int index = before == null ? -1 : target.indexOf(before);
        if (index < 0) target.add(picked);
        else target.add(index, picked);
        while (!columns.isEmpty() && columns.get(columns.size() - 1).isEmpty()) columns.remove(columns.size() - 1);
        picked = null;
        save();
        render();
    }

    // ---- Forms ----

    private void openForm(Entry entry) {
        editing = entry;
        mode = MODE_FORM;
        render();
    }

    private TextView choice(String text, boolean on) {
        return button(text, on);
    }

    private void renderForm() {
        Entry entry = editing;
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(entry != null ? GamepadText.t("Change command", "修改命令", "แก้ไขคำสั่ง", "Изменить команду")
                : GamepadText.t("New command", "新命令", "คำสั่งใหม่", "Новая команда"), 17, accent);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        form.addView(title, fullWidth(8));
        EditText input = textInput(entry != null ? entry.text : "", GamepadText.t("/lock   or   Hello!   or   /arrest {id}",
                "/lock 或 你好！ 或 /arrest {id}", "/lock หรือ สวัสดี! หรือ /arrest {id}", "/lock   или   Привет!   или   /arrest {id}"), true);
        form.addView(input, fullWidth(6));
        form.addView(label(GamepadText.t(
                "One line = one message; several lines are sent one by one with a pause. {myid}, {nick}, {time} are filled in. "
                        + "Any other {...} (e.g. {id}) opens the chat with the text before it, so you type the rest.",
                "一行=一条消息；多行会按间隔依次发送。{myid}、{nick}、{time} 会自动填入。其他 {...}（如 {id}）会打开聊天并填入前面的文字，由你补全。",
                "หนึ่งบรรทัด = หนึ่งข้อความ หลายบรรทัดจะส่งทีละบรรทัดโดยเว้นช่วง {myid}, {nick}, {time} จะถูกเติมให้ "
                        + "ส่วน {...} อื่น (เช่น {id}) จะเปิดแชทพร้อมข้อความก่อนหน้า ให้คุณพิมพ์ต่อ",
                "Одна строка — одно сообщение; несколько строк уходят по очереди с паузой. {myid}, {nick}, {time} подставятся сами. "
                        + "Любое другое {...} (например {id}) откроет чат с текстом до него — допишете сами."),
                12, Color.rgb(160, 156, 150)), fullWidth(8));

        LinearLayout delayRow = new LinearLayout(activity);
        delayRow.setGravity(Gravity.CENTER_VERTICAL);
        delayRow.addView(label(GamepadText.t("Pause between lines, s:  ", "行间隔（秒）：", "เว้นระหว่างบรรทัด (วินาที):  ", "Пауза между строками, с:  "),
                13, Color.rgb(220, 216, 210)));
        float seconds = (entry != null ? entry.delayMs : 1000) / 1000f;
        EditText delay = textInput(seconds == Math.round(seconds) ? String.valueOf(Math.round(seconds)) : String.valueOf(seconds), "1", false);
        delay.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        delayRow.addView(delay, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.WRAP_CONTENT));
        form.addView(delayRow, fullWidth(6));

        CheckBox keepOpen = new CheckBox(activity);
        keepOpen.setText(GamepadText.t("Don't close the window after sending", "发送后不关闭窗口", "ไม่ต้องปิดหน้าต่างหลังส่ง",
                "Не закрывать окно после отправки"));
        keepOpen.setTextColor(Color.rgb(220, 216, 210));
        keepOpen.setButtonTintList(android.content.res.ColorStateList.valueOf(accent));
        keepOpen.setChecked(entry != null && entry.keepOpen);
        form.addView(keepOpen, fullWidth(6));

        final String[] scope = {entry != null ? entry.server : ""};
        LinearLayout scopeRow = new LinearLayout(activity);
        String onlyLabel = GamepadText.t("Only this server", "仅本服务器", "เฉพาะเซิร์ฟเวอร์นี้", "Только этот сервер");
        TextView all = choice(GamepadText.t("All servers", "所有服务器", "ทุกเซิร์ฟเวอร์", "Все серверы"), scope[0].isEmpty());
        TextView only = choice(server.isEmpty() ? onlyLabel : onlyLabel + " (" + server + ")", !scope[0].isEmpty());
        Runnable paint = () -> {
            boolean everywhere = scope[0].isEmpty();
            all.setBackground(box(everywhere ? accent : Color.argb(242, 35, 34, 39), everywhere ? accent : Color.argb(40, 255, 255, 255), 10));
            all.setTextColor(everywhere ? Color.rgb(21, 17, 10) : Color.rgb(244, 242, 238));
            only.setBackground(box(!everywhere ? accent : Color.argb(242, 35, 34, 39), !everywhere ? accent : Color.argb(40, 255, 255, 255), 10));
            only.setTextColor(!everywhere ? Color.rgb(21, 17, 10) : Color.rgb(244, 242, 238));
        };
        all.setOnClickListener(v -> {
            scope[0] = "";
            paint.run();
        });
        only.setOnClickListener(v -> {
            if (server.isEmpty()) return;
            scope[0] = server;
            paint.run();
        });
        scopeRow.addView(all, weighted(6));
        scopeRow.addView(only, weighted(0));
        form.addView(scopeRow, fullWidth(10));

        LinearLayout actions = new LinearLayout(activity);
        TextView save = button(GamepadText.t("Save", "保存", "บันทึก", "Сохранить"), true);
        save.setOnClickListener(v -> {
            String text = input.getText().toString().replace("\r", "").trim();
            if (text.isEmpty()) return;
            Entry target = editing != null ? editing : new Entry(text);
            target.text = text;
            target.keepOpen = keepOpen.isChecked();
            target.server = scope[0];
            try {
                target.delayMs = Math.max(0, Math.round(Float.parseFloat(delay.getText().toString().replace(',', '.')) * 1000));
            } catch (NumberFormatException ignored) {
                target.delayMs = 1000;
            }
            if (editing == null) addToFirstFreeColumn(target);
            save();
            hideKeyboard();
            picked = null;
            mode = editing != null ? MODE_EDIT : MODE_LIST;
            render();
        });
        actions.addView(save, weighted(6));
        TextView cancel = button(GamepadText.t("Cancel", "取消", "ยกเลิก", "Отмена"), false);
        cancel.setOnClickListener(v -> {
            hideKeyboard();
            mode = editing != null ? MODE_EDIT : MODE_LIST;
            render();
        });
        actions.addView(cancel, weighted(0));
        form.addView(actions);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        page.addView(scroll, new LinearLayout.LayoutParams(Math.min(dp(600), gridWidth()), ViewGroup.LayoutParams.MATCH_PARENT));
        showKeyboard(input);
    }

    /** New entries go to the first column that still has room on the screen. */
    private void addToFirstFreeColumn(Entry entry) {
        List<List<Entry>> columns = tabs.get(tab).columns;
        int rows = Math.max(1, (root.getHeight() - dp(80)) / dp(52));
        for (List<Entry> column : columns) {
            if (column.size() < rows) {
                column.add(entry);
                return;
            }
        }
        List<Entry> column = new ArrayList<>();
        column.add(entry);
        columns.add(column);
    }

    private void renderTabName() {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        TextView title = label(renamingTab ? GamepadText.t("Rename tab", "重命名标签", "เปลี่ยนชื่อแท็บ", "Переименовать вкладку")
                : GamepadText.t("New tab", "新标签", "แท็บใหม่", "Новая вкладка"), 17, accent);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        form.addView(title, fullWidth(8));
        EditText input = textInput(renamingTab ? tabs.get(tab).name : "",
                GamepadText.t("For example: Mechanic", "例如：技师", "เช่น ช่าง", "Например: Механик"), false);
        form.addView(input, fullWidth(8));
        LinearLayout actions = new LinearLayout(activity);
        TextView save = button(GamepadText.t("Save", "保存", "บันทึก", "Сохранить"), true);
        save.setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.isEmpty()) return;
            if (renamingTab) {
                tabs.get(tab).name = name;
            } else {
                tabs.add(new Tab(name));
                tab = tabs.size() - 1;
            }
            save();
            hideKeyboard();
            mode = renamingTab ? MODE_EDIT : MODE_LIST;
            render();
        });
        actions.addView(save, weighted(6));
        TextView cancel = button(GamepadText.t("Cancel", "取消", "ยกเลิก", "Отмена"), false);
        cancel.setOnClickListener(v -> {
            hideKeyboard();
            mode = renamingTab ? MODE_EDIT : MODE_LIST;
            render();
        });
        actions.addView(cancel, weighted(0));
        form.addView(actions);
        page.addView(form, new LinearLayout.LayoutParams(Math.min(dp(460), gridWidth()), ViewGroup.LayoutParams.WRAP_CONTENT));
        showKeyboard(input);
    }

    // ---- Sending ----

    private static boolean isVariable(String name) {
        return "myid".equals(name) || "nick".equals(name) || "time".equals(name);
    }

    private static boolean hasOpenPlaceholder(String text) {
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            if (!isVariable(matcher.group(1))) return true;
        }
        return false;
    }

    private String fill(String line) {
        return line.replace("{myid}", playerId >= 0 ? String.valueOf(playerId) : "")
                .replace("{nick}", nick)
                .replace("{time}", new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date()));
    }

    private void send(Entry entry) {
        List<String> lines = new ArrayList<>();
        for (String line : entry.text.split("\n")) {
            if (!line.trim().isEmpty()) lines.add(fill(line.trim()));
        }
        if (!entry.keepOpen || hasOpenPlaceholder(entry.text)) close();
        sendLines(host, lines, 0, entry.delayMs);
    }

    /** Sends lines one by one; a line with an unfilled {placeholder} opens the chat with the text before it and stops. */
    private static void sendLines(Host host, List<String> lines, int index, int delayMs) {
        if (index >= lines.size()) return;
        String line = lines.get(index);
        Matcher matcher = PLACEHOLDER.matcher(line);
        while (matcher.find()) {
            if (!isVariable(matcher.group(1))) {
                host.openChat(line.substring(0, matcher.start()));
                return;
            }
        }
        host.send(line);
        if (index + 1 < lines.size()) HANDLER.postDelayed(() -> sendLines(host, lines, index + 1, delayMs), delayMs);
    }

    // ---- Gamepad: D-pad moves, Cross sends, L1 / R1 switch tabs, Circle goes back or closes ----

    /** Activity key hook while the panel is open; gamepad keys stay in the panel. */
    public static boolean dispatchKey(KeyEvent event) {
        if (shown == null) return false;
        int button = GamepadEditor.buttonFor(event);
        if (button < 0) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) shown.onPad(button);
        return true;
    }

    /** Pad button that reaches the game side (the DualShock D-pad comes as HAT axes, not keys); true if the panel took it. */
    public static boolean padButton(int button, boolean isDown) {
        if (shown == null) return false;
        if (isDown) shown.onPad(button);
        return true;
    }

    private void onPad(int button) {
        if (button == GamepadConfig.CIRCLE || button == GamepadConfig.OPTIONS) {
            if (mode == MODE_LIST) {
                close();
            } else {
                hideKeyboard();
                mode = mode == MODE_FORM && editing != null || mode == MODE_TAB_NAME && renamingTab ? MODE_EDIT : MODE_LIST;
                picked = null;
                render();
            }
            return;
        }
        if (mode != MODE_LIST) return;
        if ((button == GamepadConfig.L1 || button == GamepadConfig.R1) && tabs.size() > 1) {
            tab = (tab + (button == GamepadConfig.R1 ? 1 : tabs.size() - 1)) % tabs.size();
            save();
            render();
            return;
        }
        if (tiles.isEmpty()) return;
        if (button == GamepadConfig.DPAD_UP) selRow--;
        else if (button == GamepadConfig.DPAD_DOWN) selRow++;
        else if (button == GamepadConfig.DPAD_LEFT) selColumn--;
        else if (button == GamepadConfig.DPAD_RIGHT) selColumn++;
        else if (button == GamepadConfig.CROSS) {
            clampSelection();
            Entry entry = visible.get(selColumn).get(selRow);
            if (host == null) openForm(entry);
            else send(entry);
            return;
        } else {
            return;
        }
        highlight();
    }

    private void clampSelection() {
        selColumn = Math.max(0, Math.min(selColumn, tiles.size() - 1));
        selRow = Math.max(0, Math.min(selRow, tiles.get(selColumn).size() - 1));
    }

    private void highlight() {
        if (mode != MODE_LIST || tiles.isEmpty()) return;
        clampSelection();
        for (int c = 0; c < tiles.size(); c++) {
            for (int r = 0; r < tiles.get(c).size(); r++) {
                boolean on = c == selColumn && r == selRow;
                tiles.get(c).get(r).setBackground(box(Color.argb(235, 35, 34, 39), on ? accent : Color.argb(45, 255, 255, 255), 10));
            }
        }
    }

    // ---- Small view helpers (as in the gamepad window) ----

    private int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, activity.getResources().getDisplayMetrics()));
    }

    private GradientDrawable box(int fill, int stroke, float radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(Math.max(1, dp(1.5f)), stroke);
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

    private TextView button(String text, boolean primary) {
        TextView view = label(text, 14, primary ? Color.rgb(21, 17, 10) : Color.rgb(244, 242, 238));
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setPadding(dp(12), dp(8), dp(12), dp(8));
        view.setBackground(box(primary ? accent : Color.argb(242, 35, 34, 39), primary ? accent : Color.argb(40, 255, 255, 255), 10));
        return view;
    }

    private TextView small(String text, boolean primary) {
        TextView view = button(text, primary);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        view.setPadding(dp(10), dp(5), dp(10), dp(5));
        return view;
    }

    private EditText textInput(String text, String hint, boolean multiLine) {
        EditText input = new EditText(activity);
        if (multiLine) {
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setMinLines(3);
            input.setGravity(Gravity.TOP | Gravity.START);
            input.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        } else {
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            input.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
            input.setOnEditorActionListener((v, actionId, event) -> {
                hideKeyboard();
                return true;
            });
        }
        input.setText(text);
        input.setHint(hint);
        input.setTextColor(Color.rgb(244, 242, 238));
        input.setHintTextColor(Color.rgb(110, 106, 100));
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        input.setBackground(box(Color.argb(245, 12, 11, 14), PadView.withAlpha(accent, 180), 10));
        input.setPadding(dp(10), dp(8), dp(10), dp(8));
        return input;
    }

    private void showKeyboard(EditText input) {
        input.requestFocus();
        input.post(() -> {
            InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private LinearLayout.LayoutParams fullWidth(int bottomMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(bottomMarginDp);
        return params;
    }

    private LinearLayout.LayoutParams weighted(int rightMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.rightMargin = dp(rightMarginDp);
        return params;
    }

    private LinearLayout.LayoutParams marginRight(int dpValue) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(dpValue);
        return params;
    }

    private LinearLayout.LayoutParams marginLeft(int dpValue) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(dpValue);
        return params;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
    }
}
