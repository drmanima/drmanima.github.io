package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AnnouncementsTest {

    private static final long MINUTE = 60_000;

    private final ClockTimer timer = new ClockTimer();
    private final StatusMonitor status = new StatusMonitor(RuntimeEnvironment.getApplication(), () -> { });

    @Test
    public void onlyTheTimeIfThereIsNothingElse() {
        assertEquals("Guten Morgen. Es ist 7 Uhr.", say(at(23, 7, 0)));
        assertEquals("Guten Tag. Es ist 14 Uhr 5.", say(at(23, 14, 5)));
        assertEquals("Guten Abend. Es ist 23 Uhr 59.", say(at(23, 23, 59)));
        assertEquals("Guten Abend. Es ist 0 Uhr 30.", say(at(23, 0, 30)));
    }

    @Test
    public void everythingAtOnce() {
        status.battery = 84;
        status.eventAt = at(23, 20, 30);
        status.eventTitle = "Zahnarzt";
        status.alarmAt = at(24, 6, 0);
        timer.startCountdown(5 * MINUTE, 0);
        assertEquals("Guten Abend. Es ist 19 Uhr 15. Der Timer läuft noch 4 Minuten und eine Sekunde."
                        + " Dein nächster Termin heute um 20 Uhr 30: Zahnarzt."
                        + " Der Wecker klingelt morgen um 6 Uhr. Der Akku ist bei 84 Prozent.",
                Announcements.status(at(23, 19, 15), 59_000, timer, status));
    }

    @Test
    public void battery() {
        status.battery = 12;
        assertEquals("Guten Tag. Es ist 12 Uhr. Achtung, der Akku ist nur noch bei 12 Prozent.",
                say(at(23, 12, 0)));
        status.charging = true;
        assertEquals("Guten Tag. Es ist 12 Uhr. Der Akku lädt und ist bei 12 Prozent.",
                say(at(23, 12, 0)));
    }

    @Test
    public void durations() {
        assertEquals("Dein Timer über eine Minute ist abgelaufen.", Announcements.timerDone(MINUTE));
        assertEquals("Dein Timer über eine Stunde ist abgelaufen.", Announcements.timerDone(60 * MINUTE));
        assertEquals("Dein Timer über 2 Stunden und eine Minute ist abgelaufen.",
                Announcements.timerDone(121 * MINUTE));
        timer.startStopwatch(0);
        assertEquals("Guten Tag. Es ist 12 Uhr. Die Stoppuhr steht bei 0 Sekunden.", say(at(23, 12, 0)));
    }

    @Test
    public void reminders() {
        long now = at(23, 12, 0);
        StatusMonitor.Event dentist = new StatusMonitor.Event(now + 10 * MINUTE - 900, "Zahnarzt");
        StatusMonitor.Event unnamed = new StatusMonitor.Event(now + 10 * MINUTE, "");
        assertEquals("In 10 Minuten beginnt: Zahnarzt.",
                Announcements.reminder(now, Collections.singletonList(dentist)));
        assertEquals("In 10 Minuten beginnt: Zahnarzt und dein Termin.",
                Announcements.reminder(now, Arrays.asList(dentist, unnamed)));
    }

    @Test
    public void answers() {
        long now = at(23, 14, 5);
        assertEquals("Es ist 14 Uhr 5.", Announcements.time(now));
        assertEquals("Timer über 10 Minuten läuft.", Announcements.timerStarted(10 * MINUTE));
        assertEquals("In den nächsten 24 Stunden hast du keinen Termin mit Uhrzeit.",
                Announcements.agenda(now, Collections.emptyList()));
        assertEquals("Heute um 15 Uhr: Zahnarzt. Morgen um 8 Uhr 30: ein Termin ohne Titel.",
                Announcements.agenda(now, Arrays.asList(
                        new StatusMonitor.Event(at(23, 15, 0), "Zahnarzt"),
                        new StatusMonitor.Event(at(24, 8, 30), ""))));
    }

    @Test
    public void aFullAgendaIsCutShort() {
        long now = at(23, 8, 0);
        List<StatusMonitor.Event> events = new ArrayList<>();
        for (int i = 0; i < 6; i++) events.add(new StatusMonitor.Event(at(23, 10 + i, 0), "T" + i));
        assertEquals("Heute um 10 Uhr: T0. Heute um 11 Uhr: T1. Heute um 12 Uhr: T2. Heute um 13 Uhr: T3."
                + " Dazu 2 weitere.", Announcements.agenda(now, events));
        assertEquals("Heute um 10 Uhr: T0. Heute um 11 Uhr: T1. Heute um 12 Uhr: T2. Heute um 13 Uhr: T3."
                + " Dazu ein weiterer.", Announcements.agenda(now, events.subList(0, 5)));
    }

    private String say(long now) {
        return Announcements.status(now, 0, timer, status);
    }

    private static long at(int day, int hour, int minute) {
        return new GregorianCalendar(2026, Calendar.DECEMBER, day, hour, minute).getTimeInMillis();
    }
}
