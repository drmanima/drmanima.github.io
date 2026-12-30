package de.drmanima.jarvisclock;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the user wants, taken from the text of a German sentence. */
final class VoiceCommand {

    enum Type { OPEN, TIMER, TIMER_STOP, LIGHT_ON, LIGHT_OFF, LOUDER, QUIETER, TIME, AGENDA, ASK_AI, AI_NEWS,
        CALL, MUSIC_PLAY, MUSIC_PAUSE, MUSIC_NEXT, MUSIC_PREVIOUS, MUSIC_SEARCH,
        TAP, SHOW_NUMBERS, TAP_NUMBER, HIDE_NUMBERS, SCROLL_DOWN, SCROLL_UP, BACK,
        REMIND, REMINDERS, FORGET, ALARM, ALARMS, ALARM_TIME }

    private static final long SECOND = 1000, MINUTE = 60 * SECOND, HOUR = 60 * MINUTE;

    /** "Jarvis" is spoken with "Dsch", which speech recognition spells in many ways. */
    private static final Pattern NAME = Pattern.compile(
            "^(?:(?:hey|hi|hallo|ok|okay) )?(?:dsch|tsch|dsh|sch|sh|ch|dj|tr|j)[aeo]h?r?[vwfb][iea]ss?\\b ?");

    private static final String PLEASE = "(?:(?:kannst|könntest|du|bitte|mal|doch|dann|jetzt|noch) )*";
    private static final String BUTTON = "(?:de[nmr] |die |das )?(?:(?:knopf|button|taste|schaltfläche) )?"
            + "(.+?)(?: (?:knopf|button|taste|schaltfläche))?";
    /** Each captures what to tap. "Tippe Hallo" would mean typing, so it needs "auf" or "an". */
    private static final Pattern[] TAP = {
            Pattern.compile("^" + PLEASE + "(?:tipp|klick|drück)(?:e|en|t)? " + PLEASE + "auf " + BUTTON + "$"),
            Pattern.compile("^" + PLEASE + "(?:klick|drück)(?:e|en|t)? " + PLEASE + BUTTON + "(?: an)?$"),
            Pattern.compile("^" + PLEASE + "tipp(?:e|en|t)? " + PLEASE + BUTTON + " an$"),
            Pattern.compile("^" + PLEASE + "(?:auf )?" + BUTTON + " (?:(?:an)?(?:tippen|klicken)|drücken)$"),
    };
    private static final Pattern NUMBER = Pattern.compile("^" + PLEASE
            + "(?:(?:tipp|klick|drück|nimm|nehm)(?:e|en|t)? )?" + PLEASE
            + "(?:auf )?(?:die |den )?(?:(?:nummer|zahl) )?(\\S+)"
            + "(?: (?:(?:an)?(?:tippen|klicken)|drücken))?$");
    private static final Pattern SHOW_NUMBERS = Pattern.compile("^" + PLEASE + "(?:zeige?n? )?"
            + "(?:(?:mir|mal|bitte|die|alle) )*(?:nummern?|zahlen)(?: (?:an|zeigen|anzeigen|einblenden))?$");
    private static final Pattern HIDE_NUMBERS = Pattern.compile(
            "\\b(?:nummern?|zahlen) (?:weg|aus|ausblenden|verstecken)$");
    /** Only while there are numbers. */
    private static final Pattern DONE = Pattern.compile("^(?:(?:ok|okay|danke|ich bin|jetzt) )*"
            + "(?:fertig|danke|stopp?|ende|beenden?|abbrechen|schluss|genug|nichts)$");
    private static final String SCROLL = "^(?:(?:bitte|mal|noch|wieder|weiter|etwas|ein|bisschen|stück"
            + "|ganz|geh|gehe|scrolle?|blättere?|nach) )*";
    private static final Pattern SCROLL_DOWN = Pattern.compile(
            SCROLL + "(?:runter|herunter|hinunter|unten)(?: ?(?:scrollen|blättern))?$");
    private static final Pattern SCROLL_UP = Pattern.compile(
            SCROLL + "(?:hoch|rauf|herauf|hinauf|oben)(?: ?(?:scrollen|blättern))?$");
    private static final Pattern BACK = Pattern.compile(
            "^(?:(?:bitte|mal|wieder|geh|gehe|eins|einmal|einen|schritt) )*zurück$");

