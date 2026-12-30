package de.drmanima.jarvisclock;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.SearchManager;
import android.app.Service;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.util.DisplayMetrics;
import android.util.Log;
import android.util.Pair;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.Toast;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Foreground service that keeps the floating clock on top of other apps and runs its timer. */
public class ClockService extends Service {

    public static final String ACTION_STOP = "de.drmanima.jarvisclock.STOP";
    static final String ACTION_TIMER_DONE = "de.drmanima.jarvisclock.TIMER_DONE";
    static final String ACTION_SILENCE = "de.drmanima.jarvisclock.SILENCE";
    static final String ACTION_LISTEN = "de.drmanima.jarvisclock.LISTEN";
    static final String ACTION_STOP_LISTENING = "de.drmanima.jarvisclock.STOP_LISTENING";
    static final String ACTION_REMIND = "de.drmanima.jarvisclock.REMIND";

    static final String ACTION_SPEAK_REMINDER = "de.drmanima.jarvisclock.SPEAK_REMINDER";
    static final String EXTRA_TEXT = "text";

    static final String PREFS = "clock";
    static final String PREF_SPEAK_TIMER = "speakTimer";
    static final String PREF_SPEAK_EVENTS = "speakEvents";
    static final String PREF_WAKE_WORD = "wakeWord";

    /** Before Android 10, waiting for the name would block the microphone for all other apps. */
    static final int WAKE_WORD_SDK = 29;

    /** Whether the clock is on the screen. */
    static boolean running;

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
    /** More app icons do not fit into the menu. */
    private static final int MAX_CHOICES = 10;
    /** With more, the names in the menu would overlap. */
    private static final int MAX_PEOPLE = 8;
    private static final long RING_TIMEOUT = 60_000;
    /** How long the user can stop a call after having heard or read who is going to be called. */
    private static final long OBJECT_AFTER_HEARING = 1_500, OBJECT_AFTER_READING = 4_000;
    /** The call starts at the latest after this, even if the speech engine hangs. */
    private static final long CALL_TIMEOUT = 8_000;
    /** By then, the music that was paused for listening is back. */
    private static final long MUSIC_IS_BACK = 500;
    /** Captures what to play and maybe the app. */
    private static final Pattern ON_APP = Pattern.compile("^(.*) (?:auf|mit|bei|über|in) (.+)$");
    /** By then, {@link ListenActivity} has made way for the app behind it. */
    private static final long SCREEN_IS_BACK = 500;
    /** Most apps have changed the screen by then. */
    private static final long SCREEN_HAS_REACTED = 1_000;
    /** How long before an appointment it is announced, and how late that may still happen. */
    static final long REMIND_BEFORE = 10 * MINUTE;
    private static final long DAY = 24 * 60 * MINUTE;
    /** How long the alarm app gets to set an alarm. */
    private static final long ALARM_IS_SET = 3_000;
    private static final Pattern ALL_REMINDERS = Pattern.compile(
            "(?:^| )alle (?:meine )?erinnerungen", Pattern.CASE_INSENSITIVE);
    private static final Pattern LAST_REMINDER = Pattern.compile(
            "(?:^| )(?:letzte|neueste|neuste) erinnerung", Pattern.CASE_INSENSITIVE);
    private static final long REMIND_GRACE = 2 * MINUTE;

    /** What anyone nearby could say, but only the owner of the phone should. */
    private static final Set<VoiceCommand.Type> PRIVATE = EnumSet.of(
            VoiceCommand.Type.OPEN, VoiceCommand.Type.AGENDA, VoiceCommand.Type.ASK_AI,
            VoiceCommand.Type.AI_NEWS, VoiceCommand.Type.CALL, VoiceCommand.Type.MUSIC_SEARCH,
            VoiceCommand.Type.TAP, VoiceCommand.Type.SHOW_NUMBERS, VoiceCommand.Type.TAP_NUMBER,
            VoiceCommand.Type.SCROLL_DOWN, VoiceCommand.Type.SCROLL_UP, VoiceCommand.Type.BACK,
            VoiceCommand.Type.REMINDERS, VoiceCommand.Type.FORGET, VoiceCommand.Type.ALARMS);
    /** The numbers come back after these, until the user is done. */
    private static final Set<VoiceCommand.Type> ON_SCREEN = EnumSet.of(
            VoiceCommand.Type.TAP, VoiceCommand.Type.TAP_NUMBER, VoiceCommand.Type.SCROLL_DOWN,
            VoiceCommand.Type.SCROLL_UP, VoiceCommand.Type.BACK);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable closeMenu = this::closeMenu;
    private final Runnable timerDone = this::onTimerDone;
    private final Runnable endRinging = this::endRinging;

    private final ClockTimer timer = new ClockTimer();

