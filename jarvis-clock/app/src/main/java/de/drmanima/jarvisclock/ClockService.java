package de.drmanima.jarvisclock;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;

/** Foreground service that keeps the floating clock on top of other apps. */
public class ClockService extends Service {

    public static final String ACTION_STOP = "de.drmanima.jarvisclock.STOP";
    private static final String CHANNEL = "clock";
    private static final int[] SIZES_DP = {140, 200, 260};

    private WindowManager wm;
    private JarvisClockView view;
    private WindowManager.LayoutParams lp;
    private int sizeIndex = 1;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startInForeground();
        if (view == null) showOverlay();
        return START_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Schwebende Uhr", NotificationManager.IMPORTANCE_MIN));

        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ClockService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE);

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Jarvis Uhr aktiv")
                .setContentText("Antippen zum Beenden")
                .setContentIntent(stop)
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showOverlay() {
        wm = getSystemService(WindowManager.class);
        view = new JarvisClockView(this);

        int size = dp(SIZES_DP[sizeIndex]);
        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(24);
        lp.y = dp(120);

        view.setOnTouchListener(new android.view.View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;
            private long lastTap;

            @Override
            public boolean onTouch(android.view.View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = lp.x;
                        startY = lp.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) moved = true;
                        if (moved) {
                            lp.x = startX + (int) dx;
                            lp.y = startY + (int) dy;
                            wm.updateViewLayout(view, lp);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            long t = System.currentTimeMillis();
                            if (t - lastTap < 350) {
                                cycleSize();
                                lastTap = 0;
                            } else {
                                lastTap = t;
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        wm.addView(view, lp);
    }

    private void cycleSize() {
        sizeIndex = (sizeIndex + 1) % SIZES_DP.length;
        lp.width = lp.height = dp(SIZES_DP[sizeIndex]);
        wm.updateViewLayout(view, lp);
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    @Override
    public void onDestroy() {
        if (view != null && wm != null) {
            wm.removeView(view);
            view = null;
        }
        super.onDestroy();
    }
}