    private static final String FILLERS = "(?:(?:kannst|könntest|du|bitte|mal|mir|doch|jetzt"
            + "|der|die|das|den|meine?n?|app) )*";
    /** Each captures the name of the app. Not \b before an umlaut: Java and Android disagree on it. */
    private static final Pattern[] OPEN = {
            Pattern.compile("(?:^| )öffne " + FILLERS + "(.+)"),
            Pattern.compile("^" + FILLERS + "(.+) öffnen\\b"),
            Pattern.compile("\\bmache? " + FILLERS + "(.+) auf$"),
    };
    private static final Pattern START = Pattern.compile("\\bstarte? " + FILLERS + "(.+)");
    private static final Pattern POLITE_END = Pattern.compile("(?: (?:app|bitte|mal|jetzt))+$");

    private static final String WHOM = "(?:(?:kannst|könntest|du|bitte|mal|mir|doch|jetzt|bei|der|die|das"
            + "|de[mn]|meine?[mnr]?|unsere?[mnr]?) )*";
    /** Each captures who to call. */
    private static final Pattern[] CALL = {
            Pattern.compile("(?:^| )rufe? " + WHOM + "(.+) (?:an|zurück)$"),
            Pattern.compile("^" + WHOM + "(.+) (?:an|zurück)rufen$"),
            Pattern.compile("(?:^| )telefonieren? mit " + WHOM + "(.+)"),
            Pattern.compile("(?:^| )wähle (?:die nummer )?(?:von )?" + WHOM + "(.+)"),
    };

    private static final String MUSIC = "(?:musik|wiedergabe|lied|song|titel|spotify|podcast|hörbuch)";
    private static final String TRACK = "(?:lied|song|titel|track|stück)";
    private static final Pattern NEXT = Pattern.compile("(?:^| )nächste[nrs]? " + TRACK + "\\b"
            + "|" + TRACK + " überspringen|^überspringe?n?$|^skip$");
    private static final Pattern PREVIOUS = Pattern.compile("\\b(?:letzte|vorherige|vorige)[nrs]? "
            + TRACK + "\\b|\\b" + TRACK + " zurück$");
    private static final Pattern PAUSE = Pattern.compile("^(?:pause|pausieren?|stopp?)$"
            + "|\\b" + MUSIC + " (?:.* )?(?:aus|stopp?|stoppen|pause|pausieren|anhalten|beenden"
            + "|ausschalten|ausmachen)$"
            + "|^(?:stoppe?|pausiere?|beende|halte?) (?:.* )?" + MUSIC + "(?: an)?$");
    private static final Pattern PLAY = Pattern.compile("^(?:play|abspielen|weiter|weiterspielen"
            + "|fortsetzen|(?:spiele?|mache?) weiter)$"
            + "|\\b" + MUSIC + " (?:.* )?(?:an|weiter|abspielen|weiterspielen|starten|fortsetzen"
            + "|anmachen|einschalten)$"
            + "|^(?:starte?|spiele?) (?:(?:mal|etwas|die|meine) )*(?:musik|wiedergabe)$");
    private static final String WISH = "(?:(?:mir|mal|nochmal|bitte|doch|jetzt|etwas|was|von|das lied"
            + "|den song|den titel|(?:musik|lieder|songs) von) )*(.+?)";
    /** Each captures what to play. */
    private static final Pattern[] SEARCH = {
            Pattern.compile("^(?:(?:kannst|könntest|du|bitte) )*spiele? " + WISH + "(?: ab)?$"),
            Pattern.compile("^(?:(?:kannst|könntest|du|bitte) )*" + WISH + " (?:ab)?spielen$"),
    };
    /** "Öffne Spotify und spiel ..." */
    private static final Pattern OPEN_AND_SEARCH = Pattern.compile(
            "(?:^| )(?:öffne|starte?) (.+?) und spiele? " + WISH + "(?: ab)?$");

    private static final String POLITE = "(?:(?:bitte|doch|mal|jetzt|an|die|den|meine?n?) )*";
    /** What follows the name of an AI: the question. */
    private static final String QUESTION = "\\b(?:[ ,:.]+(?:bitte|doch|mal)\\b)*[ ,:.!?-]*(.*)$";
    /** For each AI, in the order of {@link Ai#values}. They get the original sentence. */
    private static final Pattern[] ASK = patterns("(?:^|[ ,.!])frage? " + POLITE + "(?:%s)" + QUESTION);
    private static final Pattern[] CAN_YOU_ASK =
            patterns("(?:^|[ ,.!])(?:%s) " + POLITE + "fragen" + QUESTION);
    private static final Pattern[] AI = patterns("\\b(?:%s)\\b");
    private static final Pattern ANY_AI = Pattern.compile("\\b(?:k ?i ?s?|kies|kiez|kais)\\b");
    private static final Pattern NEWS = Pattern.compile("\\b(?:sagt|sagen|gesagt|neues|neuigkeiten"
            + "|antwort|antwortet|geantwortet|fertig|schreibt|geschrieben|meldet|melden|gemeldet"
            + "|nachricht|nachrichten|mitteilung|mitteilungen)\\b");

