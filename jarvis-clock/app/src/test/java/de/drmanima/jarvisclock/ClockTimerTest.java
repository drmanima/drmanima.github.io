package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClockTimerTest {

    private static final long T0 = 1_000_000;
    private final ClockTimer timer = new ClockTimer();

    @Test
    public void countdownRoundsUpAndEndsAtZero() {
        timer.startCountdown(60_000, T0);
        assertEquals("01:00", timer.text(T0));
        assertEquals("01:00", timer.text(T0 + 1));
        assertEquals("00:01", timer.text(T0 + 59_999));
        assertFalse(timer.isDone(T0 + 59_999));
        assertEquals("00:00", timer.text(T0 + 60_000));
        assertTrue(timer.isDone(T0 + 60_000));
        assertEquals(0, timer.remaining(T0 + 99_999));
    }

    @Test
    public void pauseStopsTheClockAndExtendAddsTime() {
        timer.startCountdown(60_000, T0);
        timer.togglePause(T0 + 20_000);
        assertEquals(40_000, timer.remaining(T0 + 500_000));
        assertFalse(timer.isDone(T0 + 500_000));
        timer.extend(60_000);
        timer.togglePause(T0 + 500_000);
        assertEquals(99_000, timer.remaining(T0 + 501_000));
    }

    @Test
    public void stopwatchCountsUpAndRestarts() {
        timer.startStopwatch(T0);
        assertEquals("01:23", timer.text(T0 + 83_900));
        assertEquals("99:59", timer.text(T0 + 5_999_000));
        assertEquals("1:40:00", timer.text(T0 + 6_000_000));
        assertFalse(timer.isDone(T0 + 6_000_000));
        timer.startStopwatch(T0 + 6_000_000);
        assertEquals("00:00", timer.text(T0 + 6_000_000));
    }

    @Test
    public void nextSecondIsWhenTheTextChanges() {
        timer.startCountdown(60_000, T0);
        assertEquals(1000, timer.untilNextSecond(T0));
        assertEquals(750, timer.untilNextSecond(T0 + 250));
        timer.startStopwatch(T0);
        assertEquals(750, timer.untilNextSecond(T0 + 250));
    }
}
