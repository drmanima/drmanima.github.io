package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDateTime;

public class TimeWordsTest {

    /** A Wednesday. */
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 7, 14, 0);

    @Test
    public void understandsTimes() {
        assertReminder("07 15:30", "um 15:30 Uhr");
        assertReminder("07 15:30", "auf 15.30 Uhr");
        assertReminder("07 15:30", "um 15 Uhr 30");
        assertReminder("07 15:30", "um fünfzehn Uhr dreißig");
        assertReminder("07 18:00", "um 18 Uhr");
        assertReminder("07 18:00", "gegen 18");
        assertReminder("07 21:45", "um einundzwanzig Uhr fünfundvierzig");
        assertReminder("07 15:30", "um halb 4");
        assertReminder("07 15:25", "um fünf vor halb vier");
        assertReminder("07 15:15", "um Viertel nach drei");
        assertReminder("07 15:45", "um viertel vor 4");
        assertReminder("07 15:45", "um drei viertel 4");
        assertReminder("07 15:50", "um 10 vor 4");
        assertReminder("08 12:45", "um Viertel vor eins");
        assertReminder("08 12:30", "um halb eins");
        assertReminder("08 00:00", "um Mitternacht");
    }

    @Test
    public void takesTheNextTimeThatMakesSense() {
        assertReminder("07 15:00", "um 3");
        assertReminder("07 20:00", "um 8");
        assertReminder("07 19:30", "um halb 8");
        assertReminder("08 13:00", "um 13 Uhr");
        assertReminder("08 13:00", "um 1 Uhr");
        assertReminder("08 08:00", "morgen um 8");
        assertReminder("08 15:00", "morgen um 3");
        assertReminder("08 03:00", "um 03:00 Uhr");
    }

    @Test
    public void understandsTheTimeOfDay() {
        assertReminder("07 20:00", "heute Abend um 8");
        assertReminder("07 20:00", "um 8 Uhr abends");
        assertReminder("08 07:00", "morgen früh um 7");
        assertReminder("08 05:00", "morgen früh um 5");
        assertReminder("08 16:00", "morgen Nachmittag um 4");
        assertReminder("08 03:00", "heute Nacht um 3");
        assertReminder("07 19:00", "heute Abend");
        assertReminder("08 08:00", "morgen früh");
        assertReminder("08 12:00", "morgen Mittag");
        assertReminder("07 19:00", "am Abend");
        assertReminder("08 08:00", "morgens");
    }

    @Test
    public void understandsDays() {
        assertReminder("08 09:00", "morgen");
        assertReminder("09 09:00", "übermorgen um 9");
        assertReminder("12 10:00", "am Montag um 10");
        assertReminder("09 18:00", "Freitagabend um 6");
        assertReminder("14 10:00", "am Mittwoch um 10 Uhr");
        assertReminder("12 09:00", "nächste Woche Montag");
        assertReminder("14 09:00", "nächste Woche");
        assertReminder("10 10:00", "in 3 Tagen um 10");
        assertReminder("21 09:00", "in zwei Wochen");
        assertReminder("20 10:00", "am 20. Januar um 10 Uhr");
        assertReminder("20 10:00", "am 20.1. um 10 Uhr");
        assertEquals(LocalDateTime.of(2027, 1, 5, 9, 0), reminder("am 5. Januar").at);
        assertNull("there is no such day", reminder("am 31. Februar").at);
    }

    @Test
    public void understandsHowLong() {
        assertReminder("07 14:20", "in 20 Minuten");
        assertReminder("07 15:00", "in einer Stunde");
        assertReminder("07 14:30", "in einer halben Stunde");
        assertReminder("07 14:45", "in einer Dreiviertelstunde");
        assertReminder("07 15:30", "in eineinhalb Stunden");
        assertReminder("07 16:15", "in 2 Stunden und 15 Minuten");
        assertReminder("07 16:00", "in 120 Minuten");
    }

    @Test
    public void whatIsOverIsOver() {
        assertReminder("07 13:00", "heute um 13 Uhr");
        assertReminder("07 12:00", "heute Mittag");
    }

    @Test
    public void saysIfThereIsNoTime() {
        for (String s : new String[]{"an Rossmann", "heute", "an ein Geschenk", "mich um ein Geschenk zu kümmern",
                "auf 20 Minuten", "um 99", "2,50 Euro", "an das Abendessen", "an Montagsmaler"}) {
            assertNull(s, reminder(s).at);
        }
    }

    @Test
    public void leavesTheRestOfTheSentence() {
        assertRest("Erinnere mich an den Müll", "Erinnere mich morgen um 9 an den Müll");
        assertRest("Stell mir eine Erinnerung ein, dass ich zu Rossmann gehe",
                "Stell mir heute eine Erinnerung auf 15:30 Uhr ein, dass ich zu Rossmann gehe");
        assertRest("an 2 Liter Milch", "um 9 Uhr an 2 Liter Milch");
        assertRest("2 Liter Milch", "um 9 Uhr 2 Liter Milch");
        assertRest("an den Abend mit Anna", "morgen um 10 an den Abend mit Anna");
        assertReminder("08 10:00", "morgen um 10 an den Abend mit Anna");
        assertRest("Erinnerung", "Erinnerung für morgen");
        assertRest("Erinnere mich daran, dass morgen Müllabfuhr ist",
                "Erinnere mich um 9 daran, dass morgen Müllabfuhr ist");
        assertReminder("07 21:00", "Erinnere mich um 9 daran, dass morgen Müllabfuhr ist");
        assertReminder("08 09:00", "Erinnere mich daran, dass morgen um 9 Müllabfuhr ist");
    }

    @Test
    public void noticesWhatIsMeantToRepeat() {
        for (String s : new String[]{"jeden Tag um 8", "täglich um 8", "jeden Montag um 8", "montags um 8",
                "alle 2 Stunden", "jede Woche"}) {
            assertTrue(s, reminder(s).repeats);
        }
        assertFalse(reminder("am Montag um 8 an alle 3 Pakete").repeats);
    }

    @Test
    public void anAlarmIsMeantLiterally() {
        assertAlarm("08 07:00", "Weck mich um 7");
        assertAlarm("08 05:00", "Weck mich um 5");
        assertAlarm("08 06:30", "Stell den Wecker auf halb 7");
        assertAlarm("08 06:30", "Wecker 6:30");
        assertAlarm("08 07:00", "Wecker 7");
        assertAlarm("08 00:30", "Weck mich um halb eins");
        assertAlarm("08 12:30", "Weck mich um 12:30 Uhr");
        assertAlarm("07 15:00", "Stell den Wecker auf eine Stunde");
        assertAlarm("07 19:00", "Weck mich um 7 Uhr abends");
        assertAlarm("07 16:00", "Weck mich um 16 Uhr");
        assertAlarm("07 14:20", "Weck mich in 20 Minuten");
        assertAlarm("09 07:00", "Weck mich übermorgen um 7");
        assertNull(TimeWords.ofAlarm("Stell den Wecker", NOW).at);
        assertNull(TimeWords.ofAlarm("Stell einen Wecker", NOW).at);
    }

    private static TimeWords reminder(String said) {
        return TimeWords.ofReminder(said, NOW);
    }

    private static void assertReminder(String dayAndTime, String said) {
        assertEquals(said, "2026-01-" + dayAndTime.replace(' ', 'T'), String.valueOf(reminder(said).at));
    }

    private static void assertAlarm(String dayAndTime, String said) {
        assertEquals(said, "2026-01-" + dayAndTime.replace(' ', 'T'),
                String.valueOf(TimeWords.ofAlarm(said, NOW).at));
    }

    private static void assertRest(String rest, String said) {
        assertEquals(said, rest, reminder(said).rest);
    }
}
