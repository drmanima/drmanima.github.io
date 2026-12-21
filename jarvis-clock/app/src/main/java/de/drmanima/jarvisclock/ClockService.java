package de.drmanima.jarvisclock;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

/** Foreground service that keeps the floating clock on top of other apps. */
public class ClockService extends Service {

    public static final String ACTION_STOP = "de.drmanima.jarvisclock.STOP";
    private static final String CHANNEL = "clock";
    private static final int[] SIZES_DP = {140, 200, 260};
    private static final int COLLAPSED_DP = 64;

    private WindowManager wm;
    private JarvisClockView view;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private int sizeIndex;
    private boolean collapsed;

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
        prefs = getSharedPreferences("clock", MODE_PRIVATE);
        sizeIndex = prefs.getInt("size", 1);
        collapsed = prefs.getBoolean("collapsed", false);

        view = new JarvisClockView(this);
        view.setCollapsed(collapsed);

        int size = currentSize();
        lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = prefs.getInt("x", dp(24));
        lp.y = prefs.getInt("y", dp(120));
        keepOnScreen();

        view.setOnTouchListener(new TouchHandler());
        wm.addView(view, lp);
    }

    /** Drag moves the clock, a tap collapses or expands it, a double tap changes the size. */
    private class TouchHandler extends GestureDetector.SimpleOnGestureListener
            implements View.OnTouchListener {

        private final GestureDetector taps = new GestureDetector(ClockService.this, this);
        private final int slop = ViewConfiguration.get(ClockService.this).getScaledTouchSlop();
        private float downX, downY;
        private int startX, startY;
        private boolean moved;

        TouchHandler() {
            taps.setIsLongpressEnabled(false);
        }

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouch(View v, MotionEvent e) {
            taps.onTouchEvent(e);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX();
                    downY = e.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    moved = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                    if (moved) {
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        wm.updateViewLayout(view, lp);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (moved) applyLayout();
                    break;
            }
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            // Delivered with a delay, so the clock may already have been closed.
            if (view != null) toggleCollapsed();
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (collapsed) {
                toggleCollapsed();
            } else {
                sizeIndex = (sizeIndex + 1) % SIZES_DP.length;
                resizeAroundCenter();
            }
            return true;
        }
    }

    private void toggleCollapsed() {
        collapsed = !collapsed;
        view.setCollapsed(collapsed);
        resizeAroundCenter();
    }

    private int currentSize() {
        return dp(collapsed ? COLLAPSED_DP : SIZES_DP[sizeIndex]);
    }

    private void resizeAroundCenter() {
        int size = currentSize();
        lp.x += (lp.width - size) / 2;
        lp.y += (lp.height - size) / 2;
        lp.width = lp.height = size;
        applyLayout();
    }

    private void applyLayout() {
        keepOnScreen();
        wm.updateViewLayout(view, lp);
        prefs.edit()
                .putInt("size", sizeIndex)
                .putBoolean("collapsed", collapsed)
                .putInt("x", lp.x)
                .putInt("y", lp.y)
                .apply();
    }

    /** Keeps the clock fully visible; collapsed, it also docks to the nearer side edge. */
    private void keepOnScreen() {
        Point area = usableArea();
        int maxX = Math.max(0, area.x - lp.width);
        int maxY = Math.max(0, area.y - lp.height);
        if (collapsed) {
            lp.x = lp.x > maxX / 2 ? maxX : 0;
        } else {
            lp.x = Math.max(0, Math.min(lp.x, maxX));
        }
        lp.y = Math.max(0, Math.min(lp.y, maxY));
    }

    private Point usableArea() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowMetrics m = wm.getMaximumWindowMetrics();
            Insets bars = m.getWindowInsets().getInsets(WindowInsets.Type.systemBars());
            return new Point(m.getBounds().width() - bars.left - bars.right,
                    m.getBounds().height() - bars.top - bars.bottom);
        }
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return new Point(dm.widthPixels, dm.heightPixels);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (view == null) return;
        // Stay docked on the right when the screen gets wider.
        if (collapsed && lp.x > 0) lp.x = Integer.MAX_VALUE;
        applyLayout();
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