    private static final Pattern TIMER = Pattern.compile("\\b(?:timer|teimer|taimer|countdown)\\b");
    private static final Pattern END = Pattern.compile("\\b(?:stopp?e?|stoppen|beenden?|ende|aus"
            + "|ausschalten|ausmachen|abbrechen|löschen?)\\b");
    private static final Pattern LIGHT = Pattern.compile("\\b(?:licht|lampe|taschenlampe)\\b");
    private static final Pattern OFF = Pattern.compile("\\b(?:aus|ausschalten|ausmachen)\\b");
    private static final Pattern LOUDER = Pattern.compile("\\blauter\\b");
    private static final Pattern QUIETER = Pattern.compile("\\bleiser\\b");
    private static final Pattern TIME = Pattern.compile("\\bwie spät\\b|\\bwie ?viel uhr\\b|\\buhrzeit\\b");
    private static final Pattern AGENDA = Pattern.compile("\\bsteht\\b.*\\ban\\b|\\btermine?\\b");

    private static final String ASK_TO = "^(?:(?:kannst|könntest|würdest|du|bitte|mal|doch|dann|jetzt|noch) )*";
    private static final String ANYTHING = "(?:.* )?", END_OF_WORD = "(?: |$)";
    private static final String ERASE = "(?:löschen|entfernen|streichen|stornieren|vergessen)";
    private static final Pattern FORGET = Pattern.compile(
            ASK_TO + "(?:lösche?|vergiss|vergesse?|entferne?|streiche?|storniere?) " + ANYTHING
            + "erinnerung(?:en)?" + END_OF_WORD
            + "|" + ASK_TO + "mache? " + ANYTHING + "erinnerung(?:en)? (?:weg|aus)$"
            // Unlike "Erinnerung um 9 Uhr Fotos löschen"
            + "|" + ASK_TO + "(?:(?:die|meine|alle|letzte|den|eine) )*erinnerung(?:en)?"
            + "(?: (?:an|für|wegen) .+| (?:um|von) \\S+(?: uhr)?(?: \\d+)?)? " + ERASE + "$");
    private static final Pattern REMIND = Pattern.compile(
            ASK_TO + "erinner(?:e|n|st)? (?:(?:du|bitte|mal|doch) )*(?:mich|uns)" + END_OF_WORD
            + "|" + ASK_TO + "(?:mich|uns) " + ANYTHING + "erinnern" + END_OF_WORD
            + "|" + ASK_TO + "(?:ich brauche|(?:stell|mach|setz|erstell|leg|gib|trag|richt)(?:e|en)?) " + ANYTHING
            + "erinnerung" + END_OF_WORD
            + "|" + ASK_TO + "(?:(?:mir|uns|eine|neue|die) )*erinnerung" + END_OF_WORD
            + "|" + ASK_TO + "(?:sag|gib)(?:e|en)? (?:(?:du|bitte|mal|doch) )*(?:mir|uns) " + ANYTHING + "bescheid"
            + END_OF_WORD
            + "|" + ASK_TO + "(?:mir|uns) " + ANYTHING + "bescheid (?:sagen|geben)" + END_OF_WORD);
    private static final Pattern REMINDERS = Pattern.compile(
            ASK_TO + "(?:(?:welche|zeige?|lies|lese|sage?|nenne?|was|wann|habe?|gibt|gibst|meine|wie ?viele"
            + "|mir|die|alle) " + ANYTHING + ")?erinnerungen" + END_OF_WORD
            + "|" + ASK_TO + "(?:welche|zeige?|lies|was|wann|habe?|gibt) " + ANYTHING + "erinnerung" + END_OF_WORD
            + "|^(?:an was|woran|wann) " + ANYTHING + "erinner");
    private static final Pattern ALARMS = Pattern.compile(
            ASK_TO + "(?:zeige?|lösche?|entferne?|stoppe?|beende|deaktiviere?|welche|meine) " + ANYTHING
            + "wecker" + END_OF_WORD
            + "|" + ASK_TO + ANYTHING + "wecker " + ANYTHING + "(?:aus|ab|stopp|ausschalten|ausmachen|ausstellen"
            + "|abstellen|abschalten|stoppen|deaktivieren|zeigen|anzeigen|" + ERASE + ")$");
    private static final Pattern ALARM_TIME = Pattern.compile("^(?:wann|(?:um|auf) wie ?viel uhr|ist|habe?) "
            + ANYTHING + "(?:wecker|weckst)" + END_OF_WORD);
    private static final Pattern ALARM = Pattern.compile(
            ASK_TO + "wecke? (?:(?:du|bitte|mal|doch) )*(?:mich|uns)" + END_OF_WORD
            + "|" + ASK_TO + "(?:mich|uns) " + ANYTHING + "(?:auf)?wecken" + END_OF_WORD
            // "Mach den Wecker auf" opens the app.
            + "|" + ASK_TO + "(?:stell|mach|setz|aktivier|richt)(?:e|en)? " + ANYTHING + "wecker(?! auf$)"
            + END_OF_WORD
            + "|" + ASK_TO + "(?:(?:mir|den|einen|neuen|meinen) )*wecker" + END_OF_WORD);

