package com.sampmobile.launcher.utils;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.InputDevice;
import android.view.KeyEvent;

/**
 * PS + Options posts a notification that opens Android Bluetooth settings, where one tap disconnects the gamepad.
 * Apps cannot disconnect a Bluetooth device themselves (system-only API). Samsung maps PS to the system Home key,
 * which apps never receive, so the combo is "Home pressed (onUserLeaveHint) while Options is held or just pressed".
 * Opening settings directly is blocked right after Home (background activity launch), a notification tap is not.
 */
public final class GamepadDisconnectShortcut {
    private static final long OPTIONS_WINDOW_MS = 1500;
    private static final String CHANNEL_ID = "gamepad_disconnect";
    private static final int NOTIFICATION_ID = 4242;
    private static final int PERMISSION_REQUEST_CODE = 1339;

    private final Activity activity;
    private boolean optionsPressed;
    private long optionsLastDownAt;

    public GamepadDisconnectShortcut(Activity activity) {
        this.activity = activity;
    }

    public void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        if (activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return;
        activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST_CODE);
    }

    public void onKeyEvent(KeyEvent event) {
        if ((event.getSource() & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD) return;
        if (event.getKeyCode() == KeyEvent.KEYCODE_BUTTON_MODE) {
            // In the game PS reaches the app (no Home), so PS + Options is caught here.
            boolean optionsRecent = SystemClock.uptimeMillis() - optionsLastDownAt < OPTIONS_WINDOW_MS;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0 && (optionsPressed || optionsRecent)) {
                optionsLastDownAt = 0;
                showNotification();
            }
            return;
        }
        if (event.getKeyCode() != KeyEvent.KEYCODE_BUTTON_START) return;
        optionsPressed = event.getAction() == KeyEvent.ACTION_DOWN;
        if (optionsPressed) optionsLastDownAt = SystemClock.uptimeMillis();
    }

    /** Call from Activity.onUserLeaveHint(): it fires when Home (PS on the gamepad) sends the app away. */
    public void onUserLeaveHint() {
        boolean optionsRecent = SystemClock.uptimeMillis() - optionsLastDownAt < OPTIONS_WINDOW_MS;
        if (!optionsPressed && !optionsRecent) return;
        optionsPressed = false;
        optionsLastDownAt = 0;
        showNotification();
    }

    private static String text(String language, String en, String zh, String th, String ru) {
        if (LocaleManager.LANG_RU.equals(language)) return ru;
        if (LocaleManager.LANG_ZH.equals(language)) return zh;
        if (LocaleManager.LANG_TH.equals(language)) return th;
        return en;
    }

    private void showNotification() {
        String language = LocaleManager.currentLanguage(activity);
        NotificationManager manager = activity.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                text(language, "Gamepad disconnect", "断开手柄", "ตัดการเชื่อมต่อจอย", "Отключение геймпада"), NotificationManager.IMPORTANCE_HIGH));
        Intent settings = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent open = PendingIntent.getActivity(activity, 0, settings,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(activity, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(text(language, "Disconnect gamepad", "断开手柄", "ตัดการเชื่อมต่อจอย", "Отключить геймпад"))
                .setContentText(text(language, "Tap, then tap the gamepad in the Bluetooth list", "点击后在蓝牙列表中选择手柄",
                        "แตะ แล้วเลือกจอยในรายการบลูทูธ", "Коснитесь, затем выберите геймпад в списке Bluetooth"))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(60_000)
                .build();
        manager.notify(NOTIFICATION_ID, notification);
    }
}
