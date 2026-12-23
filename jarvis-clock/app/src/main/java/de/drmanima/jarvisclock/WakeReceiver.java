package de.drmanima.jarvisclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

/** Wakes the clock service for a finished countdown or an appointment while the phone is asleep. */
public class WakeReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        // The system only stays awake until this method returns; bridge the service start.
        context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisClock:wake")
                .acquire(10_000);
        context.startForegroundService(new Intent(context, ClockService.class)
                .setAction(intent.getAction()));
    }
}
