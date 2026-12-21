package de.drmanima.jarvisclock;

import android.Manifest;
import android.app.AlarmManager;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract.Attendees;
import android.provider.CalendarContract.Instances;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Keeps battery level, next alarm and next appointment up to date while the screen is on. */
final class StatusMonitor extends BroadcastReceiver {

    private static final long DAY = 24 * 60 * 60 * 1000L;

    /** Battery in percent, or -1 while unknown. */
    int battery = -1;
    boolean charging;
    /** Wall-clock times within the next 24 hours, or 0 if there is nothing. */
    long alarmAt;
    long eventAt;
    String eventTitle = "";

    private final Context context;
    private final Runnable onChange;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    StatusMonitor(Context context, Runnable onChange) {
        this.context = context;
        this.onChange = onChange;
    }

    void start() {
        IntentFilter filter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED);
        context.registerReceiver(this, filter);
        refresh();
    }

    void stop() {
        context.unregisterReceiver(this);
        worker.shutdown();
        main.removeCallbacksAndMessages(null);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            battery = level < 0 || scale <= 0 ? -1 : Math.round(level * 100f / scale);
            charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            onChange.run();
        } else {
            refresh();
        }
    }

    void refresh() {
        long now = System.currentTimeMillis();
        AlarmManager.AlarmClockInfo next =
                context.getSystemService(AlarmManager.class).getNextAlarmClock();
        alarmAt = next != null && next.getTriggerTime() > now && next.getTriggerTime() < now + DAY
                ? next.getTriggerTime() : 0;
        onChange.run();
        worker.execute(() -> loadNextEvent(now));
    }

    private void loadNextEvent(long now) {
        long begin = 0;
        String title = "";
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED) {
            Uri.Builder uri = Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(uri, now);
            ContentUris.appendId(uri, now + DAY);
            try (Cursor c = context.getContentResolver().query(uri.build(),
                    new String[]{Instances.BEGIN, Instances.TITLE},
                    Instances.ALL_DAY + "=0 AND " + Instances.VISIBLE + "=1 AND "
                            + Instances.BEGIN + ">" + now + " AND "
                            + Instances.SELF_ATTENDEE_STATUS + "!=" + Attendees.ATTENDEE_STATUS_DECLINED,
                    null, Instances.BEGIN + " ASC")) {
                if (c != null && c.moveToFirst()) {
                    begin = c.getLong(0);
                    title = c.isNull(1) ? "" : c.getString(1).trim();
                }
            } catch (RuntimeException e) {
                // A broken or missing calendar app must not take the clock down.
                Log.w("JarvisClock", "Calendar not readable", e);
            }
        }
        long at = begin;
        String name = title;
        main.post(() -> {
            eventAt = at;
            eventTitle = name;
            onChange.run();
        });
    }
}
