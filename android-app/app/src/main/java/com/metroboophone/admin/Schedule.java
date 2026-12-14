package com.metroboophone.admin;

import java.util.Calendar;

/** Session timetable: 8 sessions, windows 12-17 minutes, Mon-Fri base. */
public final class Schedule {

    public static final String[] TIMES = {
            "8:10", "9:15", "10:15", "11:20", "12:25", "13:30", "14:35", "15:40"
    };
    public static final String[] ENDS = {
            "8:27", "9:27", "10:32", "11:37", "12:42", "13:47", "14:52", "15:57"
    };
    public static final int[] PRICES = {14, 7, 10, 9, 12, 11, 10, 13};

    private Schedule() {
    }

    public static int startMinutes(int slot) {
        return toMinutes(TIMES[slot]);
    }

    public static int endMinutes(int slot) {
        return toMinutes(ENDS[slot]);
    }

    public static int toMinutes(String t) {
        String[] p = t.split(":");
        return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
    }

    public static int nowMinutes(Calendar c) {
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** Weekday rule per slot, Calendar.MONDAY..FRIDAY. */
    public static boolean runsOn(int slot, int dayOfWeek) {
        if (dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY) return false;
        if (slot == 6) return dayOfWeek != Calendar.THURSDAY;      // 14:35: Mon, Tue, Wed, Fri
        if (slot == 7) return dayOfWeek == Calendar.WEDNESDAY;     // 15:40: Wed only
        return true;
    }

    /** Index of the session happening now, or -1. */
    public static int currentIndex(Calendar c) {
        int m = nowMinutes(c);
        for (int i = 0; i < TIMES.length; i++) {
            if (runsOn(i, c.get(Calendar.DAY_OF_WEEK)) && m >= startMinutes(i) && m < endMinutes(i)) {
                return i;
            }
        }
        return -1;
    }

    /** Next session within the next 21 days {dateKey, slot}, or null. */
    public static String[] nextSession(Calendar now) {
        for (int d = 0; d < 21; d++) {
            Calendar c = (Calendar) now.clone();
            c.add(Calendar.DAY_OF_MONTH, d);
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            for (int i = 0; i < TIMES.length; i++) {
                if (!runsOn(i, c.get(Calendar.DAY_OF_WEEK))) continue;
                boolean today = d == 0;
                if (today && nowMinutes(now) >= startMinutes(i)) continue;
                return new String[]{dateKey(c), TIMES[i], ENDS[i]};
            }
        }
        return null;
    }

    public static String dateKey(Calendar c) {
        return pad(c.get(Calendar.YEAR)) + "-" + pad(c.get(Calendar.MONTH) + 1) + "-" + pad(c.get(Calendar.DAY_OF_MONTH));
    }

    public static String timeKey(String time) {
        return time.replace(":", "");
    }

    public static String pad(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    public static String clock(long millis) {
        long sec = Math.max(0, millis / 1000);
        long m = sec / 60;
        long s = sec % 60;
        return pad((int) m) + ":" + pad((int) s);
    }

    public static String russianDate(Calendar c) {
        String[] wd = {"воскресенье", "понедельник", "вторник", "среда", "четверг", "пятница", "суббота"};
        String[] mon = {"января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"};
        return wd[c.get(Calendar.DAY_OF_WEEK)] + ", " + c.get(Calendar.DAY_OF_MONTH) + " " + mon[c.get(Calendar.MONTH)];
    }
}
