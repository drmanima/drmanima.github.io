package de.drmanima.jarvisclock;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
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
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;

import java.util.ArrayList;
import java.util.List;

/** Foreground service that keeps the floating clock on top of other apps and runs its timer. */
public class ClockService extends Service {

    public static final String ACTION_STOP = "de.drmanima.jarvisclock.STOP";
    static final String ACTION_TIMER_DONE = "de.drmanima.jarvisclock.TIMER_DONE";
    static final String ACTION_SILENCE = "de.drmanima.jarvisclock.SILENCE";

    private static final String CHANNEL = "clock";
    private static final String CHANNEL_TIMER = "timer";
    private static final int NOTIFICATION = 1;
    private static final int NOTIFICATION_TIMER = 2;

    private static final int[] SIZES_DP = {140, 200, 260};
    private static final int COLLAPSED_DP = 64;
    /** The menu needs room for fingers, whatever size the clock has. */
    private static final int MENU_DP = 220;

    private static final long MINUTE = 60_000;
    private static final int[] PRESET_MINUTES = {1, 3, 5, 10, 15, 30, 60};
    private static final long MENU_TIMEOUT = 8_000;
    private static final long RING_TIMEOUT = 60_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable closeMenu = this::closeMenu;
    private final Runnable timerDone = this::onTimerDone;
    private final Runnable endRinging = this::endRinging;

    private final ClockTimer timer = new ClockTimer();
    private final List<Runnable> menuActions = new ArrayList<>();

