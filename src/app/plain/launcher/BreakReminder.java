package app.plain.launcher;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.Collections;

/**
 * Suggests a break after a long sitting in one app. There is no service: one timer is set when the
 * home screen is left and cancelled on return. It never wakes a sleeping phone.
 */
public class BreakReminder extends BroadcastReceiver {

    private static final String CHANNEL = "breaks";
    private static final long MINUTE = 60_000;

    static int minutes(Context context) {
        return prefs(context).getInt("breakMinutes", 0);
    }

    private static boolean on(Context context) {
        return minutes(context) > 0 && prefs(context).getBoolean("usage", false) && Usage.allowed(context);
    }

    static void homeLeft(Context context) {
        if (on(context)) schedule(context, minutes(context) * MINUTE);
    }

    static void homeShown(Context context) {
        if (minutes(context) == 0) return;
        alarms(context).cancel(timer(context));
        notifications(context).cancel(1);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!on(context)) return;
        PendingResult result = goAsync();
        new Thread(() -> {
            try {
                check(context);
            } finally {
                result.finish();
            }
        }).start();
    }

    private static void check(Context context) {
        long limit = minutes(context) * MINUTE;
        long next = limit;
        boolean screenOn = ((PowerManager) context.getSystemService(Context.POWER_SERVICE)).isInteractive();
        Usage usage = screenOn ? Usage.read(context) : null;
        if (usage != null && context.getPackageName().equals(usage.current)) return; // back on the home screen
        if (usage != null && usage.current != null && !skipped(context, usage.current)) {
            long sitting = System.currentTimeMillis() - usage.sittingStart;
            // Timers can be a moment early or late, so allow a few seconds.
            if (sitting >= limit - 5_000) remind(context, usage.current, sitting);
            else next = limit - sitting;
        }
        schedule(context, next);
    }

    private static boolean skipped(Context context, String app) {
        return prefs(context).getStringSet("breakSkip", Collections.emptySet()).contains(app);
    }

    private static void remind(Context context, String app, long sitting) {
        PackageManager packages = context.getPackageManager();
        CharSequence name;
        try {
            name = packages.getApplicationLabel(packages.getApplicationInfo(app, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return; // not a normal app, such as a system screen
        }
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Break reminders",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        channel.enableVibration(true);
        notifications(context).createNotificationChannel(channel);

        PendingIntent home = PendingIntent.getActivity(context, 0, new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME).setClass(context, HomeActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        notifications(context).notify(1, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.line_clock)
                .setContentTitle("Time for a break?")
                .setContentText("You've been in " + name + " for " + Usage.format(sitting) + ".")
                .setContentIntent(home)
                .addAction(new Notification.Action.Builder(null, "Take a break", home).build())
                .setAutoCancel(true)
                .setTimeoutAfter(5 * MINUTE)
                .build());
    }

    private static void schedule(Context context, long delay) {
        // Not a "wakeup" timer: if the phone is asleep it waits until someone turns it on.
        // Android may delay a timer by three quarters of its length, up to 10 minutes, and usually
        // does. So that span is made to end at the right moment instead of starting there. If the
        // timer comes early, check() simply sets another for the time that is left.
        long slack = Math.min(10 * MINUTE, delay * 3 / 7);
        alarms(context).setWindow(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + delay - slack, slack, timer(context));
    }

    private static PendingIntent timer(Context context) {
        return PendingIntent.getBroadcast(context, 0, new Intent(context, BreakReminder.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static AlarmManager alarms(Context context) {
        return (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
    }

    private static NotificationManager notifications(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("plain", Context.MODE_PRIVATE);
    }
}
