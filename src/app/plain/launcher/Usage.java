package app.plain.launcher;

import android.app.AppOpsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.os.Process;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads how long each app was on screen from the log Android already keeps. Nothing is stored or
 * watched in the background: the log is read only when someone looks, or a break check is due.
 */
class Usage {

    /** Leaving an app for less than this still counts as one sitting. */
    private static final long SHORT_GAP = 60_000;
    private static final long HOUR = 3_600_000;
    // Named in newer Android versions only; older ones never send them.
    private static final int SCREEN_OFF = 16, SHUTDOWN = 26, STARTUP = 27;

    static class AppTime {
        long millis;
        int opens;
    }

    /** Time and opens per package since midnight. */
    final Map<String, AppTime> today = new HashMap<>();
    /** The app on screen now, or null, and when this sitting began. */
    String current;
    long sittingStart;

    static boolean allowed(Context context) {
        AppOpsManager ops = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        return ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    /** Slow enough to belong on a background thread. */
    static Usage read(Context context) {
        Calendar midnight = Calendar.getInstance();
        midnight.set(Calendar.HOUR_OF_DAY, 0);
        midnight.set(Calendar.MINUTE, 0);
        midnight.set(Calendar.SECOND, 0);
        midnight.set(Calendar.MILLISECOND, 0);
        long now = System.currentTimeMillis();
        Usage usage = new Usage();
        // Start early to catch an app that was already open at midnight.
        UsageStatsManager manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        UsageEvents events = manager.queryEvents(midnight.getTimeInMillis() - 3 * HOUR, now);
        if (events != null) usage.add(events, midnight.getTimeInMillis(), now);
        return usage;
    }

    private void add(UsageEvents events, long midnight, long now) {
        UsageEvents.Event event = new UsageEvents.Event();
        String last = null, screen = null;
        long resumed = 0, left = 0, previous = 0;
        while (events.getNextEvent(event)) {
            int type = event.getEventType();
            long time = event.getTimeStamp();
            String app = event.getPackageName();
            String name = event.getClassName();
            if (type == STARTUP || name != null && name.endsWith(".FallbackHome")) {
                // The phone just started. If it lost power, nothing says when the last app closed,
                // so count only up to the last thing that was recorded.
                if (current != null) count(current, resumed, previous, midnight);
                current = last = null;
                continue;
            }
            previous = time;
            if (type == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                if (current != null) {
                    count(current, resumed, time, midnight);
                    last = current;
                    left = time;
                }
                boolean sameSitting = app.equals(last) && time - left < SHORT_GAP;
                if (!sameSitting) {
                    sittingStart = time;
                    if (time >= midnight) of(app).opens++;
                }
                current = app;
                screen = name;
                resumed = time;
            } else if (current != null && (type == SCREEN_OFF || type == SHUTDOWN
                    || type == UsageEvents.Event.MOVE_TO_BACKGROUND && app.equals(current)
                    && (screen == null || screen.equals(name)))) {
                count(current, resumed, time, midnight);
                last = current;
                left = time;
                current = null;
            }
        }
        if (current != null) count(current, resumed, now, midnight);
    }

    private void count(String app, long from, long to, long midnight) {
        long millis = to - Math.max(from, midnight);
        if (millis > 0) of(app).millis += millis;
    }

    private AppTime of(String app) {
        AppTime time = today.get(app);
        if (time == null) today.put(app, time = new AppTime());
        return time;
    }

    long total(Set<String> packages) {
        long total = 0;
        for (String app : packages) if (today.containsKey(app)) total += today.get(app).millis;
        return total;
    }

    static String format(long millis) {
        long minutes = millis / 60_000;
        if (minutes < 1) return millis > 0 ? "Under 1 min" : "0 min";
        return minutes < 60 ? minutes + " min" : minutes / 60 + "h " + minutes % 60 + "m";
    }
}