    private WindowManager wm;
    private JarvisClockView view;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private StatusMonitor status;
    private TimerAlarm alarm;
    private int sizeIndex;
    private boolean collapsed;
    private boolean menuOpen;
    private boolean ringing;
    /**
     * Where the user put the clock's center, as a fraction of the screen. The window position is
     * always derived from it, so resizing or rotating never makes the clock wander.
     */
    private float anchorX, anchorY;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startInForeground();
        if (view == null) {
            showOverlay();
        } else {
            status.refresh();
        }
        if (ACTION_TIMER_DONE.equals(action)) onTimerDone();
        if (ACTION_SILENCE.equals(action)) silence();
        return START_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Schwebende Uhr", NotificationManager.IMPORTANCE_MIN));

        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Jarvis Uhr aktiv")
                .setContentText("Antippen zum Beenden")
                .setContentIntent(serviceIntent(ACTION_STOP))
                .setOngoing(true)
                .build();

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION, n);
        }
    }

    private PendingIntent serviceIntent(String action) {
        return PendingIntent.getService(this, 1,
                new Intent(this, ClockService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showOverlay() {
        wm = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("clock", MODE_PRIVATE);
        sizeIndex = prefs.getInt("size", 1);
        collapsed = prefs.getBoolean("collapsed", false);
        timer.load(prefs, bootCount());
        alarm = new TimerAlarm(this);
        status = new StatusMonitor(this, () -> {
            if (view != null) view.invalidate();
        });

        view = new JarvisClockView(this, timer, status);
        view.setCollapsed(collapsed);

        lp = new WindowManager.LayoutParams(0, 0,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        Point area = usableArea();
        anchorX = prefs.getFloat("anchorX", (dp(24) + currentSize() / 2f) / area.x);
        anchorY = prefs.getFloat("anchorY", (dp(120) + currentSize() / 2f) / area.y);
        placeWindow();

        view.setOnTouchListener(new TouchHandler());
        wm.addView(view, lp);
        status.start();
        scheduleTimerEnd();
    }

    /**
     * Drag moves the clock, a tap collapses or expands it, a double tap changes the size and a
     * long press opens the timer menu.
     */
    private class TouchHandler extends GestureDetector.SimpleOnGestureListener
            implements View.OnTouchListener {

        private final GestureDetector taps = new GestureDetector(ClockService.this, this);
        private final int slop = ViewConfiguration.get(ClockService.this).getScaledTouchSlop();
        private float downX, downY;
        private int startX, startY;
        private boolean moved;
        private boolean longPressed;
        /** The last tap went to the menu or the ringing timer, so it means nothing else. */
        private boolean tapUsed;

        @Override
        @SuppressLint("ClickableViewAccessibility")
        public boolean onTouch(View v, MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = e.getRawX();
                downY = e.getRawY();
                startX = lp.x;
                startY = lp.y;
                moved = false;
                longPressed = false;
            }
            taps.onTouchEvent(e);
            if (longPressed) return true;
            switch (e.getActionMasked()) {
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
                    if (moved) dropHere();
                    break;
            }
            return true;
        }

        @Override
        public boolean onSingleTapUp(MotionEvent e) {
            tapUsed = ringing || menuOpen;
            if (ringing) {
                silence();
            } else if (menuOpen) {
                int item = view.menuItemAt(e.getX(), e.getY());
                closeMenu();
                if (item != JarvisClockView.CLOSE) menuActions.get(item).run();
            }
            return true;
        }

        @Override
        public boolean onSingleTapConfirmed(MotionEvent e) {
            // Delivered with a delay, so the clock may already have been closed.
            if (view != null && !tapUsed) toggleCollapsed();
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent e) {
            if (tapUsed) return true;
            if (collapsed) {
                toggleCollapsed();
            } else {
                sizeIndex = (sizeIndex + 1) % SIZES_DP.length;
                applyLayout();
            }
            return true;
        }

        @Override
        public void onLongPress(MotionEvent e) {
            if (view == null || moved || ringing || menuOpen) return;
            longPressed = true;
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            openMenu();
        }
    }

    private void toggleCollapsed() {
        collapsed = !collapsed;
        view.setCollapsed(collapsed);
        applyLayout();
    }

    // ---- Timer

    private void openMenu() {
        List<String> labels = new ArrayList<>();
        menuActions.clear();
        if (!timer.isActive()) {
            for (int minutes : PRESET_MINUTES) {
                addItem(labels, minutes + "\nMIN", () -> timer.startCountdown(minutes * MINUTE, uptime()));
            }
            addItem(labels, "STOPP\nUHR", () -> timer.startStopwatch(uptime()));
        } else {
            if (timer.mode() == ClockTimer.Mode.COUNTDOWN) {
                addItem(labels, "+1\nMIN", () -> timer.extend(MINUTE));
            } else {
                addItem(labels, "NEU", () -> timer.startStopwatch(uptime()));
            }
            addItem(labels, timer.isRunning() ? "PAUSE" : "WEITER", () -> timer.togglePause(uptime()));
            addItem(labels, "ENDE", timer::stop);
        }
        menuOpen = true;
        view.setMenu(labels.toArray(new String[0]));
        applyLayout();
        handler.postDelayed(closeMenu, MENU_TIMEOUT);
    }

    private void addItem(List<String> labels, String label, Runnable action) {
        labels.add(label);
        menuActions.add(() -> {
            action.run();
            onTimerChanged();
        });
    }

    private void closeMenu() {
        handler.removeCallbacks(closeMenu);
        if (!menuOpen) return;
        menuOpen = false;
        view.setMenu(null);
        applyLayout();
    }

    private void onTimerChanged() {
        timer.save(prefs, bootCount());
        scheduleTimerEnd();
        view.invalidate();
    }

    /** The handler is precise while the phone is awake, the alarm wakes it up if it sleeps. */
    private void scheduleTimerEnd() {
        AlarmManager am = getSystemService(AlarmManager.class);
        PendingIntent wakeUp = PendingIntent.getBroadcast(this, 2,
                new Intent(this, TimerReceiver.class), PendingIntent.FLAG_IMMUTABLE);
        handler.removeCallbacks(timerDone);
        am.cancel(wakeUp);
        if (timer.mode() != ClockTimer.Mode.COUNTDOWN || !timer.isRunning()) return;

        long remaining = timer.remaining(uptime());
        handler.postDelayed(timerDone, remaining);
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, uptime() + remaining, wakeUp);
        } else {
            am.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, uptime() + remaining, wakeUp);
        }
    }

    private void onTimerDone() {
        if (ringing || !timer.isDone(uptime())) return;
        closeMenu();
        ringing = true;
        view.setRinging(true);
        alarm.start();
        showTimerNotification();
        handler.postDelayed(endRinging, RING_TIMEOUT);
    }

    private void silence() {
        getSystemService(NotificationManager.class).cancel(NOTIFICATION_TIMER);
        endRinging();
    }

    /** Also called after a timeout; the notification then stays, so the user still learns of it. */
    private void endRinging() {
        handler.removeCallbacks(endRinging);
        if (!ringing) return;
        ringing = false;
        alarm.stop();
        view.setRinging(false);
        timer.stop();
        onTimerChanged();
    }

    /** The clock is hidden on the lock screen, so the timer can be silenced from here, too. */
    private void showTimerNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_TIMER, "Timer abgelaufen", NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
        nm.notify(NOTIFICATION_TIMER, new Notification.Builder(this, CHANNEL_TIMER)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle("Timer abgelaufen")
                .setContentText("Antippen zum Ausschalten")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setContentIntent(serviceIntent(ACTION_SILENCE))
                .setDeleteIntent(serviceIntent(ACTION_SILENCE))
                .setAutoCancel(true)
                .build());
    }

    private long uptime() {
        return SystemClock.elapsedRealtime();
    }

    private int bootCount() {
        return Settings.Global.getInt(getContentResolver(), Settings.Global.BOOT_COUNT, 0);
    }

    // ---- Window

    private int currentSize() {
        int size = collapsed ? COLLAPSED_DP : SIZES_DP[sizeIndex];
        return dp(menuOpen ? Math.max(size, MENU_DP) : size);
    }

    /** The user let go of the clock: this is its new place. */
    private void dropHere() {
        setAnchorToWindow();
        placeWindow();
        // A docked badge belongs to the edge, so it also expands from there.
        setAnchorToWindow();
        applyLayout();
    }

    private void setAnchorToWindow() {
        Point area = usableArea();
        anchorX = (lp.x + lp.width / 2f) / area.x;
        anchorY = (lp.y + lp.height / 2f) / area.y;
    }

    private void applyLayout() {
        placeWindow();
        wm.updateViewLayout(view, lp);
        prefs.edit()
                .putInt("size", sizeIndex)
                .putBoolean("collapsed", collapsed)
                .putFloat("anchorX", anchorX)
                .putFloat("anchorY", anchorY)
                .apply();
    }

    /** Fully visible around the anchor; collapsed, docked to the nearer side edge. */
    private void placeWindow() {
        Point area = usableArea();
        int size = currentSize();
        lp.width = lp.height = size;
        int maxX = Math.max(0, area.x - size);
        int maxY = Math.max(0, area.y - size);
        if (collapsed && !menuOpen) {
            lp.x = anchorX > 0.5f ? maxX : 0;
        } else {
            lp.x = clamp(Math.round(anchorX * area.x - size / 2f), maxX);
        }
        lp.y = clamp(Math.round(anchorY * area.y - size / 2f), maxY);
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(value, max));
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
        if (view != null) applyLayout();
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    @Override
    public void onDestroy() {
        if (view != null) {
            silence();
            timer.stop();
            onTimerChanged();
            handler.removeCallbacksAndMessages(null);
            status.stop();
            wm.removeView(view);
            view = null;
        }
        super.onDestroy();
    }
}
