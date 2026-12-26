package de.drmanima.jarvisclock;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.util.DisplayMetrics;
import android.util.Log;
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
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Foreground service that keeps the floating clock on top of other apps and runs its timer. */
public class ClockService extends Service {

    public static final String ACTION_STOP = "de.drmanima.jarvisclock.STOP";
    static final String ACTION_TIMER_DONE = "de.drmanima.jarvisclock.TIMER_DONE";
    static final String ACTION_SILENCE = "de.drmanima.jarvisclock.SILENCE";
    static final String ACTION_LISTEN = "de.drmanima.jarvisclock.LISTEN";
    static final String ACTION_STOP_LISTENING = "de.drmanima.jarvisclock.STOP_LISTENING";
    static final String ACTION_REMIND = "de.drmanima.jarvisclock.REMIND";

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
    private static final long RING_TIMEOUT = 60_000;
    /** How long before an appointment it is announced, and how late that may still happen. */
    static final long REMIND_BEFORE = 10 * MINUTE;
    private static final long REMIND_GRACE = 2 * MINUTE;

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
            tapUsed = ringing || menu != null || speaker.isSpeaking() || ear.isListening();
            repeats = false;
            if (ringing) {
                silence();
            } else if (menu != null) {
                List<MenuItem> before = menu;
                tapMenu(e.getX(), e.getY());
                repeats = menu == before;
            } else {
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
            if (view == null || moved || ringing || menu != null || ear.isListening()) return;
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

    private void launch(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w("JarvisClock", "Cannot open " + intent, e);
            toast("App lässt sich nicht öffnen");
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
        VoiceCommand command = VoiceCommand.parse(guesses);
        if (command == null) {
            toast("Das kenne ich nicht: „" + guesses.get(0) + "“");
            return;
        }
        boolean isPrivate = command.type == VoiceCommand.Type.OPEN
                || command.type == VoiceCommand.Type.AGENDA
                || command.type == VoiceCommand.Type.ASK_AI
                || command.type == VoiceCommand.Type.AI_NEWS;
        if (isPrivate && getSystemService(KeyguardManager.class).isDeviceLocked()) {
            // Anyone nearby could have said it.
            say("Entsperre dafür zuerst dein Handy.");
            return;
        }
        switch (command.type) {
            case OPEN:
                openApp(command.apps);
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
            case ASK_AI:
                askAi(command.ai, command.question);
                break;
            case AI_NEWS:
                say(aiNews(command.ai));
                break;
        }
    }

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

    private void switchLight(boolean on) {
        if (torch.isOn() != on && !torch.toggle()) toast("Licht gerade nicht verfügbar");
    }

    private void openApp(List<String> names) {
        // Reading the names of all apps takes a moment.
        new Thread(() -> {
            List<FavoriteApps.App> found = AppFinder.find(names, FavoriteApps.installed(this));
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
