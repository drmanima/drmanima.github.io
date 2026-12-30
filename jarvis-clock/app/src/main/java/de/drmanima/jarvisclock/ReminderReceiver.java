package de.drmanima.jarvisclock;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.util.List;

/**
 * Reminds the user when it is time, even if the clock is not running. The system forgets all alarms when the
 * phone restarts or the app is updated, so this is also called then, and makes up for what was missed.
 */
public class ReminderReceiver extends BroadcastReceiver {

    private static final String CHANNEL = "reminders";

    @Override
    public void onReceive(Context context, Intent intent) {
        List<Reminders.Reminder> due = Reminders.takeDue(context, System.currentTimeMillis());
        if (due.isEmpty()) return;
        for (Reminders.Reminder r : due) show(context, r);
        if (!ClockService.running) return;

        // The system only stays awake until this method returns; bridge the way to the speech output.
        context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisClock:reminder")
                .acquire(10_000);
        context.startForegroundService(new Intent(context, ClockService.class)
                .setAction(ClockService.ACTION_SPEAK_REMINDER)
                .putExtra(ClockService.EXTRA_TEXT, Announcements.remind(due)));
    }

    private static void show(Context context, Reminders.Reminder r) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Erinnerungen", NotificationManager.IMPORTANCE_HIGH));
        String text = r.text.isEmpty() ? "Du wolltest jetzt erinnert werden." : r.text;
        nm.notify("reminder", r.id, new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("Erinnerung")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER)
                .setWhen(r.at)
                .setShowWhen(true)
                .setContentIntent(PendingIntent.getActivity(context, 0,
                        new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
    }
}