    private static final Map<String, Double> NUMBERS = numbers();

    private static final Set<Type> HAS_NAMES = EnumSet.of(Type.OPEN, Type.CALL, Type.TAP,
            Type.REMIND, Type.FORGET, Type.ALARM);

    final Type type;
    /** For {@link Type#TIMER}: how long, or 0 if the user did not say. */
    final long duration;
    /**
     * For {@link Type#OPEN}, {@link Type#CALL} and {@link Type#TAP}: every name the speech recognition considers
     * possible, likeliest first. For {@link Type#MUSIC_SEARCH}: what to play, maybe followed by
     * "auf" and the app to use. For {@link Type#REMIND}, {@link Type#FORGET} and {@link Type#ALARM}: the
     * whole sentences as they were said.
     */
    final List<String> names = new ArrayList<>();

    /** For {@link Type#TAP_NUMBER}: may be higher than any number on the screen. */
    final int number;

    /** For {@link Type#ASK_AI} and {@link Type#AI_NEWS}: which one, or null for all of them. */
    final Ai ai;
    /** For {@link Type#ASK_AI}: may be empty. */
    final String question;

    private VoiceCommand(Type type, long duration) {
        this(type, duration, null, "");
    }

    private VoiceCommand(Type type, long duration, Ai ai, String question) {
        this(type, duration, ai, question, 0);
    }

    private VoiceCommand(Type type, long duration, Ai ai, String question, int number) {
        this.number = number;
        this.type = type;
        this.duration = duration;
        this.ai = ai;
        this.question = question;
    }

    /**
     * @param guesses what the user may have said, likeliest first
     * @return the first guess that makes sense, or null
     */
    static VoiceCommand parse(List<String> guesses) {
        VoiceCommand command = null;
        for (String guess : guesses) {
            VoiceCommand c = parse(guess);
            if (c == null) continue;
            if (command == null) {
                command = c;
            } else if (HAS_NAMES.contains(command.type) && c.type == command.type
                    && !command.names.contains(c.names.get(0))) {
                command.names.add(c.names.get(0));
            }
        }
        return command;
    }

    /**
     * For the time in which numbers are on the screen: the user may just say one of them.
     *
     * @param count how many numbers there are
     */
    static VoiceCommand parse(List<String> guesses, int count) {
        int tooHigh = 0;
        for (String guess : guesses) {
            String said = clean(guess);
            if (DONE.matcher(said).find()) return new VoiceCommand(Type.HIDE_NUMBERS, 0);
            Matcher m = NUMBER.matcher(said);
            int number = m.find() ? (int) number(m.group(1)) : 0;
            if (number > 0 && number <= count) return tapNumber(number);
            if (number > 0 && tooHigh == 0) tooHigh = number;
        }
        return tooHigh > 0 ? tapNumber(tooHigh) : parse(guesses);
    }

    private static VoiceCommand tapNumber(int number) {
        return new VoiceCommand(Type.TAP_NUMBER, 0, null, "", number);
    }

    /** Without the clock's name and what is only polite. */
    private static String clean(String guess) {
        String said = NAME.matcher(simplify(guess)).replaceFirst("");
        return POLITE_END.matcher(said).replaceFirst("");
    }