    private WindowManager wm;
    private JarvisClockView view;
    private WindowManager.LayoutParams lp;
    private SharedPreferences prefs;
    private StatusMonitor status;
    private TimerAlarm alarm;
    private Torch torch;
    private Speaker speaker;
    private Ear ear;
    private WakeWordListener wakeWord;
    /** The user wants the clock to wait for its name, and Android allows it. */
    private boolean mayWaitForName;
    private int sizeIndex;
    private boolean collapsed;
    /** The items on show, or null while the clock shows the time. */
    private List<MenuItem> menu;
    private boolean ringing;
    /** Has been announced and starts soon, unless the user objects. */
    private Runnable pendingCall;
    /** What has a number on the screen, or null. */
    private List<ScreenControl.Target> numbered;
    /** The user has asked for numbers and is not done yet. */
    private boolean keepNumbers;
    /** How often in a row the user could not be understood while there were numbers. */
    private int misunderstood;
    /** What the clock is currently doing with the screen; anything older has been cancelled. */
    private Object screenJob;
    /** Wall-clock time of the planned wake-up for an appointment, or 0. */
    private long reminderAt;
    /** Start of the last appointment that was announced. */
    private long announcedUntil;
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
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        running = true;
        Reminders.plan(this);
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
            // Also announces an appointment, if ACTION_REMIND has just woken the phone for it.
            status.refresh();
        }
        if (ACTION_TIMER_DONE.equals(action)) onTimerDone();
        if (ACTION_SILENCE.equals(action)) silence();
        if (ACTION_LISTEN.equals(action)) listen(false);
        if (ACTION_STOP_LISTENING.equals(action)) stopListening();
        if (ACTION_SPEAK_REMINDER.equals(action) && maySpeakUnasked()) {
            speak(intent.getStringExtra(EXTRA_TEXT), AudioAttributes.USAGE_MEDIA, null);
        }
        updateWakeWord();
        return START_STICKY;
    }

    private void startInForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Schwebende Uhr", NotificationManager.IMPORTANCE_MIN));

        int type = Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE : 0;
        boolean hadMicrophone = mayWaitForName;
        mayWaitForName = Build.VERSION.SDK_INT >= WAKE_WORD_SDK
                && prefs.getBoolean(PREF_WAKE_WORD, false)
                && isAllowed(Manifest.permission.RECORD_AUDIO);
        if (mayWaitForName) {
            try {
                showNotification(notification("Hört auf „Hey Jarvis“"),
                        type | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
                return;
            } catch (SecurityException e) {
                // Android refuses it in the background, but does not take back what it has granted.
                if (hadMicrophone) return;
                // Restarted by the system. It works again once the user opens the app.
                Log.w("JarvisClock", "No microphone in the background", e);
                mayWaitForName = false;
            }
        }
        showNotification(notification("Jarvis Uhr aktiv"), type);
    }

    private Notification notification(String title) {
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText("Antippen zum Beenden")
                .setContentIntent(serviceIntent(ACTION_STOP))
                .setOngoing(true)
                .build();
    }

    /** @param type what the service needs from Android while it runs */
    void showNotification(Notification notification, int type) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION, notification, type);
        } else {
            startForeground(NOTIFICATION, notification);
        }
    }

    private boolean isAllowed(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private PendingIntent serviceIntent(String action) {
        return PendingIntent.getService(this, 1,
                new Intent(this, ClockService.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
    }

    @SuppressLint("ClickableViewAccessibility")
    private void showOverlay() {
        wm = getSystemService(WindowManager.class);
        sizeIndex = prefs.getInt("size", 1);
        collapsed = prefs.getBoolean("collapsed", false);
        timer.load(prefs, bootCount());
        alarm = new TimerAlarm(this);
        torch = new Torch(this);
        speaker = new Speaker(this);
        ear = new Ear(this);
        wakeWord = new WakeWordListener(this, this::onNameHeard);
        status = new StatusMonitor(this, this::onStatusChanged);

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
        torch.start(handler);
        scheduleTimerEnd();
    }

    /**
     * Drag moves the clock, a tap collapses or expands it, a double tap changes the size and a
     * long press opens the menu.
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
        /** The last tap left its menu open, so a quick second one means the same item again. */
        private boolean repeats;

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
            tapUsed = ringing || menu != null || speaker.isSpeaking() || ear.isListening()
                    || pendingCall != null || numbered != null || keepNumbers;
            repeats = false;
            if (cancelCall()) {
                toast("Anruf abgebrochen");
            } else if (ringing) {
                silence();
            } else if (menu != null) {
                List<MenuItem> before = menu;
                tapMenu(e.getX(), e.getY());
                repeats = menu == before;
            } else {
                removeNumbers();
                speaker.stop();
                stopListening();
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
        public boolean onDoubleTapEvent(MotionEvent e) {
            // The second of two quick taps arrives only here, not as a single tap.
            if (repeats && menu != null && !moved && e.getActionMasked() == MotionEvent.ACTION_UP) {
                tapMenu(e.getX(), e.getY());
            }
            return true;
        }

        @Override
        public void onLongPress(MotionEvent e) {
            if (view == null || moved) return;
            if (cancelCall()) {
                toast("Anruf abgebrochen");
                return;
            }
            if (ringing || menu != null || ear.isListening()) return;
            removeNumbers();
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

    // ---- Menu

    /** While the timer runs, its controls come first; the quick menu is one tap further. */
    private void openMenu() {
        if (timer.isActive()) {
            showTimerMenu();
        } else {
            showQuickMenu();
        }
    }

    private void showQuickMenu() {
        List<MenuItem> items = new ArrayList<>();
        items.add(new MenuItem("SPRECHEN", this::openMicrophoneScreen));
        items.add(new MenuItem("TIMER", this::showTimerMenu).active(timer.isActive()).keepOpen());
        items.add(new MenuItem("ANSAGE", this::announceStatus));
        items.add(new MenuItem("LAUTER", () -> changeVolume(AudioManager.ADJUST_RAISE)).keepOpen());
        items.add(new MenuItem("LEISER", () -> changeVolume(AudioManager.ADJUST_LOWER)).keepOpen());
        if (torch.isAvailable()) {
            items.add(new MenuItem(torch.isOn() ? "LICHT\nAUS" : "LICHT\nAN", () -> {
                if (!torch.toggle()) toast("Licht gerade nicht verfügbar");
            }).active(torch.isOn()));
        }
        List<FavoriteApps.App> apps = FavoriteApps.picked(this);
        for (FavoriteApps.App app : apps) items.add(appItem(app));
        if (apps.isEmpty()) {
            items.add(new MenuItem("APPS\nWÄHLEN", () -> launch(new Intent(this, MainActivity.class)
                    .putExtra(MainActivity.EXTRA_PICK_APPS, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP))));
        }
        showMenu(items);
    }

    private MenuItem appItem(FavoriteApps.App app) {
        return new MenuItem(app.label, app.icon(this), () -> launch(app.launchIntent()));
    }

    private void showTimerMenu() {
        List<MenuItem> items = new ArrayList<>();
        if (!timer.isActive()) {
            for (int minutes : PRESET_MINUTES) {
                items.add(timerItem(minutes + "\nMIN",
                        () -> timer.startCountdown(minutes * MINUTE, uptime())));
            }
            items.add(timerItem("STOPP\nUHR", () -> timer.startStopwatch(uptime())));
        } else {
            if (timer.mode() == ClockTimer.Mode.COUNTDOWN) {
                items.add(timerItem("+1\nMIN", () -> timer.extend(MINUTE)));
            } else {
                items.add(timerItem("NEU", () -> timer.startStopwatch(uptime())));
            }
            items.add(timerItem(timer.isRunning() ? "PAUSE" : "WEITER",
                    () -> timer.togglePause(uptime())));
            items.add(timerItem("ENDE", timer::stop));
            items.add(new MenuItem("MENÜ", this::showQuickMenu).keepOpen());
        }
        showMenu(items);
    }

    private MenuItem timerItem(String label, Runnable action) {
        return new MenuItem(label, () -> {
            action.run();
            onTimerChanged();
        });
    }

    private void showMenu(List<MenuItem> items) {
        menu = items;
        view.setMenu(items);
        applyLayout();
        restartMenuTimeout();
    }

    private void restartMenuTimeout() {
        handler.removeCallbacks(closeMenu);
        handler.postDelayed(closeMenu, MENU_TIMEOUT);
    }

    private void closeMenu() {
        handler.removeCallbacks(closeMenu);
        if (menu == null) return;
        menu = null;
        view.setMenu(null);
        applyLayout();
    }

    private void tapMenu(float x, float y) {
        int index = view.menuItemAt(x, y);
        if (index == JarvisClockView.CLOSE) {
            closeMenu();
            return;
        }
        MenuItem item = menu.get(index);
        if (item.keepsOpen) {
            restartMenuTimeout();
        } else {
            closeMenu();
        }
        item.action.run();
    }

    private void changeVolume(int direction) {
        getSystemService(AudioManager.class).adjustStreamVolume(
                AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
    }

    private boolean launch(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w("JarvisClock", "Cannot open " + intent, e);
            toast("App lässt sich nicht öffnen");
            return false;
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, text.length() > 40 ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
    }

    // ---- Timer

    private void onTimerChanged() {
        timer.save(prefs, bootCount());
        scheduleTimerEnd();
        view.invalidate();
    }

    /** The handler is precise while the phone is awake, the alarm wakes it up if it sleeps. */
    private void scheduleTimerEnd() {
        handler.removeCallbacks(timerDone);
        if (timer.mode() != ClockTimer.Mode.COUNTDOWN || !timer.isRunning()) {
            wakeUpAt(AlarmManager.ELAPSED_REALTIME_WAKEUP, 0, ACTION_TIMER_DONE);
            return;
        }
        long remaining = timer.remaining(uptime());
        handler.postDelayed(timerDone, remaining);
        wakeUpAt(AlarmManager.ELAPSED_REALTIME_WAKEUP, uptime() + remaining, ACTION_TIMER_DONE);
    }

    /** Has the system start this service with the action at that time; 0 cancels it. */
    private void wakeUpAt(int clock, long at, String action) {
        AlarmManager am = getSystemService(AlarmManager.class);
        PendingIntent wakeUp = PendingIntent.getBroadcast(this, 2,
                new Intent(this, WakeReceiver.class).setAction(action), PendingIntent.FLAG_IMMUTABLE);
        if (at == 0) {
            am.cancel(wakeUp);
        } else if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(clock, at, wakeUp);
        } else {
            am.setAndAllowWhileIdle(clock, at, wakeUp);
        }
    }

    private void onTimerDone() {
        if (ringing || !timer.isDone(uptime())) return;
        closeMenu();
        removeNumbers();
        stopListening();
        ringing = true;
        view.setRinging(true);
        alarm.start();
        showTimerNotification();
        handler.postDelayed(endRinging, RING_TIMEOUT);
        updateWakeWord();
        if (prefs.getBoolean(PREF_SPEAK_TIMER, true)) {
            speak(Announcements.timerDone(timer.total()), AudioAttributes.USAGE_ALARM, null);
        }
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
        speaker.stop();
        alarm.stop();
        view.setRinging(false);
        timer.stop();
        onTimerChanged();
        updateWakeWord();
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

    // ---- Speech

    private void announceStatus() {
        if (isMuted()) {
            toast("Medienlautstärke ist auf 0");
            return;
        }
        speak(Announcements.status(System.currentTimeMillis(), uptime(), timer, status),
                AudioAttributes.USAGE_MEDIA, "Keine deutsche Sprachausgabe gefunden");
    }

    private boolean isMuted() {
        return getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_MUSIC) == 0;
    }

    /** Answers a voice command, in writing if the phone cannot speak. */
    private void say(String text) {
        if (isMuted()) {
            toast(text);
        } else {
            speak(text, AudioAttributes.USAGE_MEDIA, text);
        }
    }

    /** @param onFailure what to tell the user if it does not work, or null to keep quiet about it */
    private void speak(String text, int usage, String onFailure) {
        speak(text, usage, onFailure, failed -> { });
    }

    /** @param then also called if the announcement fails or is stopped */
    private void speak(String text, int usage, String onFailure, Consumer<Boolean> then) {
        speaker.speak(text, usage, new Speaker.Listener() {
            @Override
            public void onStart() {
                alarm.setQuiet(true);
                view.setSpeaking(true);
            }

            @Override
            public void onEnd(boolean failed) {
                alarm.setQuiet(false);
                view.setSpeaking(false);
                if (failed && onFailure != null) toast(onFailure);
                then.accept(failed);
            }
        });
    }

    private void onStatusChanged() {
        if (view == null) return;
        view.invalidate();
        remindOfAppointments();
        updateWakeWord();
    }

    /** Announces appointments that are due and plans to wake up for the one after them. */
    private void remindOfAppointments() {
        long now = System.currentTimeMillis();
        long next = 0;
        List<StatusMonitor.Event> due = new ArrayList<>();
        if (prefs.getBoolean(PREF_SPEAK_EVENTS, false)) {
            for (StatusMonitor.Event event : status.events) {
                long at = event.begin - REMIND_BEFORE;
                if (at > now) {
                    next = at;
                    break;
                }
                if (at > now - REMIND_GRACE && event.begin > announcedUntil) due.add(event);
            }
        }
        if (next != reminderAt) {
            reminderAt = next;
            wakeUpAt(AlarmManager.RTC_WAKEUP, next, ACTION_REMIND);
        }
        if (due.isEmpty()) return;
        announcedUntil = due.get(due.size() - 1).begin;
        if (maySpeakUnasked()) {
            speak(Announcements.reminder(now, due), AudioAttributes.USAGE_MEDIA, null);
        }
    }

    /** Not while the phone is muted, in a call, or already making itself heard. */
    private boolean maySpeakUnasked() {
        AudioManager audio = getSystemService(AudioManager.class);
        return audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL
                && audio.getMode() == AudioManager.MODE_NORMAL
                && !ringing && !ear.isListening();
    }

    // ---- Voice commands

    /** Waits for "Hey Jarvis", but only when it is worth the battery and nothing else listens. */
    private void updateWakeWord() {
        boolean awake = getSystemService(PowerManager.class).isInteractive() || status.charging;
        if (mayWaitForName && awake && !ringing && !ear.isListening()) {
            wakeWord.start();
        } else {
            wakeWord.stop();
        }
    }

    private void onNameHeard() {
        if (getSystemService(AudioManager.class).getMode() != AudioManager.MODE_NORMAL) {
            // In a call, the user is talking to someone else.
            updateWakeWord();
            return;
        }
        beep();
        listen(true);
    }

    private void beep() {
        try {
            ToneGenerator tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 200);
            handler.postDelayed(tone::release, 500);
        } catch (RuntimeException e) {
            // The clock also shows that it is listening.
            Log.w("JarvisClock", "Cannot beep", e);
        }
    }

    private void openMicrophoneScreen() {
        launch(new Intent(this, ListenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** @param byName without {@link ListenActivity} in front, which comes to help if necessary */
    private void listen(boolean byName) {
        if (ringing) {
            ListenActivity.close();
            return;
        }
        screenJob = null;
        cancelCall();
        closeMenu();
        speaker.stop();
        wakeWord.stop();
        ear.listen(new Ear.Listener() {
            @Override
            public void onReady() {
                view.setListening(true);
            }

            @Override
            public void onHeard(List<String> guesses) {
                stopListening();
                obey(guesses);
            }

            @Override
            public void onFailed(String reason, boolean denied) {
                stopListening();
                if (denied && byName) {
                    openMicrophoneScreen();
                } else {
                    removeNumbers();
                    toast(reason);
                }
            }
        });
    }

    private void stopListening() {
        ear.stop();
        view.setListening(false);
        ListenActivity.close();
        updateWakeWord();
    }

    private void obey(List<String> guesses) {
        VoiceCommand command = numbered == null ? VoiceCommand.parse(guesses)
                : VoiceCommand.parse(guesses, numbered.size());
        if (command == null) {
            toast("Das kenne ich nicht: „" + guesses.get(0) + "“");
            askAgain();
            return;
        }
        List<ScreenControl.Target> choices = numbered;
        if (ON_SCREEN.contains(command.type)) {
            hideNumbers();
        } else {
            removeNumbers();
        }
        if (PRIVATE.contains(command.type) && getSystemService(KeyguardManager.class).isDeviceLocked()) {
            removeNumbers();
            say("Entsperre dafür zuerst dein Handy.");
            return;
        }
        switch (command.type) {
            case OPEN:
                openApp(command.names);
                break;
            case TIMER:
                startTimer(command.duration);
                break;
            case TIMER_STOP:
                say(timer.isActive() ? "Timer beendet." : "Es läuft kein Timer.");
                timer.stop();
                onTimerChanged();
                break;
            case LIGHT_ON:
                switchLight(true);
                break;
            case LIGHT_OFF:
                switchLight(false);
                break;
            case LOUDER:
                changeVolume(AudioManager.ADJUST_RAISE);
                break;
            case QUIETER:
                changeVolume(AudioManager.ADJUST_LOWER);
                break;
            case TIME:
                say(Announcements.time(System.currentTimeMillis()));
                break;
            case AGENDA:
                say(isAllowed(Manifest.permission.READ_CALENDAR)
                        ? Announcements.agenda(System.currentTimeMillis(), status.events)
                        : "Ich darf deinen Kalender noch nicht lesen. Erlaube das in der App.");
                break;
            case REMIND:
                remind(command.names);
                break;
            case REMINDERS:
                say(Announcements.reminders(System.currentTimeMillis(), Reminders.all(this)));
                break;
            case FORGET:
                forget(command.names);
                break;
            case ALARM:
                setAlarm(command.names);
                break;
            case ALARMS:
                launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                break;
            case ALARM_TIME:
                AlarmManager.AlarmClockInfo next = getSystemService(AlarmManager.class).getNextAlarmClock();
                say(next == null ? "Es ist kein Wecker gestellt." : "Der Wecker klingelt "
                        + Announcements.when(System.currentTimeMillis(), next.getTriggerTime()) + ".");
                break;
            case ASK_AI:
                askAi(command.ai, command.question);
                break;
            case AI_NEWS:
                say(aiNews(command.ai));
                break;
            case CALL:
                call(command.names);
                break;
            case MUSIC_PLAY:
                pressMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY);
                break;
            case MUSIC_PAUSE:
                pressMediaKey(KeyEvent.KEYCODE_MEDIA_PAUSE);
                break;
            case MUSIC_NEXT:
                pressMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT);
                break;
            case MUSIC_PREVIOUS:
                pressMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                break;
            case MUSIC_SEARCH:
                playMusic(command.names.get(0));
                break;
            case TAP:
                tapOn(command.names);
                break;
            case SHOW_NUMBERS:
                keepNumbers = true;
                numberEverything(SCREEN_IS_BACK);
                break;
            case TAP_NUMBER:
                tapNumber(command.number, choices);
                break;
            case HIDE_NUMBERS:
                // They are already gone.
                break;
            case SCROLL_DOWN:
            case SCROLL_UP:
                boolean down = command.type == VoiceCommand.Type.SCROLL_DOWN;
                Rect clock = clockOnScreen();
                onScreen(SCREEN_IS_BACK, screen -> {
                    screen.scroll(down, clock);
                    return null;
                }, done -> goOn());
                break;
            case BACK:
                onScreen(SCREEN_IS_BACK, screen -> {
                    screen.goBack();
                    return null;
                }, done -> goOn());
                break;
        }
    }

    // ---- Screen

    /**
     * Has something done to the screen in the background, as the app in front has to answer.
     *
     * @param then gets the result, unless something else has happened in the meantime
     */
    private <T> void onScreen(long delay, Function<ScreenControl, T> what, Consumer<T> then) {
        ScreenControl screen = ScreenControl.get();
        if (screen == null) {
            removeNumbers();
            say("Ich darf den Bildschirm noch nicht bedienen. Erlaube das in der App.");
            return;
        }
        Object job = screenJob = new Object();
        handler.postDelayed(() -> {
            if (screenJob != job) return;
            new Thread(() -> {
                T result = what.apply(screen);
                handler.post(() -> {
                    if (screenJob == job) then.accept(result);
                });
            }, "screen").start();
        }, delay);
    }

    private void tapOn(List<String> names) {
        onScreen(SCREEN_IS_BACK, screen -> {
            List<ScreenControl.Target> all = screen.targets();
            List<ScreenControl.Target> found = ScreenControl.named(names, all, true);
            boolean sure = found.size() == 1;
            if (found.isEmpty()) found = ScreenControl.named(names, all, false);
            return new Pair<>(sure, found);
        }, result -> {
            if (result.first) {
                tap(result.second.get(0));
            } else if (result.second.isEmpty()) {
                removeNumbers();
                say("Ich finde hier kein „" + names.get(0)
                        + "“. Sag „Zeig Nummern“, dann kannst du es auswählen.");
            } else {
                showNumbers(result.second);
                ask("Welches meinst du? Sag die Nummer.");
            }
        });
    }

    private void tapNumber(int number, List<ScreenControl.Target> choices) {
        if (number > choices.size()) {
            toast("Die Nummer " + number + " gibt es hier nicht");
            showNumbers(choices);
            askAgain();
        } else {
            tap(choices.get(number - 1));
        }
    }

    private void tap(ScreenControl.Target target) {
        onScreen(0, screen -> screen.tap(target), done -> {
            if (!done) toast("Der Bildschirm hat sich geändert");
            goOn();
        });
    }

    /** The user can choose the next number, if there have been numbers before. */
    private void goOn() {
        if (keepNumbers) numberEverything(SCREEN_HAS_REACTED);
    }

    private void numberEverything(long delay) {
        onScreen(delay, ScreenControl::targets, targets -> {
            if (targets.isEmpty()) {
                removeNumbers();
                say("Ich finde hier nichts zum Antippen.");
                return;
            }
            misunderstood = 0;
            showNumbers(targets);
            listen(true);
        });
    }

    private void showNumbers(List<ScreenControl.Target> targets) {
        ScreenControl screen = ScreenControl.get();
        if (screen == null) return;
        numbered = targets;
        screen.showNumbers(targets);
    }

    /** Until the screen has changed. */
    private void hideNumbers() {
        numbered = null;
        if (ScreenControl.get() != null) ScreenControl.get().hideNumbers();
    }

    /** Also cancels whatever the clock is doing with the screen. */
    private void removeNumbers() {
        screenJob = null;
        keepNumbers = false;
        misunderstood = 0;
        hideNumbers();
    }

    /** Listens as soon as the clock is silent, so that it does not hear itself. */
    private void ask(String question) {
        if (isMuted()) {
            toast(question);
            listen(true);
            return;
        }
        Object job = screenJob = new Object();
        speak(question, AudioAttributes.USAGE_MEDIA, question, failed -> {
            if (screenJob == job) listen(true);
        });
    }

    /** One more try, but not an endless one: it might be the television that speaks. */
    private void askAgain() {
        if (numbered == null) return;
        if (++misunderstood > 1) {
            removeNumbers();
        } else {
            listen(true);
        }
    }

    private Rect clockOnScreen() {
        int[] corner = new int[2];
        view.getLocationOnScreen(corner);
        return new Rect(corner[0], corner[1], corner[0] + view.getWidth(), corner[1] + view.getHeight());
    }

    // ---- Calls

    private void call(List<String> names) {
        String number = PhoneBook.spokenNumber(names.get(0));
        if (number != null) {
            // A wrong digit is easily overheard, so the user has to look at it and start the call.
            launch(callIntent(Intent.ACTION_DIAL, number));
            return;
        }
        if (!isAllowed(Manifest.permission.READ_CONTACTS)) {
            say("Ich darf deine Kontakte noch nicht lesen. Erlaube das in der App.");
            return;
        }
        // Reading all contacts takes a moment.
        new Thread(() -> {
            PhoneBook.Result found = PhoneBook.find(names, PhoneBook.read(this));
            handler.post(() -> {
                if (view != null) callFound(found, names.get(0));
            });
        }).start();
    }

    private void callFound(PhoneBook.Result found, String name) {
        List<PhoneBook.Contact> people = found.contacts;
        if (people.isEmpty()) {
            say("Ich finde " + name + " nicht in deinen Kontakten.");
        } else if (people.size() > MAX_PEOPLE) {
            say("Da passen zu viele. Sag bitte auch den Nachnamen.");
        } else if (people.size() == 1 && found.sure) {
            PhoneBook.Contact person = people.get(0);
            List<PhoneBook.Number> numbers = person.numbers(found.line);
            if (numbers.size() == 1) {
                announceCall(person.name, numbers.get(0).number);
            } else {
                chooseNumber(person, numbers);
            }
        } else {
            List<MenuItem> items = new ArrayList<>();
            for (PhoneBook.Contact person : people) {
                items.add(new MenuItem(twoLines(person.name), () -> {
                    List<PhoneBook.Number> numbers = person.numbers(found.line);
                    if (numbers.size() == 1) {
                        startCall(numbers.get(0).number);
                    } else {
                        chooseNumber(person, numbers);
                    }
                }));
            }
            showMenu(items);
            say(people.size() > 1 ? "Wen meinst du?"
                    : "Meinst du " + people.get(0).name + "? Dann tippe auf den Namen.");
        }
    }

    private void chooseNumber(PhoneBook.Contact person, List<PhoneBook.Number> numbers) {
        List<MenuItem> items = new ArrayList<>();
        for (PhoneBook.Number n : numbers.subList(0, Math.min(numbers.size(), MAX_PEOPLE))) {
            items.add(new MenuItem(cut(n.kind(getResources())) + "\n…" + n.lastDigits(),
                    () -> startCall(n.number)));
        }
        showMenu(items);
        say("Welche Nummer von " + person.name + "?");
    }

    private static String twoLines(String name) {
        int space = name.indexOf(' ');
        return space < 0 ? cut(name) : cut(name.substring(0, space)) + "\n" + cut(name.substring(space + 1));
    }

    private static String cut(String text) {
        return text.length() > 9 ? text.substring(0, 8) + "…" : text;
    }

    /** The name may have been misheard, so the user can still stop the call. */
    private void announceCall(String name, String number) {
        Runnable call = () -> startCall(number);
        pendingCall = call;
        String text = "Ich rufe " + name + " an.";
        String written = text + " Antippen = abbrechen";
        if (isMuted()) {
            toast(written);
            handler.postDelayed(call, OBJECT_AFTER_READING);
            return;
        }
        handler.postDelayed(call, CALL_TIMEOUT);
        speak(text, AudioAttributes.USAGE_MEDIA, written, failed -> {
            if (pendingCall != call) return;
            handler.removeCallbacks(call);
            handler.postDelayed(call, failed ? OBJECT_AFTER_READING : OBJECT_AFTER_HEARING);
        });
    }

    /** @return whether there was a call to cancel */
    private boolean cancelCall() {
        if (pendingCall == null) return false;
        handler.removeCallbacks(pendingCall);
        pendingCall = null;
        speaker.stop();
        return true;
    }

    private void startCall(String number) {
        cancelCall();
        launch(callIntent(isAllowed(Manifest.permission.CALL_PHONE)
                ? Intent.ACTION_CALL : Intent.ACTION_DIAL, number));
    }

    private static Intent callIntent(String action, String number) {
        return new Intent(action, Uri.fromParts("tel", number, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    // ---- Music

    /** Like the button of a headset, this reaches the app that plays or has played last. */
    private void pressMediaKey(int key) {
        handler.postDelayed(() -> {
            AudioManager audio = getSystemService(AudioManager.class);
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
        }, MUSIC_IS_BACK);
    }

    private void playMusic(String wish) {
        Intent play = new Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PackageManager pm = getPackageManager();
        List<ApplicationInfo> players = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(play, PackageManager.MATCH_DEFAULT_ONLY)) {
            players.add(r.activityInfo.applicationInfo);
        }
        if (players.isEmpty()) {
            say("Ich finde keine App, die Musik auf Zuruf spielt.");
            return;
        }
        String query = wish;
        Matcher m = ON_APP.matcher(wish);
        if (m.matches()) {
            // Not in "Ein Hoch auf uns", as there is no such app.
            List<ApplicationInfo> named = NameFinder.find(Collections.singletonList(m.group(2)), players,
                    app -> app.loadLabel(pm).toString(), app -> "");
            if (!named.isEmpty()) {
                play.setPackage(named.get(0).packageName);
                query = m.group(1);
            }
        }
        for (ApplicationInfo app : players) {
            if (!app.loadLabel(pm).toString().equalsIgnoreCase(wish)) continue;
            play.setPackage(app.packageName);
            query = "";
        }
        // Without a query, the app plays whatever it likes.
        launch(play.putExtra(SearchManager.QUERY, query.equals("musik") ? "" : query));
    }

    // ---- AIs

    /** Opens the AI's app with the question; the user only has to send it. */
    private void askAi(Ai ai, String question) {
        Intent app = getPackageManager().getLaunchIntentForPackage(ai.packageName);
        if (app == null) {
            say("Ich finde die App von " + ai.label + " nicht auf deinem Handy.");
            return;
        }
        Intent share = new Intent(Intent.ACTION_SEND)
                .setPackage(ai.packageName)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, question)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (question.isEmpty()) {
            launch(app);
        } else if (share.resolveActivity(getPackageManager()) != null) {
            launch(share);
        } else {
            getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("Frage", question));
            launch(app);
            toast("Frage kopiert: lange ins Textfeld tippen und einfügen");
        }
    }

    private String aiNews(Ai only) {
        if (!AiNotifications.isAllowed(this)) {
            return "Ich darf deine Mitteilungen noch nicht lesen. Erlaube das in der App.";
        }
        List<AiNotifications.Message> messages = AiNotifications.current(only);
        if (messages == null) {
            // Android sometimes forgets to connect it, for example after an update.
            NotificationListenerService.requestRebind(new ComponentName(this, AiNotifications.class));
            return "Ich komme gerade nicht an deine Mitteilungen. Versuch es gleich noch einmal.";
        }
        return Announcements.aiNews(System.currentTimeMillis(), only, messages);
    }

    private void startTimer(long duration) {
        if (duration == 0) {
            say("Wie lange? Sag zum Beispiel: Timer 10 Minuten.");
            return;
        }
        timer.startCountdown(duration, uptime());
        onTimerChanged();
        say(Announcements.timerStarted(duration));
    }

    /** @param guesses whole sentences, of which only some may have a time */
    private void remind(List<String> guesses) {
        long now = System.currentTimeMillis();
        boolean over = false;
        for (String guess : guesses) {
            TimeWords time = TimeWords.ofReminder(guess, localTime(now));
            if (time.repeats) {
                say("Regelmäßig erinnern kann ich noch nicht, nur an einem bestimmten Tag.");
                return;
            }
            if (time.at == null) continue;
            long at = time.millis(now);
            if (at <= now) {
                over = true;
                continue;
            }
            String text = Reminders.textOf(time.rest);
            Reminders.add(this, at, text);
            say("Okay, ich erinnere dich " + Announcements.when(now, at)
                    + (text.isEmpty() ? "." : ": " + text + ".")
                    + (getSystemService(NotificationManager.class).areNotificationsEnabled() ? ""
                            : " Erlaube der Uhr aber bitte noch Mitteilungen."));
            return;
        }
        say(over ? "Das ist schon vorbei."
                : "Sag bitte auch, wann. Zum Beispiel: Erinnere mich um 15 Uhr an den Einkauf.");
    }

    private static LocalDateTime localTime(long at) {
        return Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime();
    }

    /** @param guesses whole sentences */
    private void forget(List<String> guesses) {
        List<Reminders.Reminder> all = Reminders.all(this);
        if (all.isEmpty()) {
            say("Du hast keine Erinnerungen.");
            return;
        }
        if (ALL_REMINDERS.matcher(guesses.get(0)).find() && all.size() > 1) {
            Reminders.clear(this);
            say("Alle " + all.size() + " Erinnerungen gelöscht.");
            return;
        }
        if (LAST_REMINDER.matcher(guesses.get(0)).find()) {
            forget(Collections.max(all, Comparator.comparingInt(r -> r.id)));
            return;
        }
        long now = System.currentTimeMillis();
        List<String> texts = new ArrayList<>();
        List<Reminders.Reminder> meant = new ArrayList<>();
        boolean hasTime = false;
        for (String guess : guesses) {
            TimeWords time = TimeWords.ofReminder(guess, localTime(now));
            String text = Reminders.textOf(time.rest);
            if (!text.isEmpty()) texts.add(text);
            if (time.at == null || hasTime) continue;
            hasTime = true;
            for (Reminders.Reminder r : all) {
                if (r.at / MINUTE == time.millis(now) / MINUTE) meant.add(r);
            }
        }
        // Deleting the wrong one would go unnoticed, so better ask than guess.
        if (!texts.isEmpty()) {
            meant = NameFinder.findExactly(texts, all, r -> r.text, r -> "");
        } else if (!hasTime) {
            meant = all;
        }
        if (meant.size() == 1) {
            forget(meant.get(0));
            return;
        }
        if (meant.isEmpty()) meant = all;
        List<MenuItem> items = new ArrayList<>();
        for (Reminders.Reminder r : meant.subList(0, Math.min(meant.size(), MAX_PEOPLE))) {
            items.add(new MenuItem(shortTime(r.at) + "\n" + cut(r.text), () -> forget(r)));
        }
        showMenu(items);
        say("Welche soll ich löschen?");
    }

    private void forget(Reminders.Reminder reminder) {
        Reminders.remove(this, reminder);
        say("Gelöscht: " + (reminder.text.isEmpty()
                ? Announcements.when(System.currentTimeMillis(), reminder.at) : reminder.text) + ".");
    }

    /** "15:30" today, else "5.1." */
    private static String shortTime(long at) {
        LocalDateTime time = localTime(at);
        boolean today = time.toLocalDate().equals(LocalDate.now());
        return time.format(DateTimeFormatter.ofPattern(today ? "HH:mm" : "d.M.", Locale.GERMAN));
    }

    /**
     * The phone's own alarm is the one that surely wakes the user.
     *
     * @param guesses whole sentences, of which only some may have a time
     */
    private void setAlarm(List<String> guesses) {
        long now = System.currentTimeMillis();
        for (String guess : guesses) {
            TimeWords time = TimeWords.ofAlarm(guess, localTime(now));
            if (time.repeats) {
                say("Regelmäßige Wecker stellst du in der Uhr-App.");
                return;
            }
            if (time.at == null) continue;
            long at = time.millis(now);
            if (at <= now) {
                say("Das ist schon vorbei.");
                return;
            }
            // The alarm app only gets a time of day.
            if (at > now + DAY) {
                say("Der Wecker reicht nur 24 Stunden weit. Für später nimm eine Erinnerung.");
                return;
            }
            // "In einer Minute" must not become the minute that has already begun.
            long minute = (at + MINUTE - 1) / MINUTE * MINUTE;
            LocalDateTime ring = localTime(minute);
            Intent set = new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, ring.getHour())
                    .putExtra(AlarmClock.EXTRA_MINUTES, ring.getMinute())
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (launch(set)) handler.postDelayed(() -> checkAlarm(minute), ALARM_IS_SET);
            return;
        }
        say("Auf wie viel Uhr? Sag zum Beispiel: Weck mich um 7 Uhr.");
    }

    /** The alarm app does not report back, but the system knows the next alarm. */
    private void checkAlarm(long at) {
        AlarmManager.AlarmClockInfo next = getSystemService(AlarmManager.class).getNextAlarmClock();
        String text;
        if (next == null || next.getTriggerTime() > at + MINUTE) {
            text = "Der Wecker ist noch nicht gestellt. Entsperre dein Handy oder schau in die Uhr-App.";
        } else {
            boolean another = next.getTriggerTime() < at - MINUTE;
            text = (another ? "Vorher klingelt schon ein anderer Wecker, " : "Der Wecker klingelt ")
                    + Announcements.when(System.currentTimeMillis(), next.getTriggerTime()) + ".";
        }
        if (ear.isListening()) {
            toast(text);
        } else {
            say(text);
        }
    }

    private void switchLight(boolean on) {
        if (torch.isOn() != on && !torch.toggle()) toast("Licht gerade nicht verfügbar");
    }

    private void openApp(List<String> names) {
        // Reading the names of all apps takes a moment.
        new Thread(() -> {
            List<FavoriteApps.App> found = NameFinder.find(
                    names, FavoriteApps.installed(this), a -> a.label, a -> a.nickname);
            handler.post(() -> {
                if (view != null) openFound(found, names.get(0));
            });
        }).start();
    }

    private void openFound(List<FavoriteApps.App> found, String name) {
        if (found.isEmpty()) {
            say("Ich finde keine App namens " + name + ".");
        } else if (found.size() == 1) {
            launch(found.get(0).launchIntent());
        } else {
            List<MenuItem> items = new ArrayList<>();
            for (FavoriteApps.App app : found.subList(0, Math.min(found.size(), MAX_CHOICES))) {
                items.add(appItem(app));
            }
            showMenu(items);
            say("Welche meinst du?");
        }
    }

    // ---- Window

    private int currentSize() {
        int size = collapsed ? COLLAPSED_DP : SIZES_DP[sizeIndex];
        return dp(menu != null ? Math.max(size, MENU_DP) : size);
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
        if (collapsed && menu == null) {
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
        running = false;
        mayWaitForName = false;
        if (view != null) {
            cancelCall();
            removeNumbers();
            silence();
            stopListening();
            wakeWord.close();
            speaker.stop();
            wakeUpAt(AlarmManager.RTC_WAKEUP, 0, ACTION_REMIND);
            timer.stop();
            onTimerChanged();
            handler.removeCallbacksAndMessages(null);
            status.stop();
            torch.stop();
            wm.removeView(view);
            view = null;
        }
        super.onDestroy();
    }
}
