package com.metroboophone.admin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.Calendar;

/** Watches the timetable and locks the device at session start. */
public class LockService extends Service {

    private static final String CHANNEL = "mb_sessions";
    private static final String CHANNEL_LOCK = "mb_lock";
    private static final int NOTIF_ID = 41;
    private static final int LOCK_NOTIF_ID = 42;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Calendar now = Calendar.getInstance();
    private long lastLockAt = 0;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            handler.postDelayed(this, 10000);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        startForegroundCompat(buildNotification("Сеансов нет", "Экран разблокирован", false));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(ticker);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private void tick() {
        now.setTimeInMillis(System.currentTimeMillis());
        int idx = Schedule.currentIndex(now);
        if (idx < 0) {
            notify("Сеансов нет", "Следующая блокировка — по расписанию", false);
            return;
        }
        String date = Schedule.dateKey(now);
        String key = Schedule.timeKey(Schedule.TIMES[idx]);
        SharedPreferences p = getSharedPreferences("mb_admin", MODE_PRIVATE);
        boolean unlocked = p.getString("unlocked", "").equals(date + "|" + key);

        notify("Сеанс " + Schedule.TIMES[idx] + "–" + Schedule.ENDS[idx],
                unlocked ? "Устройство открыто по коду" : "Введите код оплатчика", !unlocked);

        if (unlocked) return;

        if (!LockActivity.visible) {
            Intent i = new Intent(this, LockActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            try {
                startActivity(i);
            } catch (Exception ignored) {
            }
        }

        long t = System.currentTimeMillis();
        if (t - lastLockAt > 30000) {
            DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
            ComponentName admin = new ComponentName(this, AdminReceiver.class);
            if (dpm != null && dpm.isAdminActive(admin)) {
                try {
                    dpm.lockNow();
                    lastLockAt = t;
                } catch (SecurityException ignored) {
                }
            }
        }
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm == null) return;
            NotificationChannel low = new NotificationChannel(CHANNEL, "Сеансы", NotificationManager.IMPORTANCE_LOW);
            low.setDescription("Блокировка устройства по расписанию сеансов");
            low.setShowBadge(false);
            nm.createNotificationChannel(low);

            NotificationChannel high = new NotificationChannel(CHANNEL_LOCK, "Сеанс начался", NotificationManager.IMPORTANCE_HIGH);
            high.setDescription("Экран блокировки в начале сеанса");
            high.setShowBadge(false);
            high.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(high);
        }
    }

    private Notification buildNotification(String title, String text, boolean urgent) {
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, pendingFlags());
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, urgent ? CHANNEL_LOCK : CHANNEL)
                : new Notification.Builder(this);
        b.setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(pi)
                .setOngoing(true);
        if (urgent) {
            Intent lock = new Intent(this, LockActivity.class);
            lock.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent lockPi = PendingIntent.getActivity(this, 1, lock, pendingFlags());
            b.setFullScreenIntent(lockPi, true);
            b.setCategory(Notification.CATEGORY_ALARM);
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) b.setPriority(Notification.PRIORITY_HIGH);
        }
        if (Build.VERSION.SDK_INT >= 21) b.setColor(0xFFFF3B4E);
        return b.build();
    }

    private int pendingFlags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    private void notify(String title, String text, boolean urgent) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.notify(NOTIF_ID, buildNotification(title, text, false));
        if (urgent) nm.notify(LOCK_NOTIF_ID, buildNotification(title, text, true));
        else nm.cancel(LOCK_NOTIF_ID);
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }
}
