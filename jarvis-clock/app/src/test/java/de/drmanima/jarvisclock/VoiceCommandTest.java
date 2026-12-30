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
    public void callsPeople() {
        assertCalls("anna", "Ruf Anna an");
        assertCalls("anna müller", "Rufe bitte Anna Müller an.");
        assertCalls("mama", "Jarvis, ruf mal meine Mama an");
        assertCalls("mama", "Kannst du bitte Mama anrufen");
        assertCalls("mama", "Mama anrufen");
        assertCalls("dr weber", "Ruf bei Dr. Weber an");
        assertCalls("anna", "Ruf Anna zurück");
        assertCalls("anna", "Ruf Anna an bitte");
        assertCalls("anna", "Telefoniere mit Anna");
        assertCalls("anna auf dem handy", "Ruf Anna auf dem Handy an");
        assertCalls("0171 1234567", "Ruf 0171 1234567 an");
        assertCalls("+49 171 1234567", "Wähle die Nummer +49 171 1234567");
        assertCalls("klaus", "Ruf Klaus an");
    }

    @Test
    public void keepsEveryGuessOfAPersonsName() {
        assertEquals(Arrays.asList("anna meier", "anna maier"), VoiceCommand.parse(
                Arrays.asList("Ruf Anna Meier an", "ruf Anna Maier an", "öffne Anna")).names);
    }

    @Test
    public void controlsTheMusic() {
        for (String s : new String[]{"Pause", "Stopp", "Musik aus", "Musik stopp", "Stoppe die Musik",
                "Halt die Musik an", "Pausiere Spotify", "Mach die Musik aus", "Musik pausieren"}) {
            assertType(VoiceCommand.Type.MUSIC_PAUSE, s);
        }
        for (String s : new String[]{"Weiter", "Spiel weiter", "Musik an", "Mach Musik an", "Abspielen",
                "Spotify abspielen", "Musik weiter", "Starte die Musik", "Spiel Musik", "Spiel mal etwas Musik",
                "Kannst du Musik abspielen", "Play"}) {
            assertType(VoiceCommand.Type.MUSIC_PLAY, s);
        }
        for (String s : new String[]{"Nächstes Lied", "Spiel das nächste Lied", "Nächster Song",
                "Lied überspringen", "Überspringen", "Nächster Titel bitte"}) {
            assertType(VoiceCommand.Type.MUSIC_NEXT, s);
        }
        for (String s : new String[]{"Vorheriges Lied", "Letztes Lied", "Spiel nochmal den vorherigen Song",
                "Lied zurück"}) {
            assertType(VoiceCommand.Type.MUSIC_PREVIOUS, s);
        }
    }

    @Test
    public void looksForMusic() {
        assertPlays("highway to hell", "Spiel Highway to Hell");
        assertPlays("highway to hell auf spotify", "Spiele bitte Highway to Hell auf Spotify");
        assertPlays("die ärzte", "Spiel mal was von Die Ärzte");
        assertPlays("atemlos", "Spiel Atemlos ab");
        assertPlays("atemlos", "Kannst du Atemlos abspielen");
        assertPlays("atemlos auf spotify", "Öffne Spotify und spiel Atemlos");
        assertPlays("musik auf spotify", "Spiel Musik auf Spotify");
        assertPlays("ein hoch auf uns", "Spiel den Song Ein Hoch auf uns");
    }

    @Test
    public void musicDoesNotGetInTheWayOfOtherCommands() {
        assertType(VoiceCommand.Type.LOUDER, "Mach die Musik lauter");
        assertType(VoiceCommand.Type.QUIETER, "Musik leiser");
        assertType(VoiceCommand.Type.TIMER_STOP, "Stoppe den Timer");
        assertType(VoiceCommand.Type.LIGHT_OFF, "Licht aus");
        assertType(VoiceCommand.Type.LIGHT_ON, "Mach das Licht an");
        assertType(VoiceCommand.Type.AGENDA, "Wann ist mein nächster Termin");
        assertOpens("spotify", "Starte Spotify");
        assertOpens("spiele", "Öffne Spiele");
        assertAsks(Ai.CLAUDE, "Welches Lied ich spielen soll", "Frag Claude, welches Lied ich spielen soll");
    }

    @Test
    public void tapsOnWhatTheUserNames() {
        assertTaps("senden", "Tippe auf Senden");
        assertTaps("senden", "Hey Jarvis, tipp mal auf Senden");
        assertTaps("senden", "Kannst du bitte auf Senden tippen");
        assertTaps("senden", "Drücke Senden");
        assertTaps("senden", "Drück auf den Knopf Senden");
        assertTaps("senden", "Klick auf den Senden Button");
        assertTaps("senden", "Senden antippen");
        assertTaps("senden", "Tipp Senden an");
        assertTaps("spotify öffnen", "Tippe auf Spotify öffnen");
        assertTaps("pause", "Drück auf Pause");
        assertTaps("anna anrufen", "Tippe auf Anna anrufen");
        assertTaps("7", "Tippe auf 7");
        assertEquals(Arrays.asList("senden", "enden"), VoiceCommand.parse(
                Arrays.asList("Tippe auf Senden", "tippe auf enden", "tippe auf Senden")).names);
    }

    @Test
    public void showsNumbers() {
        for (String s : new String[]{"Zeig Nummern", "Zeige mir die Nummern", "Nummern anzeigen",
                "Zeig mal alle Nummern an", "Nummern", "Zeig die Zahlen"}) {
            assertType(VoiceCommand.Type.SHOW_NUMBERS, s);
        }
        for (String s : new String[]{"Nummern weg", "Nummern ausblenden", "Nummern aus"}) {
            assertType(VoiceCommand.Type.HIDE_NUMBERS, s);
        }
    }

    @Test
    public void scrollsAndGoesBack() {
        for (String s : new String[]{"Runter", "Scroll runter", "Scrolle nach unten", "Weiter runter",
                "Noch ein Stück runter", "Nach unten scrollen", "Weiter nach unten"}) {
            assertType(VoiceCommand.Type.SCROLL_DOWN, s);
        }
        for (String s : new String[]{"Hoch", "Scroll hoch", "Scrolle nach oben", "Wieder nach oben", "Rauf"}) {
            assertType(VoiceCommand.Type.SCROLL_UP, s);
        }
        for (String s : new String[]{"Zurück", "Geh zurück", "Geh bitte einen Schritt zurück"}) {
            assertType(VoiceCommand.Type.BACK, s);
        }
        assertType(VoiceCommand.Type.MUSIC_PREVIOUS, "Lied zurück");
        assertType(VoiceCommand.Type.MUSIC_PLAY, "Weiter");
        assertType(VoiceCommand.Type.CALL, "Ruf Anna zurück");
    }

    @Test
    public void understandsBareNumbersWhileTheyAreShown() {
        assertTapsNumber(7, "7");
        assertTapsNumber(7, "Sieben");
        assertTapsNumber(7, "Drück 7");
        assertTapsNumber(7, "Tippe auf die 7");
        assertTapsNumber(7, "Nummer 7 bitte");
        assertTapsNumber(12, "Jarvis, nimm die Zwölf");
        assertTapsNumber(2, "drei hundert", "20", "2");
        assertTapsNumber(20, "20", "zwanzig");
        assertNull(VoiceCommand.parse(Collections.singletonList("7")));
    }

    @Test
    public void knowsWhenTheUserIsDoneWithTheNumbers() {
        for (String s : new String[]{"Fertig", "Danke", "Stopp", "Ende", "Abbrechen", "Nummern weg"}) {
            assertEquals(s, VoiceCommand.Type.HIDE_NUMBERS, withNumbers(s).type);
        }
        assertEquals(VoiceCommand.Type.SCROLL_DOWN, withNumbers("runter").type);
        assertEquals(VoiceCommand.Type.TAP, withNumbers("Tippe auf Senden").type);
        assertEquals(VoiceCommand.Type.TIMER, withNumbers("Timer 10 Minuten").type);
        assertNull(withNumbers("Banane"));
    }

    @Test
    public void remindsAndWakes() {
        for (String s : new String[]{"Erinnere mich um 15:30 Uhr an Rossmann", "Erinner mich morgen an den Müll",
                "Stell mir heute eine Erinnerung auf 15:30 Uhr ein, dass ich in Rossmann gehe, noch einkaufe",
                "Kannst du mich um 5 an den Müll erinnern", "Mach eine Erinnerung für morgen um 9",
                "Erinnerung um 9 Uhr Müll", "Sag mir um 15 Uhr Bescheid, dass ich los muss",
                "Kannst du mir eine Erinnerung für 9 Uhr einstellen",
                "Erinnere mich um 5 daran, den Knopf zu drücken", "Erinnere mich um 8 Anna anzurufen",
                "Erinnere mich um 8 das Licht aus zu machen", "Erinnere mich in 10 Minuten an den Timer"}) {
            assertType(VoiceCommand.Type.REMIND, s);
        }
        assertEquals("keeps what was said", Arrays.asList("Erinnere mich an Anna", "Erinnere mich an Hannah"),
                VoiceCommand.parse(Arrays.asList("Erinnere mich an Anna", "Erinnere mich an Hannah")).names);
        for (String s : new String[]{"Welche Erinnerungen habe ich", "Zeig meine Erinnerungen",
                "Meine Erinnerungen", "Woran sollst du mich erinnern"}) {
            assertType(VoiceCommand.Type.REMINDERS, s);
        }
        for (String s : new String[]{"Lösch die Erinnerung", "Lösche alle Erinnerungen",
                "Erinnerung an Rossmann löschen", "Vergiss die letzte Erinnerung"}) {
            assertType(VoiceCommand.Type.FORGET, s);
        }
        for (String s : new String[]{"Weck mich um 7", "Wecke mich bitte morgen um halb 8",
                "Kannst du mich um 7 wecken", "Stell den Wecker auf 7 Uhr", "Stell mir einen Wecker für 7 Uhr",
                "Wecker 6:30", "Mach den Wecker auf 7"}) {
            assertType(VoiceCommand.Type.ALARM, s);
        }
        for (String s : new String[]{"Zeig meine Wecker", "Lösch den Wecker", "Mach den Wecker aus",
                "Wecker ausschalten"}) {
            assertType(VoiceCommand.Type.ALARMS, s);
        }
        for (String s : new String[]{"Wann klingelt der Wecker", "Ist ein Wecker gestellt",
                "Wann klingelt mein Wecker"}) {
            assertType(VoiceCommand.Type.ALARM_TIME, s);
        }
    }

    @Test
    public void remindersDoNotGetInTheWayOfOtherCommands() {
        assertOpens("wecker", "Öffne den Wecker");
        assertOpens("wecker", "Mach den Wecker auf");
        assertTaps("erinnerung", "Tippe auf Erinnerung");
        assertType(VoiceCommand.Type.TIMER, "Stell einen Timer auf 10 Minuten");
        assertType(VoiceCommand.Type.AGENDA, "Was steht heute an");
        assertAsks(Ai.CLAUDE, "Woran du mich erinnern kannst", "Frag Claude, woran du mich erinnern kannst");
    }

    @Test
    public void handsQuestionsToAnAi() {
        assertAsks(Ai.CLAUDE, "Wie wird das Wetter in Hamburg?", "Frag Claude, wie wird das Wetter in Hamburg?");
        assertAsks(Ai.CLAUDE, "Nach einem Rezept für Linsensuppe", "frag mal Claude nach einem Rezept für Linsensuppe");
        assertAsks(Ai.CLAUDE, "Ob es heute regnet", "Kannst du bitte Claude fragen, ob es heute regnet");
        assertAsks(Ai.CLAUDE, "Was ist ein Quasar", "Jarvis, frage bitte Claude mal, was ist ein Quasar");
        assertAsks(Ai.CHATGPT, "Was ist 3,5 mal 12?", "Frag ChatGPT: Was ist 3,5 mal 12?");
        assertAsks(Ai.CHATGPT, "Wie alt wird ein Elefant", "Frage an Chat GPT wie alt wird ein Elefant");
    }

    @Test
    public void understandsTheNamesOfTheAisHoweverTheyAreWritten() {
        for (String name : new String[]{"Claude", "claude", "Klaut", "Klaud", "Cloud", "Klod", "Clode", "Klaus"}) {
            assertAsks(Ai.CLAUDE, "Wer bist du", "Frag " + name + " wer bist du");
            assertNews(Ai.CLAUDE, "Was sagt " + name);
        }
        for (String name : new String[]{"ChatGPT", "Chat GPT", "chat gpt", "Chat G P T", "Chat GBT",
                "Jet GPT", "Tschätt GPT", "GPT"}) {
            assertAsks(Ai.CHATGPT, "Wer bist du", "Frag " + name + " wer bist du");
            assertNews(Ai.CHATGPT, "Was sagt " + name);
        }
    }

    @Test
    public void aQuestionForAnAiIsNoCommandForTheClock() {
        assertAsks(Ai.CLAUDE, "Wie spät ist es in Tokio", "Frag Claude wie spät ist es in Tokio");
        assertAsks(Ai.CLAUDE, "Wie ich einen Timer programmiere", "Frag Claude, wie ich einen Timer programmiere");
        assertAsks(Ai.CHATGPT, "Wie öffne ich eine Kokosnuss", "Frag ChatGPT wie öffne ich eine Kokosnuss");
        assertAsks(Ai.CHATGPT, "Was Claude dazu sagt", "Frag ChatGPT, was Claude dazu sagt");
    }

    @Test
    public void anAiCanBeAskedWithoutAQuestion() {
        assertAsks(Ai.CLAUDE, "", "Frag Claude");
        assertAsks(Ai.CHATGPT, "", "Jarvis, frag mal ChatGPT.");
    }

    @Test
    public void readsWhatTheAisHaveToSay() {
        for (String s : new String[]{"Was sagen meine KIs?", "Was sagen meine KI's", "was sagen meine K.I.s",
                "Was sagen meine Kies", "Gibt es Neues von meinen KIs", "Was sagt die KI",
                "Lies die Nachrichten von meinen KIs vor", "Jarvis, was sagen meine KIs"}) {
            assertNews(null, s);
        }
        assertNews(Ai.CLAUDE, "Hat Claude geantwortet?");
        assertNews(Ai.CLAUDE, "Ist Claude fertig");
        assertNews(Ai.CHATGPT, "Gibt's was Neues von ChatGPT");
    }

    @Test
    public void anAiCanStillBeOpenedLikeAnyApp() {
        assertOpens("claude", "Öffne Claude");
        assertOpens("chatgpt", "Starte ChatGPT");
    }

    @Test
    public void doesNotMistakeOtherSentencesForAnAi() {
        assertType(VoiceCommand.Type.TIMER, "Timer 5 Minuten für die Kiwis");
        assertNull(parse("Was sagt der Wetterbericht"));
        assertNull(parse("Gibt es Neues"));
        assertNull(parse("Frag meine Mutter"));
    }

    @Test
    public void admitsWhatItDoesNotUnderstand() {
        assertNull(parse("Wie wird das Wetter"));
        assertNull(parse("Stell die Heizung auf 20 Grad"));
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
        assertEquals(Arrays.asList("triemer", "threema"), c.names);
    }

    private static void assertOpens(String app, String said) {
        assertType(VoiceCommand.Type.OPEN, said);
        assertEquals(said, Collections.singletonList(app), parse(said).names);
    }

    private static void assertTaps(String name, String said) {
        assertType(VoiceCommand.Type.TAP, said);
        assertEquals(said, Collections.singletonList(name), parse(said).names);
    }

    private static VoiceCommand withNumbers(String... guesses) {
        return VoiceCommand.parse(Arrays.asList(guesses), 15);
    }

    private static void assertTapsNumber(int number, String... guesses) {
        VoiceCommand c = withNumbers(guesses);
        assertNotNull(guesses[0], c);
        assertEquals(guesses[0], VoiceCommand.Type.TAP_NUMBER, c.type);
        assertEquals(guesses[0], number, c.number);
    }

    private static void assertCalls(String name, String said) {
        assertType(VoiceCommand.Type.CALL, said);
        assertEquals(said, Collections.singletonList(name), parse(said).names);
    }

    private static void assertPlays(String wish, String said) {
        assertType(VoiceCommand.Type.MUSIC_SEARCH, said);
        assertEquals(said, Collections.singletonList(wish), parse(said).names);
    }

    private static void assertAsks(Ai ai, String question, String said) {
        assertType(VoiceCommand.Type.ASK_AI, said);
        assertEquals(said, ai, parse(said).ai);
        assertEquals(said, question, parse(said).question);
    }

    private static void assertNews(Ai ai, String said) {
        assertType(VoiceCommand.Type.AI_NEWS, said);
        assertEquals(said, ai, parse(said).ai);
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
