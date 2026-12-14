package com.metroboophone.admin;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Full-screen lock. Opens only with the 8-digit code of the current session. */
public class LockActivity extends Activity {

    public static volatile boolean visible = false;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final StringBuilder entered = new StringBuilder();
    private final Calendar now = Calendar.getInstance();

    private TextView[] cells = new TextView[8];
    private TextView status, timer, window, message, verify;
    private int slot = -1;
    private boolean checking = false;

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        visible = true;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
                | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.BLACK);
        setContentView(build());
        try {
            startLockTask();
        } catch (Exception ignored) {
        }
        resolveSession();
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        resolveSession();
        handler.removeCallbacks(ticker);
        handler.post(ticker);
    }

    @Override protected void onPause() {
        super.onPause();
        visible = false;
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(ticker);
        io.shutdownNow();
        visible = false;
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        // lock screen cannot be left with the back button
    }

    /* ------------------------------------------------------------- screen */

    private View build() {
        LinearLayout root = Ui.column(this);
        root.setBackground(Ui.gradient(0xFF1B0F2B, 0xFF05040A, 0, this));
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.pad(root, this, 22, 40, 22, 24);

        TextView icon = Ui.text(this, "🔒", 30, Color.WHITE, false);
        icon.setGravity(Gravity.CENTER);
        icon.setBackground(Ui.stroke(0xFF241733, 20, 0xFF4A2C63, this, 1));
        LinearLayout.LayoutParams ip = Ui.lp(Ui.dp(this, 72), Ui.dp(this, 72));
        root.addView(icon, ip);

        status = Ui.mono(this, "УСТРОЙСТВО ЗАБЛОКИРОВАНО", 10, Ui.GOLD);
        status.setGravity(Gravity.CENTER);
        status.setLetterSpacing(0.16f);
        LinearLayout.LayoutParams sp = Ui.lp(-1, -2);
        sp.topMargin = Ui.dp(this, 18);
        root.addView(status, sp);

        TextView title = Ui.text(this, "Игра на паузе", 30, Ui.TXT, true);
        title.setTypeface(Typeface.create("sans-serif-black", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        root.addView(title, Ui.lp(-1, -2));

        window = Ui.mono(this, "", 12, Ui.MUTED);
        window.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams wp = Ui.lp(-1, -2);
        wp.topMargin = Ui.dp(this, 6);
        root.addView(window, wp);

        timer = Ui.mono(this, "00:00", 30, Ui.TXT);
        timer.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tp = Ui.lp(-1, -2);
        tp.topMargin = Ui.dp(this, 16);
        root.addView(timer, tp);

        LinearLayout boxes = Ui.row(this);
        boxes.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bp = Ui.lp(-1, -2);
        bp.topMargin = Ui.dp(this, 18);
        root.addView(boxes, bp);

        for (int i = 0; i < 8; i++) {
            TextView cell = Ui.mono(this, "", 19, Ui.TXT);
            cell.setGravity(Gravity.CENTER);
            cell.setBackground(Ui.stroke(0xFF181022, 10, 0xFF3B2850, this, 1));
            cells[i] = cell;
            LinearLayout.LayoutParams cp = Ui.lp(0, Ui.dp(this, 46), 1);
            cp.rightMargin = Ui.dp(this, i == 7 ? 0 : 5);
            boxes.addView(cell, cp);
        }

        message = Ui.text(this, "Введите код, который выдал сайт после оплаты", 11.5f, Ui.MUTED, false);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mp = Ui.lp(-1, -2);
        mp.topMargin = Ui.dp(this, 14);
        root.addView(message, mp);

        GridLayout pad = new GridLayout(this);
        pad.setColumnCount(3);
        pad.setRowCount(4);
        LinearLayout.LayoutParams gp = Ui.lp(-1, -2);
        gp.topMargin = Ui.dp(this, 8);
        gp.leftMargin = Ui.dp(this, 12);
        gp.rightMargin = Ui.dp(this, 12);
        root.addView(pad, gp);

        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "C", "0", "⌫"};
        for (final String k : keys) {
            TextView b = Ui.text(this, k, 20, k.equals("C") ? Ui.MUTED : Ui.TXT, true);
            b.setGravity(Gravity.CENTER);
            b.setBackground(k.equals("C") || k.equals("⌫")
                    ? Ui.stroke(0xFF171021, 14, 0xFF2F2344, this, 1)
                    : Ui.stroke(0xFF1D1429, 14, 0xFF342647, this, 1));
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = 0;
            p.height = Ui.dp(this, 54);
            p.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            p.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4), Ui.dp(this, 4));
            b.setOnClickListener(v -> onKey(k));
            pad.addView(b, p);
        }

        verify = Ui.text(this, "РАЗБЛОКИРОВАТЬ", 12, Color.WHITE, true);
        verify.setGravity(Gravity.CENTER);
        verify.setLetterSpacing(0.12f);
        verify.setBackground(Ui.gradient(Ui.RED, 0xFFFF7A3D, 999, this));
        verify.setOnClickListener(v -> tryUnlock());
        LinearLayout.LayoutParams vp = Ui.lp(-1, Ui.dp(this, 52));
        vp.topMargin = Ui.dp(this, 10);
        root.addView(verify, vp);

        TextView note = Ui.text(this, "Код действует только на один сеанс. После его окончания экран заблокируется снова.", 10, Ui.MUTED, false);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = Ui.lp(-1, -2);
        np.topMargin = Ui.dp(this, 14);
        root.addView(note, np);

        return root;
    }

    /* ------------------------------------------------------------- logic */

    private void resolveSession() {
        now.setTimeInMillis(System.currentTimeMillis());
        slot = Schedule.currentIndex(now);
        if (slot >= 0) {
            window.setText("СЕАНС " + Schedule.TIMES[slot] + "–" + Schedule.ENDS[slot] + " · " + Schedule.russianDate(now));
        } else {
            window.setText("СЕЙЧАС НЕТ СЕАНСА · ЭКРАН ОТКРОЕТСЯ ПО РАСПИСАНИЮ");
            message.setText("Сеанс ещё не начался или уже закончился.");
        }
        updateClock();
    }

    private void updateClock() {
        now.setTimeInMillis(System.currentTimeMillis());
        int cur = Schedule.currentIndex(now);
        if (cur != slot) resolveSession();
        if (slot >= 0) {
            Calendar e = (Calendar) now.clone();
            e.set(Calendar.HOUR_OF_DAY, Schedule.endMinutes(slot) / 60);
            e.set(Calendar.MINUTE, Schedule.endMinutes(slot) % 60);
            e.set(Calendar.SECOND, 0);
            e.set(Calendar.MILLISECOND, 0);
            timer.setText("ДО КОНЦА " + Schedule.clock(e.getTimeInMillis() - System.currentTimeMillis()));
        } else {
            timer.setText("—");
        }
    }

    private void onKey(String k) {
        if (checking) return;
        if (k.equals("C")) {
            entered.setLength(0);
        } else if (k.equals("⌫")) {
            if (entered.length() > 0) entered.setLength(entered.length() - 1);
        } else if (entered.length() < 8) {
            entered.append(k);
        }
        paintCells();
        message.setText("Введите код, который выдал сайт после оплаты");
        message.setTextColor(Ui.MUTED);
        if (entered.length() == 8) tryUnlock();
    }

    private void paintCells() {
        for (int i = 0; i < 8; i++) {
            cells[i].setText(i < entered.length() ? String.valueOf(entered.charAt(i)) : "");
            cells[i].setBackground(Ui.stroke(i < entered.length() ? 0xFF2A1A3A : 0xFF181022, 10,
                    i < entered.length() ? Ui.RED : 0xFF3B2850, this, 1));
        }
    }

    private void tryUnlock() {
        if (checking) return;
        if (slot < 0) {
            message.setText("Сейчас нет активного сеанса. Код откроется по расписанию.");
            message.setTextColor(Ui.GOLD);
            return;
        }
        if (entered.length() != 8) {
            message.setText("В коде должно быть 8 цифр");
            message.setTextColor(Ui.GOLD);
            return;
        }
        checking = true;
        verify.setText("ПРОВЕРЯЕМ…");
        final String code = entered.toString();
        final String date = Schedule.dateKey(now);
        final String key = Schedule.timeKey(Schedule.TIMES[slot]);
        io.execute(() -> {
            String expected = null;
            String error = null;
            try {
                String raw = FirebaseClient.get("/bookings/" + date + "/" + key + "/code");
                if (raw != null) {
                    raw = raw.trim();
                    if (raw.startsWith("\"") && raw.endsWith("\"")) raw = raw.substring(1, raw.length() - 1);
                    if (!raw.isEmpty() && !raw.equals("null")) expected = raw;
                }
            } catch (Exception e) {
                error = e.getMessage();
            }
            if (expected == null) expected = cachedCode(date, key);
            final String exp = expected;
            final String err = error;
            runOnUiThread(() -> {
                checking = false;
                verify.setText("РАЗБЛОКИРОВАТЬ");
                if (exp == null) {
                    message.setText(err == null ? "На этот сеанс нет оплаченной брони" : "Нет связи с Firebase. Попросите обновить коды.");
                    message.setTextColor(Ui.RED);
                    shake();
                    return;
                }
                if (!exp.equals(code)) {
                    message.setText("Неверный код. Проверьте цифры на сайте.");
                    message.setTextColor(Ui.RED);
                    shake();
                    return;
                }
                SharedPreferences p = getSharedPreferences("mb_admin", MODE_PRIVATE);
                p.edit().putString("unlocked", date + "|" + key).putString("unlocked_code", code).apply();
                markUsed(date, key, code);
                message.setText("Игра открыта до " + Schedule.ENDS[slot]);
                message.setTextColor(Ui.MINT);
                status.setText("РАЗБЛОКИРОВАНО");
                try {
                    stopLockTask();
                } catch (Exception ignored) {
                }
                handler.postDelayed(() -> {
                    try {
                        finishAndRemoveTask();
                    } catch (Exception e) {
                        finish();
                    }
                }, 700);
            });
        });
    }

    private String cachedCode(String date, String key) {
        String raw = getSharedPreferences("mb_admin", MODE_PRIVATE).getString("codes_" + date, null);
        if (raw == null) return null;
        try {
            JSONObject day = new JSONObject(raw);
            JSONObject b = day.optJSONObject(key);
            if (b == null) return null;
            String code = b.optString("code", "");
            return code.isEmpty() ? null : code;
        } catch (Exception e) {
            return null;
        }
    }

    private void markUsed(String date, String key, String code) {
        try {
            FirebaseClient.put("/used/" + date + "/" + key,
                    "{\"at\":" + System.currentTimeMillis() + ",\"code\":\"" + code + "\"}");
        } catch (Exception ignored) {
        }
    }

    private void shake() {
        entered.setLength(0);
        paintCells();
        final View v = getWindow().getDecorView();
        v.animate().translationX(14).setDuration(55).withEndAction(() ->
                v.animate().translationX(-14).setDuration(55).withEndAction(() ->
                        v.animate().translationX(0).setDuration(55).start()).start()).start();
    }
}
