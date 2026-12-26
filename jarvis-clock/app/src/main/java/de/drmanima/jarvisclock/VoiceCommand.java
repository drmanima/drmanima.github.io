package de.drmanima.jarvisclock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the user wants, taken from the text of a German sentence. */
final class VoiceCommand {

    enum Type { OPEN, TIMER, TIMER_STOP, LIGHT_ON, LIGHT_OFF, LOUDER, QUIETER, TIME, AGENDA, ASK_AI, AI_NEWS }

    private static final long SECOND = 1000, MINUTE = 60 * SECOND, HOUR = 60 * MINUTE;

    /** "Jarvis" is spoken with "Dsch", which speech recognition spells in many ways. */
    private static final Pattern NAME = Pattern.compile(
            "^(?:(?:hey|hi|hallo|ok|okay) )?(?:dsch|tsch|dsh|sch|sh|ch|dj|tr|j)[aeo]h?r?[vwfb][iea]ss?\\b ?");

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

    private static final Map<String, Double> NUMBERS = numbers();

    final Type type;
    /** For {@link Type#TIMER}: how long, or 0 if the user did not say. */
    final long duration;
    /** For {@link Type#OPEN}: every name the speech recognition considers possible, likeliest first. */
    final List<String> apps = new ArrayList<>();

    /** For {@link Type#ASK_AI} and {@link Type#AI_NEWS}: which one, or null for all of them. */
    final Ai ai;
    /** For {@link Type#ASK_AI}: may be empty. */
    final String question;

    private VoiceCommand(Type type, long duration) {
        this(type, duration, null, "");
    }

    private VoiceCommand(Type type, long duration, Ai ai, String question) {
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
            } else if (command.type == Type.OPEN && c.type == Type.OPEN
                    && !command.apps.contains(c.apps.get(0))) {
                command.apps.add(c.apps.get(0));
            }
        }
        return command;
    }

    private static VoiceCommand parse(String guess) {
        // First, because the question may sound like any other command.
        VoiceCommand question = question(guess.trim().replaceAll("\\s+", " "));
        if (question != null) return question;

        String said = NAME.matcher(simplify(guess)).replaceFirst("");
        for (Pattern p : OPEN) {
            Matcher m = p.matcher(said);
            if (m.find()) return open(m.group(1));
        }
        if (TIMER.matcher(said).find()) {
            return END.matcher(said).find() ? new VoiceCommand(Type.TIMER_STOP, 0)
                    : new VoiceCommand(Type.TIMER, duration(said));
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

        Type type = LIGHT.matcher(said).find()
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
        VoiceCommand c = new VoiceCommand(Type.OPEN, 0);
        c.apps.add(POLITE_END.matcher(app).replaceFirst(""));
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
    private static long duration(String said) {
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
    private static double number(String word) {
        if (word.matches("\\d{1,4}([.,]\\d{1,3})?")) return Double.parseDouble(word.replace(',', '.'));
        if (word.endsWith("einhalb")) {
            Double whole = NUMBERS.get(word.substring(0, word.length() - "einhalb".length()));
            return whole == null ? -1 : whole + 0.5;
        }
        Double number = NUMBERS.get(word);
        return number == null ? -1 : number;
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
