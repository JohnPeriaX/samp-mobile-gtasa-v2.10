package com.sampmobile.game;


import com.sampmobile.launcher.utils.I18n;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.Toast;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import com.joom.paranoid.Obfuscate;
import com.rockstargames.gtasa.GTASA;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import com.sampmobile.game.ui.GameInputArbiter;
import com.sampmobile.game.ui.UI;
import com.sampmobile.game.ui.cef.CefManager;
import com.sampmobile.launcher.utils.ClientSettings;
import com.sampmobile.launcher.utils.LocaleManager;
import com.sampmobile.launcher.utils.ModManager;

@Obfuscate
public class SAMP extends GTASA {
    private static final String TAG = "SAMP";
    private static boolean sAmlLoaded = false;
    private static boolean sMonetLoaded = false;
    private static boolean sJavaCrashHandlerInstalled = false;
    private int refreshFpsLimit;
    private float surfaceTargetHz;
    private SurfaceHolder refreshRateHolder;
    private Surface lastVotedSurface;
    private float lastVotedHz;

    private void installJavaCrashHandler() {
        if (sJavaCrashHandlerInstalled) return;
        sJavaCrashHandlerInstalled = true;
        final File extDir = getExternalFilesDir(null);
        if (extDir == null) return;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                File logcatDir = new File(extDir, "logcat");
                if (!logcatDir.exists()) logcatDir.mkdirs();
                long epoch = System.currentTimeMillis() / 1000L;
                int pid = android.os.Process.myPid();
                File out = new File(logcatDir, "crash_java_" + epoch + "_" + pid + ".log");
                StringWriter sw = new StringWriter();
                sw.append("========== SA-MP Mobile Java crash report ==========\n");
                sw.append("epoch: ").append(String.valueOf(epoch)).append("\n");
                sw.append("pid: ").append(String.valueOf(pid))
                        .append(" thread: ").append(thread != null ? thread.getName() : "unknown").append("\n\n");
                throwable.printStackTrace(new PrintWriter(sw));
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(sw.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Throwable ignored) {
            }
            if (prev != null) {
                prev.uncaughtException(thread, throwable);
            }
        });
    }

    public UI ui;

    private native void initializeSAMP(UI ui, String gameDir, boolean isOffline);

    private native boolean multiTouchEvent4Ex(int action, int count, int x0, int y0, int x1, int y1, int x2, int y2, int x3, int y3);

    private native void onHardwareKeyEvent(int keyCode, boolean isDown);

    private native void onGamepadButton(int button, boolean isDown);

    private native void onGamepadAxes(float leftX, float leftY, float rightX, float rightY, float l2, float r2);

    private native void onGamepadConfigChanged();

    private native void onBatteryLevels(int tablet, int gamepad);

    private native void sendQuickCommand(String text);

    private final android.os.Handler batteryHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Tablet and gamepad charge for the HUD above the radar, every 30 s; -1 = unknown. */
    private final Runnable batteryTicker = new Runnable() {
        @Override
        public void run() {
            int tablet = -1;
            android.os.BatteryManager manager = (android.os.BatteryManager) getSystemService(BATTERY_SERVICE);
            if (manager != null) tablet = manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
            int pad = -1;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                for (int id : android.view.InputDevice.getDeviceIds()) {
                    android.view.InputDevice device = android.view.InputDevice.getDevice(id);
                    if (device == null || (device.getSources() & android.view.InputDevice.SOURCE_GAMEPAD) != android.view.InputDevice.SOURCE_GAMEPAD) continue;
                    android.hardware.BatteryState state = device.getBatteryState();
                    if (state.isPresent() && !Float.isNaN(state.getCapacity())) {
                        pad = Math.round(state.getCapacity() * 100f);
                        break;
                    }
                }
            }
            try {
                onBatteryLevels(tablet <= 0 ? -1 : tablet, pad);
            } catch (UnsatisfiedLinkError ignored) {
            }
            batteryHandler.postDelayed(this, 30_000);
        }
    };

    /** Gamepad window over the game (hold Options / PS alone); the game reloads gamepad.json when it closes. */
    public void openGamepadEditor(int tab, String server) {
        runOnUiThread(() -> {
            if (com.sampmobile.game.ui.gamepad.GamepadEditor.isShown()) {
                com.sampmobile.game.ui.gamepad.GamepadEditor.closeShown();
                return;
            }
            gamepad.releaseAll();
            java.io.File file = new java.io.File(com.sampmobile.launcher.utils.ModManager.getGameFilesDir(this), "SAMP/gamepad.json");
            com.sampmobile.game.ui.gamepad.GamepadEditor.show(this, file, tab, server, () -> {
                gamepad.mappingChanged();
                try {
                    onGamepadConfigChanged();
                } catch (UnsatisfiedLinkError ignored) {
                }
            });
        });
    }

    private String serverAddress = ""; // "host:port", for quick commands limited to one server

    public void openQuickCommands(int playerId, String nick) {
        runOnUiThread(() -> {
            gamepad.releaseAll();
            cancelAllNativeTouches();
            java.io.File file = new java.io.File(ModManager.getGameFilesDir(this), "SAMP/quick_commands.json");
            com.sampmobile.game.ui.gamepad.QuickCommands.toggle(this, file, serverAddress, playerId, nick,
                    new com.sampmobile.game.ui.gamepad.QuickCommands.Host() {
                        @Override
                        public void send(String text) {
                            try {
                                sendQuickCommand(text);
                            } catch (UnsatisfiedLinkError ignored) {
                            }
                        }

                        @Override
                        public void openChat(String text) {
                            if (ui != null) ui.openChatWithText(text);
                        }
                    });
        });
    }

    private final GamepadBridge gamepad = new GamepadBridge(new GamepadBridge.Sink() {
        @Override
        public void button(int button, boolean isDown) {
            if (isDown && com.sampmobile.game.ui.gamepad.QuickCommands.padButton(button, true)) return;
            if (com.sampmobile.game.ui.gamepad.GamepadGuide.isShown()) return;
            if (isDown && !com.sampmobile.game.ui.gamepad.GamepadEditor.isShown()) {
                // First gamepad press in game: explain where the layout, binds and quick commands are (once).
                runOnUiThread(() -> com.sampmobile.game.ui.gamepad.GamepadGuide.showOnce(SAMP.this,
                        () -> openGamepadEditor(0, serverAddress)));
            }
            try {
                onGamepadButton(button, isDown);
            } catch (UnsatisfiedLinkError ignored) {
            }
        }

        @Override
        public void axes(float leftX, float leftY, float rightX, float rightY, float l2, float r2) {
            try {
                onGamepadAxes(leftX, leftY, rightX, rightY, l2, r2);
            } catch (UnsatisfiedLinkError ignored) {
            }
        }

        @Override
        public void unknownGamepad() {
            if (!com.sampmobile.game.ui.gamepad.GamepadEditor.isShown()) {
                openGamepadEditor(com.sampmobile.game.ui.gamepad.GamepadEditor.TAB_WIZARD, null);
            }
        }
    });

    private boolean isUiInputFocused() {
        return ui != null && ui.isInputFocused();
    }

    @Override
    public boolean dispatchGenericMotionEvent(android.view.MotionEvent event) {
        if (com.sampmobile.game.ui.gamepad.GamepadEditor.isShown()) {
            return com.sampmobile.game.ui.gamepad.GamepadEditor.dispatchMotion(event) || super.dispatchGenericMotionEvent(event);
        }
        if (gamepad.onMotion(event, isUiInputFocused())) {
            return true;
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (gamepad.onTouch(event)) {
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private void loadLibraries() {
        Log.i(TAG, "**** Loading libraries");

        // check if arch is arm32 and load ImmEmulatorJ
        // Process bitness is the right signal: on translated/emulated devices the
        // SUPPORTED_ABIS list reflects the host (e.g. x86_64), not the loaded ABI.
        boolean is_64 = android.os.Process.is64Bit();
        Log.i(TAG, "is64BitProcess: " + is_64);

        if (!is_64) {
            System.loadLibrary("ImmEmulatorJ");
        }

        System.loadLibrary("GTASA");
        System.loadLibrary("SAMPMOBILE");
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    private void loadModLibraries(ClientSettings settings) {
        boolean amlEnabled = settings.isAmlEnabled();
        boolean jpatchEnabled = settings.isJPatchEnabled();
        boolean monetEnabled = settings.isMonetEnabled();

        ModManager.ensureDirectories(this);

        if (amlEnabled || jpatchEnabled) {
            // Sync JPatch .so enabled/disabled filename before AML scans mods/
            ModManager.syncJPatchBinaryState(this, jpatchEnabled);
            if (jpatchEnabled) {
                ModManager.enforceJPatchTouchSafety(this);
            }
            ModManager.prepareAmlConfig(this);

            if (!sAmlLoaded) {
                try {
                    // Preload libc++_shared so third-party AML plugins linked dynamically against it can dlopen cleanly
                    try {
                        System.loadLibrary("c++_shared");
                    } catch (Throwable ignored) {
                    }
                    Log.i(TAG, "Loading AndroidModLoader (AML)...");
                    //System.loadLibrary("AML");
                    sAmlLoaded = true;
                    Log.i(TAG, "AndroidModLoader (AML) loaded");
                } catch (Throwable t) {
                    Log.e(TAG, "Failed to load AML: " + t.getMessage(), t);
                }
            }
        }

        if (monetEnabled && !sMonetLoaded) {
            try {
                ModManager.ensureMonetLibsInstalled(this, false);
                Log.i(TAG, "Loading MonetLoader (LuaJIT 5.1 + libmonetloader)...");
                //System.loadLibrary("luajit-5.1");
                //System.loadLibrary("monetloader");
                sMonetLoaded = true;
                Log.i(TAG, "MonetLoader loaded");
            } catch (Throwable t) {
                Log.e(TAG, "Failed to load MonetLoader: " + t.getMessage(), t);
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        Log.i(TAG, "**** onCreate");
        installJavaCrashHandler();
        batteryHandler.postDelayed(batteryTicker, 10_000);
        com.sampmobile.game.ui.gamepad.GamepadMapping.init(this);

        android.content.Intent launchIntent = getIntent();
        if (launchIntent == null || !Objects.equals(launchIntent.getStringExtra("extra_check"), "sampmobile1337")) {
            Log.e(TAG, "Not joined from launcher!");
            supportPauseResume = false;
            super.onCreate(savedInstanceState);
            finish();
            return;
        }

        loadLibraries();

        super.onCreate(savedInstanceState);
        Toast.makeText(this, I18n.tr("SAMP 已启动"), Toast.LENGTH_LONG).show();
        com.sampmobile.launcher.utils.GamepadLight.start(this);

        File extDir = getExternalFilesDir(null);
        if (extDir == null) {
            Log.e(TAG, "External files directory is unavailable!");
            Toast.makeText(this, I18n.tr("游戏数据存储目录不可用"), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        // delete MINFO.BIN (both root and models/MINFO.BIN) and CINFO.BIN if they exist
        File minfo = new File(extDir, "MINFO.BIN");
        File minfoModels = new File(extDir, "models/MINFO.BIN");
        File cinfo = new File(extDir, "CINFO.BIN");

        if (minfo.exists()) {
            Log.i(TAG, "Deleting MINFO.BIN");
            minfo.delete();
        }
        if (minfoModels.exists()) {
            Log.i(TAG, "Deleting models/MINFO.BIN");
            minfoModels.delete();
        }

        if (cinfo.exists()) {
            Log.i(TAG, "Deleting CINFO.BIN");
            cinfo.delete();
        }

        // Single cross-process source of truth: read SAMP/settings.json only (zero SharedPreferences in :game).
        ClientSettings settings = ClientSettings.readGameSnapshot(this);
        String host = settings.getServerHost();
        serverAddress = host == null || host.isEmpty() ? "" : host + ":" + settings.getServerPort();

        ui = new UI(this, settings);
        ui.initializeUI();

        // omp-cef 浏览器层：装上 DecorView，服务端 CreateBrowser 事件到达时可立即建窗
        CefManager.install(this);

        String gameDir = extDir.toString().concat("/");
        Log.i(TAG, "Game directory: " + gameDir);

        try {
            initializeSAMP(ui, gameDir, settings.isOfflineMode());
        } catch (UnsatisfiedLinkError e) {
            Log.e(TAG, e.getMessage() != null ? e.getMessage() : "UnsatisfiedLinkError in initializeSAMP");
        }

        // Consume one-shot HUD editor flag only after native Settings::initialize() has captured it.
        if (settings.isOpenHudEditOnStart()) {
            ClientSettings.consumeOpenHudEditOnStart(this);
        }

        // Load optional mod frameworks AFTER initializeSAMP (so our crash handler,
        // logger, hooks, and ModLoader are ready) and BEFORE onCreate returns
        // (so surfaceCreated / NVEventAppMain has not started yet).
        loadModLibraries(settings);

        // fullscreen
        if (settings.isFullscreen()) {
            if (Build.VERSION.SDK_INT >= 30) {
                getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            } else if (Build.VERSION.SDK_INT >= 28) {
                getWindow().getAttributes().layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
        }

        applyPreferredRefreshRate(settings);
        installBackInvokedCallback();
    }

    /** Back / ESC: closes the top client or server window (dialog = Cancel), else the game's pause menu. */
    public void performBack() {
        runOnUiThread(() -> {
            if (inputArbiter.onBackPressed()) {
                return;
            }
            KeyEvent down = new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK);
            KeyEvent up = new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK);
            super.onKeyDown(KeyEvent.KEYCODE_BACK, down);
            super.onKeyUp(KeyEvent.KEYCODE_BACK, up);
        });
    }

    private void installBackInvokedCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return;
        try {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    this::performBack);
        } catch (Throwable ignored) {
        }
    }

    // Opt out of Android 15/16 default 60Hz game frame-rate intervention by selecting
    // the matching high-refresh Display.Mode and voting frame rate on the game Surface.
    private void applyPreferredRefreshRate(ClientSettings settings) {
        try {
            if (settings != null) refreshFpsLimit = settings.getInt("fps_limit");
            int fpsLimit = refreshFpsLimit;
            Display curDisplay = Build.VERSION.SDK_INT >= 30
                    ? getDisplay()
                    : getWindowManager().getDefaultDisplay();
            if (curDisplay == null) return;

            Display.Mode currentMode = curDisplay.getMode();
            Display.Mode[] modes = curDisplay.getSupportedModes();
            Display.Mode best = currentMode;
            if (currentMode != null && modes != null) {
                for (Display.Mode m : modes) {
                    if (m.getPhysicalWidth() == currentMode.getPhysicalWidth()
                            && m.getPhysicalHeight() == currentMode.getPhysicalHeight()
                            && RefreshRatePolicy.prefer(m.getRefreshRate(), best.getRefreshRate(), fpsLimit)) {
                        best = m;
                    }
                }
                // Restore the requested window mode even if the compositor is
                // already using that mode. Never change resolution.
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                if (lp.preferredDisplayModeId != best.getModeId()) {
                    lp.preferredDisplayModeId = best.getModeId();
                    getWindow().setAttributes(lp);
                }
            }

            float selectedHz = best != null ? best.getRefreshRate() : 60.0f;
            surfaceTargetHz = RefreshRatePolicy.surfaceTarget(selectedHz, fpsLimit);
            if (Build.VERSION.SDK_INT >= 30) {
                View mainView = GetMainView();
                if (mainView instanceof SurfaceView) {
                    SurfaceHolder holder = ((SurfaceView) mainView).getHolder();
                    if (refreshRateHolder != holder) {
                        if (refreshRateHolder != null) refreshRateHolder.removeCallback(refreshRateCallback);
                        refreshRateHolder = holder;
                        holder.addCallback(refreshRateCallback);
                    }
                    applySurfaceFrameRate(holder.getSurface(), surfaceTargetHz);
                }
            }
            Log.i(TAG, "Refresh restore: cap=" + fpsLimit + " mode=" + selectedHz
                    + "Hz vote=" + surfaceTargetHz + "Hz");
        } catch (Throwable e) {
            Log.w(TAG, "Refresh restore failed", e);
        }
    }

    // One callback per holder; use the latest vote, not a captured boot-time value.
    private final SurfaceHolder.Callback refreshRateCallback = new SurfaceHolder.Callback() {
        @Override public void surfaceCreated(SurfaceHolder h) {
            applySurfaceFrameRate(h.getSurface(), surfaceTargetHz);
        }
        @Override public void surfaceChanged(SurfaceHolder h, int fmt, int w, int ht) {
            applySurfaceFrameRate(h.getSurface(), surfaceTargetHz);
        }
        @Override public void surfaceDestroyed(SurfaceHolder h) {
            lastVotedSurface = null;
            lastVotedHz = 0.0f;
        }
    };

    private void applySurfaceFrameRate(Surface surface, float fps) {
        if (surface == null || !surface.isValid() || fps <= 0.0f) return;
        // onResume, focus and Surface callbacks may arrive in the same frame.
        // Avoid re-voting an unchanged surface to SurfaceFlinger.
        if (surface == lastVotedSurface && Math.abs(fps - lastVotedHz) < 0.01f) return;
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT,
                        Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS);
            } else if (Build.VERSION.SDK_INT >= 30) {
                surface.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_DEFAULT);
            }
            lastVotedSurface = surface;
            lastVotedHz = fps;
            Log.i(TAG, "Refresh vote applied: " + fps + "Hz");
        } catch (Throwable ignored) {
        }
    }

    private final com.sampmobile.launcher.utils.GamepadDisconnectShortcut disconnectShortcut =
            new com.sampmobile.launcher.utils.GamepadDisconnectShortcut(this);

    private final GameInputArbiter inputArbiter = new GameInputArbiter(new GameInputArbiter.Host() {
        @Override
        public UI getUi() {
            return ui;
        }

        @Override
        public void cancelAllNativeTouches() {
            SAMP.this.cancelAllNativeTouches();
        }

        @Override
        public void dispatchHardwareKeyToNative(int keyCode, boolean isDown) {
            try {
                onHardwareKeyEvent(keyCode, isDown);
            } catch (UnsatisfiedLinkError ignored) {
            }
        }
    });

    @Override
    public void onBackPressed() {
        if (inputArbiter.onBackPressed()) {
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        disconnectShortcut.onUserLeaveHint();
    }

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent event) {
        disconnectShortcut.onKeyEvent(event);
        if (com.sampmobile.game.ui.gamepad.GamepadEditor.dispatchKey(event)
                || com.sampmobile.game.ui.gamepad.QuickCommands.dispatchKey(event)
                || com.sampmobile.game.ui.gamepad.GamepadGuide.dispatchKey(event)) {
            return true;
        }
        // Releases always reach the game: a button pressed before the dialog opened (PS of a PS+button bind) must not stay held.
        if (ui != null && ui.isDialogVisible() && GamepadBridge.isPadKey(event) && event.getAction() == KeyEvent.ACTION_DOWN) {
            int button = com.sampmobile.game.ui.gamepad.GamepadEditor.buttonFor(event);
            if (button >= 0) {
                if (event.getRepeatCount() == 0) ui.onDialogPadButton(button);
                return true;
            }
        }
        if (gamepad.onKey(event, isUiInputFocused())) {
            return true;
        }
        if (inputArbiter.onDispatchKeyEvent(event)) {
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (inputArbiter.onKeyDown(keyCode, event)) {
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, android.view.KeyEvent event) {
        if (inputArbiter.onKeyUp(keyCode, event)) {
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (inputArbiter.onActivityTouchEvent(event)) {
            return true;
        }

        final int action = event.getActionMasked();
        final int numEvents = event.getPointerCount();
        final int actionIdx = event.getActionIndex();
        final int pointerId = (actionIdx >= 0 && actionIdx < numEvents) ? event.getPointerId(actionIdx) : -1;

        int x1 = 0, y1 = 0, x2 = 0, y2 = 0, x3 = 0, y3 = 0, x4 = 0, y4 = 0;
        int presentMask = 0;

        for (int i = 0; i < numEvents; i++) {
            int pid = event.getPointerId(i);

            if (pid == 0) {
                x1 = (int) event.getX(i);
                y1 = (int) event.getY(i);
                presentMask |= (1 << 0);
            } else if (pid == 1) {
                x2 = (int) event.getX(i);
                y2 = (int) event.getY(i);
                presentMask |= (1 << 1);
            } else if (pid == 2) {
                x3 = (int) event.getX(i);
                y3 = (int) event.getY(i);
                presentMask |= (1 << 2);
            } else if (pid == 3) {
                x4 = (int) event.getX(i);
                y4 = (int) event.getY(i);
                presentMask |= (1 << 3);
            }
        }

        int packedPointer = (pointerId & 0xFF) | (presentMask << 8);

        try {
            multiTouchEvent4Ex(action, packedPointer, x1, y1, x2, y2, x3, y3, x4, y4);
        } catch (UnsatisfiedLinkError e) {
            e.printStackTrace();
        }
        // Do NOT chain to super.onTouchEvent(event): NvEventQueueActivity.onTouchEvent
        // pushes a duplicate legacy 2-finger multiTouchEvent() into libGTASA.so's native
        // NVEvent queue, which conflicts with our 4-finger pipeline and third-party AML
        // touch plugins (e.g. JPatch MultiTouch4).
        return true;
    }

    public void cancelAllNativeTouches() {
        try {
            multiTouchEvent4Ex(MotionEvent.ACTION_CANCEL, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override
    public void onStart() {
        Log.i(TAG, "**** onStart");
        super.onStart();
    }

    @Override
    public void onRestart() {
        Log.i(TAG, "**** onRestart");
        super.onRestart();
    }

    @Override
    public void onResume() {
        Log.i(TAG, "**** onResume");
        super.onResume();

        if (ui != null) {
            applyPreferredRefreshRate(null);
            ui.onResumeEvent();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) {
            inputArbiter.onWindowFocusLost();
        } else if (ui != null) {
            applyPreferredRefreshRate(null);
        }
    }

    @Override
    public void onPause() {
        Log.i(TAG, "**** onPause");
        lastVotedSurface = null;
        lastVotedHz = 0.0f;
        inputArbiter.onActivityPause();
        super.onPause();
    }

    @Override
    public void onStop() {
        Log.i(TAG, "**** onStop");
        super.onStop();
    }

    @Override
    public void onDestroy() {
        Log.i(TAG, "**** onDestroy");
        if (refreshRateHolder != null) {
            refreshRateHolder.removeCallback(refreshRateCallback);
            refreshRateHolder = null;
        }
        batteryHandler.removeCallbacks(batteryTicker);
        if (ui != null) {
            ui.destroy();
        }
        // 拆除全部 omp-cef WebView，避免跨 Activity 生命周期泄漏
        CefManager.shutdown();
        // Reaching onDestroy means an orderly teardown (intentional exit or
        // user swipe-away), so clear the session-alive marker before dying;
        // crash / LMK / vendor kill never get here and leave the marker behind.
        try {
            File extDir = getExternalFilesDir(null);
            if (extDir != null) {
                new File(extDir, "logcat/session_alive").delete();
            }
        } catch (Throwable ignored) {
        }
        // Kill the isolated :game process BEFORE NvEventQueueActivity.onDestroy() invokes
        // quitAndWait() (10s Main-Looper wait + OS_ApplicationEvent UAF) & systemCleanup().
        android.os.Process.killProcess(android.os.Process.myPid());
        super.onDestroy();
    }
}
