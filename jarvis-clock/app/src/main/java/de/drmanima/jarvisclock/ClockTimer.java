package de.drmanima.jarvisclock;

import android.content.SharedPreferences;

import java.util.Locale;

/**
 * Countdown or stopwatch. All times are in milliseconds of
 * {@link android.os.SystemClock#elapsedRealtime()}, so changing the wall clock has no effect.
 */
final class ClockTimer {

    enum Mode { OFF, COUNTDOWN, STOPWATCH }

    private Mode mode = Mode.OFF;
    private boolean running;
    private long total;
    /** Time counted before the last start, and when that start was. */
    private long counted;
    private long startedAt;

    void startCountdown(long duration, long now) {
        begin(Mode.COUNTDOWN, now);
        total = duration;
    }

    void startStopwatch(long now) {
        begin(Mode.STOPWATCH, now);
        total = 0;
    }

    private void begin(Mode newMode, long now) {
        mode = newMode;
        running = true;
        counted = 0;
        startedAt = now;
    }

    void togglePause(long now) {
        if (running) counted = elapsed(now);
        startedAt = now;
        running = !running;
    }

    void extend(long duration) {
        total += duration;
    }

    void stop() {
        mode = Mode.OFF;
        running = false;
    }

    Mode mode() {
        return mode;
    }

    boolean isActive() {
        return mode != Mode.OFF;
    }

    boolean isRunning() {
        return running;
    }

    boolean isDone(long now) {
        return mode == Mode.COUNTDOWN && running && remaining(now) == 0;
    }

    long total() {
        return total;
    }

    long elapsed(long now) {
        return counted + (running ? now - startedAt : 0);
    }

    long remaining(long now) {
        return Math.max(0, total - elapsed(now));
    }

    /** Share of the ring to draw: what is left of a countdown, or the stopwatch's current minute. */
    float ringFraction(long now) {
        if (mode == Mode.COUNTDOWN) return total == 0 ? 0 : (float) remaining(now) / total;
        return elapsed(now) % 60000 / 60000f;
    }

    /** Milliseconds until the text from {@link #text} changes. */
    long untilNextSecond(long now) {
        if (mode == Mode.COUNTDOWN) {
            long rest = remaining(now) % 1000;
            return rest == 0 ? 1000 : rest;
        }
        return 1000 - elapsed(now) % 1000;
    }

    String text(long now) {
        // A countdown rounds up, so it reaches 00:00 exactly when it is over.
        long s = mode == Mode.COUNTDOWN ? (remaining(now) + 999) / 1000 : elapsed(now) / 1000;
        return s < 6000
                ? String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    /** The boot count tells a restarted service whether the stored times are still valid. */
    void save(SharedPreferences prefs, int bootCount) {
        prefs.edit()
                .putString("timerMode", mode.name())
                .putBoolean("timerRunning", running)
                .putLong("timerTotal", total)
                .putLong("timerCounted", counted)
                .putLong("timerStartedAt", startedAt)
                .putInt("timerBoot", bootCount)
                .apply();
    }

    void load(SharedPreferences prefs, int bootCount) {
        if (prefs.getInt("timerBoot", -1) != bootCount) return;
        mode = Mode.valueOf(prefs.getString("timerMode", Mode.OFF.name()));
        running = prefs.getBoolean("timerRunning", false);
        total = prefs.getLong("timerTotal", 0);
        counted = prefs.getLong("timerCounted", 0);
        startedAt = prefs.getLong("timerStartedAt", 0);
    }
}
