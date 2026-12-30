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
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Reminders written on the Notes page. One timer is set, for whichever comes next. */
public class NoteReminder extends BroadcastReceiver {

    private static final String CHANNEL = "reminders";

    static JSONArray all(Context context) {
        try {
            return new JSONArray(prefs(context).getString("reminders", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static void save(Context context, JSONArray reminders) {
        prefs(context).edit().putString("reminders", reminders.toString()).apply();
        schedule(context);
    }

    /** Also called when the launcher starts, because a restart clears Android's timers. */
    static void schedule(Context context) {
        long next = Long.MAX_VALUE;
        JSONArray reminders = all(context);
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject reminder = reminders.optJSONObject(i);
            if (!reminder.optBoolean("shown")) next = Math.min(next, reminder.optLong("time"));
        }
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        PendingIntent timer = PendingIntent.getBroadcast(context, 1, new Intent(context, NoteReminder.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (next == Long.MAX_VALUE) {
            alarms.cancel(timer);
        } else if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            // Ordinary timers can come up to an hour late, which is no use for a reminder.
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, timer);
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, timer);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        JSONArray reminders = all(context);
        long now = System.currentTimeMillis();
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject reminder = reminders.optJSONObject(i);
            if (reminder.optBoolean("shown") || reminder.optLong("time") > now) continue;
            show(context, reminder.optString("text"), 100 + i);
            try {
                reminder.put("shown", true);
            } catch (JSONException ignored) {
            }
        }
        save(context, reminders);
    }

    private static void show(Context context, String text, int id) {
        NotificationManager notifications =
                (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL, "Reminders",
                NotificationManager.IMPORTANCE_HIGH));
        notifications.notify(id, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.line_notes)
                .setContentTitle(text)
                .setContentText("Reminder from Plain")
                .setContentIntent(PendingIntent.getActivity(context, 1, new Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME).setClass(context, HomeActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("plain", Context.MODE_PRIVATE);
    }
}