    private static VoiceCommand parse(String guess) {
        // First, because the question may sound like any other command.
        VoiceCommand question = question(guess.trim().replaceAll("\\s+", " "));
        if (question != null) return question;

        String said = clean(guess);
        // So may what the user wants to be reminded of, and the name of a button.
        Type reminder = FORGET.matcher(said).find() ? Type.FORGET
                : REMIND.matcher(said).find() ? Type.REMIND
                : REMINDERS.matcher(said).find() ? Type.REMINDERS
                : ALARMS.matcher(said).find() ? Type.ALARMS
                : ALARM_TIME.matcher(said).find() ? Type.ALARM_TIME
                : ALARM.matcher(said).find() ? Type.ALARM
                : null;
        if (reminder != null) return named(reminder, guess.trim());
        for (Pattern p : TAP) {
            Matcher m = p.matcher(said);
            if (m.find()) return named(Type.TAP, m.group(1));
        }
        Matcher both = OPEN_AND_SEARCH.matcher(said);
        if (both.find()) return named(Type.MUSIC_SEARCH, both.group(2) + " auf " + both.group(1));
        for (Pattern p : OPEN) {
            Matcher m = p.matcher(said);
            if (m.find()) return open(m.group(1));
        }
        for (Pattern p : CALL) {
            Matcher m = p.matcher(said);
            if (m.find()) return named(Type.CALL, m.group(1));
        }
        if (TIMER.matcher(said).find()) {
            return END.matcher(said).find() ? new VoiceCommand(Type.TIMER_STOP, 0)
                    : new VoiceCommand(Type.TIMER, duration(said));
        }
        Type music = NEXT.matcher(said).find() ? Type.MUSIC_NEXT
                : PREVIOUS.matcher(said).find() ? Type.MUSIC_PREVIOUS
                : PAUSE.matcher(said).find() ? Type.MUSIC_PAUSE
                : PLAY.matcher(said).find() ? Type.MUSIC_PLAY
                : null;
        if (music != null) return new VoiceCommand(music, 0);
        for (Pattern p : SEARCH) {
            Matcher m = p.matcher(said);
            if (m.find()) return named(Type.MUSIC_SEARCH, m.group(1));
        }
        Matcher start = START.matcher(said);
        if (start.find()) return open(start.group(1));
        if (NEWS.matcher(said).find()) {
            List<Ai> named = new ArrayList<>();
            for (Ai ai : Ai.values()) {
                if (AI[ai.ordinal()].matcher(said).find()) named.add(ai);
            }
            if (named.size() == 1) return new VoiceCommand(Type.AI_NEWS, 0, named.get(0), "");
            if (!named.isEmpty() || ANY_AI.matcher(said).find()) {
                return new VoiceCommand(Type.AI_NEWS, 0, null, "");
            }
        }

        Type type = SHOW_NUMBERS.matcher(said).find() ? Type.SHOW_NUMBERS
                : HIDE_NUMBERS.matcher(said).find() ? Type.HIDE_NUMBERS
                : SCROLL_DOWN.matcher(said).find() ? Type.SCROLL_DOWN
                : SCROLL_UP.matcher(said).find() ? Type.SCROLL_UP
                : BACK.matcher(said).find() ? Type.BACK
                : LIGHT.matcher(said).find()
                        ? OFF.matcher(said).find() ? Type.LIGHT_OFF : Type.LIGHT_ON
                : LOUDER.matcher(said).find() ? Type.LOUDER
                : QUIETER.matcher(said).find() ? Type.QUIETER
                : TIME.matcher(said).find() ? Type.TIME
                : AGENDA.matcher(said).find() ? Type.AGENDA
                : null;
        return type == null ? null : new VoiceCommand(type, 0);
    }

    /** The question keeps its spelling, as the AI is going to read it. */
    private static VoiceCommand question(String said) {
        for (Pattern[] ask : new Pattern[][]{ASK, CAN_YOU_ASK}) {
            for (Ai ai : Ai.values()) {
                Matcher m = ask[ai.ordinal()].matcher(said);
                if (!m.find()) continue;
                String q = m.group(1);
                if (!q.isEmpty()) q = q.substring(0, 1).toUpperCase(Locale.GERMAN) + q.substring(1);
                return new VoiceCommand(Type.ASK_AI, 0, ai, q);
            }
        }
        return null;
    }

