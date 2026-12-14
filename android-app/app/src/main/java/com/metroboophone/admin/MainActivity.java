package com.metroboophone.admin;

import android.app.Activity;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Calendar now = Calendar.getInstance();

    private TextView statusTitle, statusSub, countdown, sessionWindow, adminState, refreshLabel;
    private LinearLayout sessionsBox;

    private String today = "";
    private JSONObject codes;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            renderStatus();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        setContentView(build());
        askNotificationPermission();
        ensureService();
        loadCodes(false);
    }

    @Override protected void onResume() {
        super.onResume();
        renderStatus();
        renderCodes();
        renderAdmin();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
        ensureService();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(ticker);
        io.shutdownNow();
        super.onDestroy();
    }

    /* ------------------------------------------------------------- screen */

    private View build() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        scroll.setFillViewport(true);

        LinearLayout root = Ui.column(this);
        Ui.pad(root, this, 20, 22, 20, 30);
        scroll.addView(root, new ScrollView.LayoutParams(-1, -2));

        /* brand */
        LinearLayout brand = Ui.row(this);
        TextView mark = Ui.text(this, "MB", 18, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(Ui.gradient(Ui.RED, Ui.GOLD, 14, this));
        brand.addView(mark, Ui.lp(Ui.dp(this, 52), Ui.dp(this, 52)));

        LinearLayout titles = Ui.column(this);
        titles.setPadding(Ui.dp(this, 14), 0, 0, 0);
        TextView name = Ui.text(this, "METROBOOPHONE", 15, Ui.TXT, true);
        name.setLetterSpacing(0.12f);
        titles.addView(name);
        TextView role = Ui.mono(this, "ADMIN CONSOLE · СЕАНСЫ", 9.5f, Ui.GOLD);
        role.setPadding(0, Ui.dp(this, 3), 0, 0);
        titles.addView(role);
        brand.addView(titles, Ui.lp(0, -2, 1));
        root.addView(brand, Ui.lp(-1, -2));

        /* status */
        LinearLayout status = Ui.column(this);
        status.setBackground(Ui.gradient(0xFF221336, 0xFF120E1D, 22, this));
        Ui.pad(status, this, 18, 18, 18, 18);
        LinearLayout.LayoutParams sp = Ui.lp(-1, -2);
        sp.topMargin = Ui.dp(this, 22);
        root.addView(status, sp);

        LinearLayout dots = Ui.row(this);
        TextView dot = Ui.text(this, "●", 11, Ui.MINT, true);
        dots.addView(dot);
        TextView live = Ui.mono(this, "СОСТОЯНИЕ", 9.5f, Ui.MUTED);
        live.setPadding(Ui.dp(this, 7), 0, 0, 0);
        dots.addView(live);
        status.addView(dots);

        statusTitle = Ui.text(this, "СЕАНСОВ НЕТ", 27, Ui.TXT, true);
        statusTitle.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        statusTitle.setPadding(0, Ui.dp(this, 8), 0, 0);
        status.addView(statusTitle);

        statusSub = Ui.text(this, "", 12, Ui.MUTED, false);
        statusSub.setPadding(0, Ui.dp(this, 2), 0, 0);
        status.addView(statusSub);

        countdown = Ui.mono(this, "—", 34, Ui.GOLD);
        countdown.setPadding(0, Ui.dp(this, 14), 0, 0);
        status.addView(countdown);

        sessionWindow = Ui.mono(this, "", 11, Ui.MUTED);
        sessionWindow.setPadding(0, Ui.dp(this, 2), 0, 0);
        status.addView(sessionWindow);

        LinearLayout actions = Ui.row(this);
        actions.setPadding(0, Ui.dp(this, 18), 0, 0);
        status.addView(actions);

        TextView lock = button("ЗАБЛОКИРОВАТЬ", true);
        lock.setOnClickListener(v -> lockNow());
        actions.addView(lock, Ui.lp(0, Ui.dp(this, 48), 1));

        TextView test = button("ЭКРАН", false);
        test.setOnClickListener(v -> {
            if (!isAdmin()) { askAdmin(); return; }
            Intent i = new Intent(this, LockActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        });
        LinearLayout.LayoutParams tp = Ui.lp(0, Ui.dp(this, 48), 1);
        tp.leftMargin = Ui.dp(this, 10);
        actions.addView(test, tp);

        /* sessions */
        root.addView(sectionTitle("СЕАНСЫ СЕГОДНЯ", "КОДЫ ИЗ FIREBASE"), top(26));
        sessionsBox = Ui.column(this);
        sessionsBox.setBackground(Ui.stroke(Ui.CARD, 20, 0xFF2A2140, this, 1));
        Ui.pad(sessionsBox, this, 14, 6, 14, 8);
        root.addView(sessionsBox, Ui.lp(-1, -2));

        refreshLabel = button("ОБНОВИТЬ КОДЫ", false);
        refreshLabel.setOnClickListener(v -> loadCodes(true));
        LinearLayout.LayoutParams rp = Ui.lp(-1, Ui.dp(this, 46));
        rp.topMargin = Ui.dp(this, 10);
        root.addView(refreshLabel, rp);

        /* admin access */
        root.addView(sectionTitle("ДОСТУП УСТРОЙСТВА", "БЛОКИРОВКА ЭКРАНА"), top(26));
        LinearLayout admin = Ui.column(this);
        admin.setBackground(Ui.stroke(Ui.CARD, 20, 0xFF2A2140, this, 1));
        Ui.pad(admin, this, 16, 16, 16, 16);
        root.addView(admin, Ui.lp(-1, -2));

        adminState = Ui.text(this, "", 13, Ui.TXT, true);
        admin.addView(adminState);
        TextView adminHint = Ui.text(this, "Без доступа администратора Android не разрешит блокировать экран по расписанию.", 11.5f, Ui.MUTED, false);
        adminHint.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 12));
        admin.addView(adminHint);
        TextView adminBtn = button("ВКЛЮЧИТЬ ДОСТУП", true);
        adminBtn.setOnClickListener(v -> askAdmin());
        admin.addView(adminBtn, Ui.lp(-1, Ui.dp(this, 46)));

        TextView overlay = button("РАЗРЕШИТЬ ПОВЕРХ ОКОН", false);
        overlay.setOnClickListener(v -> askOverlay());
        LinearLayout.LayoutParams op = Ui.lp(-1, Ui.dp(this, 46));
        op.topMargin = Ui.dp(this, 10);
        admin.addView(overlay, op);
        TextView overlayHint = Ui.text(this, "Разрешение помогает экрану блокировки открываться сразу и поверх других приложений.", 10.5f, Ui.MUTED, false);
        overlayHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        admin.addView(overlayHint);

        /* guide */
        root.addView(sectionTitle("КАК ЭТО РАБОТАЕТ", "ИНСТРУКЦИЯ"), top(26));
        LinearLayout guide = Ui.column(this);
        guide.setBackground(Ui.stroke(Ui.CARD, 20, 0xFF2A2140, this, 1));
        Ui.pad(guide, this, 16, 14, 16, 16);
        root.addView(guide, Ui.lp(-1, -2));
        guide.addView(step("01", "Установите приложение на планшет у стойки и включите доступ администратора устройства."));
        guide.addView(step("02", "В начале сеанса приложение само блокирует экран. Игрок показывает код с сайта."));
        guide.addView(step("03", "Введите 8 цифр на экране блокировки. Код откроет устройство до конца сеанса."));
        guide.addView(step("04", "Код действует один раз и только на свой сеанс. После окончания экран блокируется снова."));

        TextView foot = Ui.mono(this, "METROBOOPHONE · 21 ДЕНЬ · 8 СЕАНСОВ", 9, Ui.MUTED);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, Ui.dp(this, 26), 0, 0);
        root.addView(foot);

        return scroll;
    }

    private TextView sectionTitle(String title, String sub) {
        TextView t = Ui.mono(this, title + "   " + sub, 9.5f, Ui.GOLD);
        t.setLetterSpacing(0.1f);
        return t;
    }

    private LinearLayout.LayoutParams top(int dp) {
        LinearLayout.LayoutParams p = Ui.lp(-1, -2);
        p.topMargin = Ui.dp(this, dp);
        return p;
    }

    private TextView button(String label, boolean primary) {
        TextView b = Ui.text(this, label, 11, primary ? Color.WHITE : Ui.TXT, true);
        b.setGravity(Gravity.CENTER);
        b.setLetterSpacing(0.1f);
        b.setBackground(primary ? Ui.gradient(Ui.RED, 0xFFFF7A3D, 999, this) : Ui.stroke(0xFF1B1529, 999, 0xFF3A2E52, this, 1));
        return b;
    }

    private LinearLayout step(String n, String text) {
        LinearLayout l = Ui.row(this);
        l.setPadding(0, Ui.dp(this, 7), 0, Ui.dp(this, 7));
        TextView num = Ui.mono(this, n, 12, Ui.GOLD);
        num.setMinWidth(Ui.dp(this, 30));
        l.addView(num);
        TextView t = Ui.text(this, text, 12, Ui.MUTED, false);
        l.addView(t, Ui.lp(0, -2, 1));
        return l;
    }

    /* ------------------------------------------------------------- status */

    private void renderStatus() {
        now.setTimeInMillis(System.currentTimeMillis());
        int idx = Schedule.currentIndex(now);
        if (idx >= 0) {
            long endMs = endOfSession(now, idx);
            long left = endMs - System.currentTimeMillis();
            statusTitle.setText("СЕАНС ИДЁТ");
            statusTitle.setTextColor(Ui.TXT);
            statusSub.setText("Сейчас играют · " + Schedule.russianDate(now));
            countdown.setText(Schedule.clock(left));
            countdown.setTextColor(Ui.GOLD);
            sessionWindow.setText("ОКНО " + Schedule.TIMES[idx] + "–" + Schedule.ENDS[idx] + " · КОД " + unlockedLabel(idx));
        } else {
            String[] next = Schedule.nextSession(now);
            statusTitle.setText("СЕАНСОВ НЕТ");
            statusTitle.setTextColor(Ui.TXT);
            countdown.setTextColor(Ui.MUTED);
            countdown.setText("—");
            if (next == null) {
                statusSub.setText("Расписание пусто");
                sessionWindow.setText("");
            } else {
                statusSub.setText("Следующий: " + next[1] + "–" + next[2] + " · " + humanDate(next[0]));
                sessionWindow.setText("ЭКРАН ОТКРОЕТСЯ АВТОМАТИЧЕСКИ");
            }
        }
    }

    private String unlockedLabel(int idx) {
        SharedPreferences p = getSharedPreferences("mb_admin", MODE_PRIVATE);
        String date = Schedule.dateKey(now);
        boolean open = p.getString("unlocked", "").equals(date + "|" + Schedule.timeKey(Schedule.TIMES[idx]));
        return open ? "ОТКРЫТО" : "ЖДЁМ КОД";
    }

    private long endOfSession(Calendar c, int idx) {
        Calendar e = (Calendar) c.clone();
        e.set(Calendar.HOUR_OF_DAY, Schedule.endMinutes(idx) / 60);
        e.set(Calendar.MINUTE, Schedule.endMinutes(idx) % 60);
        e.set(Calendar.SECOND, 0);
        e.set(Calendar.MILLISECOND, 0);
        return e.getTimeInMillis();
    }

    private String humanDate(String key) {
        String[] p = key.split("-");
        Calendar c = Calendar.getInstance();
        c.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
        return c.get(Calendar.DAY_OF_MONTH) + "." + Schedule.pad(c.get(Calendar.MONTH) + 1);
    }

    /* ------------------------------------------------------------- codes */

    private void loadCodes(boolean manual) {
        today = Schedule.dateKey(Calendar.getInstance());
        if (manual) refreshLabel.setText("ОБНОВЛЯЕМ…");
        io.execute(() -> {
            String raw = null;
            String error = null;
            try {
                raw = FirebaseClient.get("/bookings/" + today);
            } catch (Exception e) {
                error = e.getMessage();
            }
            final String data = raw;
            final String err = error;
            runOnUiThread(() -> {
                if (data != null && !data.equals("null")) {
                    try {
                        codes = new JSONObject(data);
                        getSharedPreferences("mb_admin", MODE_PRIVATE).edit().putString("codes_" + today, data).apply();
                    } catch (Exception ignored) {
                    }
                } else {
                    loadCachedCodes();
                }
                refreshLabel.setText("ОБНОВИТЬ КОДЫ");
                renderCodes();
                if (manual) {
                    if (err != null) toast("Нет связи: " + err);
                    else toast(data == null || data.equals("null") ? "На сегодня броней нет" : "Коды обновлены");
                }
            });
        });
    }

    private void loadCachedCodes() {
        String raw = getSharedPreferences("mb_admin", MODE_PRIVATE).getString("codes_" + today, null);
        if (raw == null) return;
        try {
            codes = new JSONObject(raw);
        } catch (Exception ignored) {
        }
    }

    private void renderCodes() {
        if (sessionsBox == null) return;
        sessionsBox.removeAllViews();
        SharedPreferences prefs = getSharedPreferences("mb_admin", MODE_PRIVATE);
        Calendar day = Calendar.getInstance();
        int shown = 0;
        for (int i = 0; i < Schedule.TIMES.length; i++) {
            if (!Schedule.runsOn(i, day.get(Calendar.DAY_OF_WEEK))) continue;
            shown++;
            LinearLayout row = Ui.row(this);
            Ui.pad(row, this, 0, 11, 0, 11);

            TextView time = Ui.mono(this, Schedule.TIMES[i], 14, Ui.TXT);
            row.addView(time, Ui.lp(Ui.dp(this, 52), -2));

            TextView win = Ui.mono(this, Schedule.TIMES[i] + "–" + Schedule.ENDS[i], 9.5f, Ui.MUTED);
            row.addView(win, Ui.lp(0, -2, 1));

            String code = null;
            if (codes != null) {
                JSONObject b = codes.optJSONObject(Schedule.timeKey(Schedule.TIMES[i]));
                if (b != null) code = b.optString("code", "");
            }

            boolean open = prefs.getString("unlocked", "").equals(today + "|" + Schedule.timeKey(Schedule.TIMES[i]));
            TextView chip;
            if (open) {
                chip = Ui.mono(this, "ОТКРЫТО", 9, Ui.MINT);
                chip.setBackground(Ui.stroke(0xFF0E2A20, 999, 0xFF1F6E4E, this, 1));
            } else if (code != null && !code.isEmpty()) {
                chip = Ui.mono(this, code.substring(0, 4) + " " + code.substring(4), 10.5f, Ui.GOLD);
                chip.setBackground(Ui.stroke(0xFF2A2210, 999, 0xFF5A4715, this, 1));
            } else {
                chip = Ui.mono(this, "СВОБОДНО", 9, Ui.MUTED);
                chip.setBackground(Ui.stroke(0xFF1B1529, 999, 0xFF332A48, this, 1));
            }
            chip.setPadding(Ui.dp(this, 10), Ui.dp(this, 6), Ui.dp(this, 10), Ui.dp(this, 6));
            row.addView(chip);

            if (i < Schedule.TIMES.length - 1) {
                View line = new View(this);
                line.setBackgroundColor(0xFF2A2140);
                sessionsBox.addView(line, Ui.lp(-1, 1));
            }
            sessionsBox.addView(row, Ui.lp(-1, -2));
        }
        if (shown == 0) {
            sessionsBox.addView(Ui.text(this, "Сегодня сеансов нет.", 12, Ui.MUTED, false));
        }
    }

    /* ------------------------------------------------------------- admin */

    private boolean isAdmin() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isAdminActive(new ComponentName(this, AdminReceiver.class));
    }

    private void renderAdmin() {
        if (adminState == null) return;
        if (isAdmin()) {
            adminState.setText("✓ Доступ администратора включён");
            adminState.setTextColor(Ui.MINT);
        } else {
            adminState.setText("Доступ администратора выключен");
            adminState.setTextColor(Ui.RED);
        }
    }

    private void askOverlay() {
        if (Build.VERSION.SDK_INT < 23) {
            toast("Разрешение не требуется");
            return;
        }
        if (Settings.canDrawOverlays(this)) {
            toast("Разрешение уже включено");
            return;
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            toast("Откройте настройки → Приложения → Metro Admin → Поверх других приложений");
        }
    }

    private void askAdmin() {
        if (isAdmin()) {
            toast("Доступ уже включён");
            return;
        }
        Intent i = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
        i.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, new ComponentName(this, AdminReceiver.class));
        i.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Нужен для блокировки экрана во время сеанса.");
        startActivity(i);
    }

    private void lockNow() {
        if (!isAdmin()) {
            askAdmin();
            return;
        }
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            dpm.lockNow();
        } catch (SecurityException ignored) {
        }
        Intent i = new Intent(this, LockActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
    }

    /* ------------------------------------------------------------- service */

    private void ensureService() {
        Intent i = new Intent(this, LockService.class);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i);
            else startService(i);
        } catch (Exception ignored) {
        }
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7);
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && !nm.areNotificationsEnabled()) {
                // the app still works; the persistent notification is only informational
            }
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
