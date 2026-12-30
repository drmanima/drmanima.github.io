package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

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
    public void when() {
        long now = at(5, 14, 0);
        assertEquals("heute um 15 Uhr 30", Announcements.when(now, at(5, 15, 30)));
        assertEquals("morgen um 9 Uhr", Announcements.when(now, at(6, 9, 0)));
        assertEquals("übermorgen um 9 Uhr", Announcements.when(now, at(7, 9, 0)));
        assertTrue(Announcements.when(now, at(8, 9, 0)).matches("am [A-Z][a-z]+tag um 9 Uhr"));
        assertTrue(Announcements.when(now, at(25, 9, 0)).matches("am 25\\. [A-Z][a-zä]+ um 9 Uhr"));
    }

    @Test
    public void whatTheUserWantsToBeRemindedOf() {
        List<Reminders.Reminder> list = new ArrayList<>();
        assertEquals("Du hast keine Erinnerungen.", Announcements.reminders(at(5, 14, 0), list));
        list.add(new Reminders.Reminder(1, at(5, 15, 30), "zu Rossmann gehen"));
        list.add(new Reminders.Reminder(2, at(6, 9, 0), ""));
        assertEquals("Heute um 15 Uhr 30: zu Rossmann gehen. Morgen um 9 Uhr.",
                Announcements.reminders(at(5, 14, 0), list));
        for (int i = 3; i < 8; i++) list.add(new Reminders.Reminder(i, at(6, 10, 0), "x"));
        assertTrue(Announcements.reminders(at(5, 14, 0), list).endsWith("Dazu 3 weitere."));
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

    @Test
    public void whatTheAisHaveToSay() {
        long now = at(23, 14, 0);
        assertEquals("Claude um 7 Uhr 12: Abgleich fertig. ChatGPT gestern um 18 Uhr: Dein Plan steht!"
                        + " Claude vor 3 Tagen: Bist du noch da?",
                Announcements.aiNews(now, null, Arrays.asList(
                        message(Ai.CLAUDE, at(23, 7, 12), "Abgleich fertig"),
                        message(Ai.CHATGPT, at(22, 18, 0), "Dein Plan steht!"),
                        message(Ai.CLAUDE, at(20, 9, 0), "Bist du noch da?"))));
    }

    @Test
    public void saysIfTheAisAreSilent() {
        long now = at(23, 14, 0);
        assertEquals("Von deinen KIs ist gerade keine Mitteilung da.",
                Announcements.aiNews(now, null, Collections.emptyList()));
        assertEquals("Von ChatGPT ist gerade keine Mitteilung da.",
                Announcements.aiNews(now, Ai.CHATGPT, Collections.emptyList()));
    }

    @Test
    public void nobodyWantsToListenForMinutes() {
        long now = at(23, 14, 0);
        StringBuilder text = new StringBuilder("Anfang");
        for (int i = 0; i < 100; i++) text.append(" Wort").append(i);
        List<AiNotifications.Message> messages = new ArrayList<>();
        for (int i = 0; i < 5; i++) messages.add(message(Ai.CLAUDE, at(23, 12 - i, 0), text.toString()));

        String spoken = Announcements.aiNews(now, null, messages);
        assertTrue(spoken, spoken.startsWith("Claude um 12 Uhr: Anfang Wort0 "));
        assertTrue(spoken, spoken.contains("Claude um 10 Uhr: "));
        assertFalse(spoken, spoken.contains("9 Uhr"));
        assertTrue(spoken, spoken.endsWith(" Dazu 2 weitere. Den Rest liest du in der App."));
        assertTrue("words stay whole: " + spoken, spoken.matches(".* Wort\\d+ … Claude um 11 Uhr.*"));
        // The clock gives up on a speech engine that takes longer than a minute.
        assertTrue(spoken.length() + " letters", spoken.length() < 750);
    }

    private static AiNotifications.Message message(Ai ai, long at, String text) {
        return new AiNotifications.Message(ai, at, text);
    }

    private String say(long now) {
        return Announcements.status(now, 0, timer, status);
    }

    private static long at(int day, int hour, int minute) {
        return new GregorianCalendar(2026, Calendar.DECEMBER, day, hour, minute).getTimeInMillis();
    }
}