    /** @param pattern with %s in place of the AI's name */
    private static Pattern[] patterns(String pattern) {
        Pattern[] patterns = new Pattern[Ai.values().length];
        for (Ai ai : Ai.values()) {
            patterns[ai.ordinal()] = Pattern.compile(pattern.replace("%s", ai.spoken),
                    Pattern.CASE_INSENSITIVE);
        }
        return patterns;
    }

    private static VoiceCommand open(String app) {
        return named(Type.OPEN, POLITE_END.matcher(app).replaceFirst(""));
    }

    private static VoiceCommand named(Type type, String name) {
        VoiceCommand c = new VoiceCommand(type, 0);
        c.names.add(name);
        return c;
    }

    /** Lower case and single spaces, without punctuation except in "1,5". */
    private static String simplify(String text) {
        return text.toLowerCase(Locale.GERMAN)
                .replaceAll("(\\d) ?½", "$1,5")
                .replace("½", "0,5")
                .replaceAll("(?<!\\d)[.,]|[.,](?!\\d)|[^\\p{L}\\p{N}.,&+]", " ")
                .replaceAll(" +", " ")
                .trim();
    }

    /** Adds up "eine Stunde und 30 Minuten". A number without a unit means the next smaller one. */
    static long duration(String said) {
        double total = 0;
        double amount = -1;
        long nextUnit = MINUTE;
        boolean article = false;
        for (String word : said.replace("ß", "ss").split(" ")) {
            double number = number(word);
            long unit = unit(word);
            if (number >= 0) {
                amount = number;
                article = word.matches("ein(e[nr]?)?");
            } else if (unit > 0 && (amount >= 0 || word.contains("viertel"))) {
                total += unit * (amount >= 0 ? amount : 1);
                amount = -1;
                nextUnit = unit == HOUR ? MINUTE : SECOND;
            }
        }
        // The "einen" in "einen Timer" is no number.
        if (amount >= 0 && !article) total += amount * nextUnit;
        return Math.round(total);
    }

    private static long unit(String word) {
        if (word.startsWith("dreiviertelstunde")) return 45 * MINUTE;
        if (word.startsWith("viertelstunde")) return 15 * MINUTE;
        if (word.startsWith("stunde") || word.equals("std") || word.equals("h")) return HOUR;
        if (word.startsWith("minute") || word.equals("min")) return MINUTE;
        if (word.startsWith("sekunde") || word.equals("sek")) return SECOND;
        return 0;
    }

    /** The value of a number in digits or words, or -1. */
    static double number(String word) {
        if (word.matches("\\d{1,4}([.,]\\d{1,3})?")) return Double.parseDouble(word.replace(',', '.'));
        if (word.endsWith("einhalb")) {
            Double whole = NUMBERS.get(word.substring(0, word.length() - "einhalb".length()));
            return whole == null ? -1 : whole + 0.5;
        }
        Double number = NUMBERS.get(word);
        return number == null ? -1 : number;
    }

    /** A pattern for whole numbers in digits or words, but not for "ein", which is mostly an article. */
    static String integers() {
        List<String> words = new ArrayList<>();
        for (Map.Entry<String, Double> n : NUMBERS.entrySet()) {
            if (n.getValue() % 1 == 0 && !n.getKey().matches("ein(e[nr]?)?")) words.add(n.getKey());
        }
        words.sort((a, b) -> b.length() - a.length());
        return "(?:\\d{1,3}|" + String.join("|", words).replace("ss", "(?:ss|ß)") + ")";
    }

    private static Map<String, Double> numbers() {
        Map<String, Double> numbers = new HashMap<>();
        String[] small = ("null ein zwei drei vier fünf sechs sieben acht neun zehn elf zwölf dreizehn"
                + " vierzehn fünfzehn sechzehn siebzehn achtzehn neunzehn").split(" ");
        String[] tens = "zwanzig dreissig vierzig fünfzig sechzig siebzig achtzig neunzig".split(" ");
        for (int i = 0; i < small.length; i++) numbers.put(small[i], (double) i);
        for (int t = 0; t < tens.length; t++) {
            double value = 20 + 10 * t;
            numbers.put(tens[t], value);
            for (int i = 1; i < 10; i++) numbers.put(small[i] + "und" + tens[t], value + i);
        }
        for (String one : "eins eine einen einer".split(" ")) numbers.put(one, 1.0);
        for (String half : "halb halbe halben".split(" ")) numbers.put(half, 0.5);
        numbers.put("anderthalb", 1.5);
        numbers.put("viertel", 0.25);
        numbers.put("dreiviertel", 0.75);
        return numbers;
    }
}
