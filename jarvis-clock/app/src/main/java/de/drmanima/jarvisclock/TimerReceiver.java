package de.drmanima.jarvisclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** Wakes the clock service when a countdown ends while the phone is asleep. */
public class TimerReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        // The system only stays awake until this method returns; bridge the service start.
        context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisClock:timer")
                .acquire(10_000);
        context.startForegroundService(new Intent(context, ClockService.class)
                .setAction(ClockService.ACTION_TIMER_DONE));
    }
}
