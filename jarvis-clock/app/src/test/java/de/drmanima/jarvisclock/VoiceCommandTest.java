package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class VoiceCommandTest {

    private static final long SECOND = 1000, MINUTE = 60 * SECOND, HOUR = 60 * MINUTE;

    @Test
    public void opensApps() {
        assertOpens("maps", "Öffne Maps");
        assertOpens("google maps", "öffne bitte Google Maps");
        assertOpens("whatsapp", "Kannst du mal WhatsApp öffnen");
        assertOpens("kamera", "Mach die Kamera auf");
        assertOpens("spotify", "Starte Spotify.");
        assertOpens("rechner", "öffne die Rechner App");
        assertOpens("timer", "öffne Timer");
    }

    @Test
    public void understandsTheNameHoweverItIsWritten() {
        for (String name : new String[]{"Jarvis", "Dscharvis", "Dschawis", "Dschahwis", "Tscharvis",
                "Charvis", "Djarvis", "Jarwis", "Javis", "Travis", "Scharfes", "Hey Jarvis", "Jarvis,"}) {
            assertOpens("maps", name + " Maps öffnen");
            assertOpens("maps", name + " öffne Maps");
            assertTimer(10 * MINUTE, name + " Timer 10 Minuten");
        }
    }

    @Test
    public void theNameAloneIsNoCommand() {
        assertNull(parse("Jarvis"));
        assertNull(parse("Jarvis öffne"));
    }

    @Test
    public void startsTimers() {
        assertTimer(10 * MINUTE, "Timer 10 Minuten");
        assertTimer(MINUTE, "Timer eine Minute");
        assertTimer(5 * MINUTE, "Stell einen Timer auf fünf Minuten");
        assertTimer(25 * MINUTE, "Timer fünfundzwanzig Minuten");
        assertTimer(90 * SECOND, "Timer 90 Sekunden");
        assertTimer(HOUR + 30 * MINUTE, "Timer 1 Stunde und 30 Minuten");
        assertTimer(5 * MINUTE, "starte einen 5-Minuten-Timer");
        assertTimer(12 * MINUTE, "Timer auf 12");
        assertTimer(HOUR + 30 * MINUTE, "Timer eine Stunde dreißig");
    }

    @Test
    public void understandsHalvesAndQuarters() {
        assertTimer(30 * MINUTE, "Timer halbe Stunde");
        assertTimer(30 * MINUTE, "Timer auf eine halbe Stunde");
        assertTimer(15 * MINUTE, "Timer eine Viertelstunde");
        assertTimer(45 * MINUTE, "Timer Dreiviertelstunde");
        assertTimer(90 * MINUTE, "Timer eineinhalb Stunden");
        assertTimer(90 * MINUTE, "Timer anderthalb Stunden");
        assertTimer(150 * SECOND, "Timer zweieinhalb Minuten");
        assertTimer(90 * MINUTE, "Timer 1,5 Stunden");
        assertTimer(90 * MINUTE, "Timer 1 ½ Stunden");
    }

    @Test
    public void aTimerWithoutADurationIsStillATimer() {
        assertTimer(0, "Stell einen Timer");
        assertTimer(0, "Timer 0 Minuten");
    }

    @Test
    public void stopsTimers() {
        for (String s : new String[]{"Timer stopp", "Timer stop", "Stoppe den Timer", "Timer aus",
                "Beende den Timer", "Timer abbrechen", "Timer löschen"}) {
            assertType(VoiceCommand.Type.TIMER_STOP, s);
        }
    }

    @Test
    public void switchesLightAndVolume() {
        assertType(VoiceCommand.Type.LIGHT_ON, "Licht an");
        assertType(VoiceCommand.Type.LIGHT_ON, "Schalte die Taschenlampe ein");
        assertType(VoiceCommand.Type.LIGHT_OFF, "Mach das Licht aus");
        assertType(VoiceCommand.Type.LIGHT_OFF, "Licht ausschalten");
        assertType(VoiceCommand.Type.LOUDER, "lauter");
        assertType(VoiceCommand.Type.QUIETER, "Mach mal leiser");
    }

    @Test
    public void answersQuestions() {
        assertType(VoiceCommand.Type.TIME, "Wie spät ist es?");
        assertType(VoiceCommand.Type.TIME, "Wie viel Uhr ist es");
        assertType(VoiceCommand.Type.TIME, "Uhrzeit");
        assertType(VoiceCommand.Type.AGENDA, "Was steht an?");
        assertType(VoiceCommand.Type.AGENDA, "Was steht heute noch an");
        assertType(VoiceCommand.Type.AGENDA, "Wann ist mein nächster Termin");
    }

    @Test
    public void admitsWhatItDoesNotUnderstand() {
        assertNull(parse("Wie wird das Wetter"));
        assertNull(parse("Stell den Wecker auf 7 Uhr"));
        assertNull(parse(""));
        assertNull(VoiceCommand.parse(Collections.emptyList()));
    }

    @Test
    public void usesTheFirstGuessThatIsACommand() {
        VoiceCommand c = VoiceCommand.parse(Arrays.asList("Teil am Zehn", "Timer 10 Minuten", "Licht an"));
        assertEquals(VoiceCommand.Type.TIMER, c.type);
        assertEquals(10 * MINUTE, c.duration);
    }

    @Test
    public void keepsEveryGuessOfAnAppName() {
        VoiceCommand c = VoiceCommand.parse(
                Arrays.asList("öffne Triemer", "öffne Threema", "öffne threema", "Licht an"));
        assertEquals(Arrays.asList("triemer", "threema"), c.apps);
    }

    private static void assertOpens(String app, String said) {
        assertType(VoiceCommand.Type.OPEN, said);
        assertEquals(said, Collections.singletonList(app), parse(said).apps);
    }

    private static void assertTimer(long duration, String said) {
        assertType(VoiceCommand.Type.TIMER, said);
        assertEquals(said, duration, parse(said).duration);
    }

    private static void assertType(VoiceCommand.Type type, String said) {
        assertNotNull(said, parse(said));
        assertEquals(said, type, parse(said).type);
    }

    private static VoiceCommand parse(String said) {
        return VoiceCommand.parse(Collections.singletonList(said));
    }
}
