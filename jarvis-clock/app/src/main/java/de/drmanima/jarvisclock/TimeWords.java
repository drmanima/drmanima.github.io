package de.drmanima.jarvisclock;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds out when something is meant to happen: "morgen um halb vier", "in 20 Minuten".
 *
 * <p>All patterns get lower-case text. They avoid \b, as Java and Android disagree on it next to umlauts.
 */
final class TimeWords {

    private static final int HOUR = 60, HALF_DAY = 12 * HOUR, DAY = 24 * HOUR;
    /** For "morgen" and the like without a time. */
    private static final int DEFAULT_HOUR = 9;
    /** "Um 3" is in the afternoon, "um 6" is not. */
    private static final int EARLIEST = 6 * HOUR;

    /** Start and end of a word. */
    private static final String L = "(?<![\\p{L}\\p{N}])", R = "(?![\\p{L}\\p{N}])";
    private static final String INT = VoiceCommand.integers();
    private static final String ABOUT = "(?:(?:so|etwa|ungefähr|circa|ca\\.?|genau|punkt|rund|spätestens) )*";
    private static final String AT = "(?:(?:um|auf|für|gegen|ab) )?" + ABOUT;
    private static final String MEASURE = "(?! ?(?:%|€|(?:min|minuten?|std|stunden?|sekunden?|tagen?|wochen?"
            + "|monaten?|jahren?|euro|cent|prozent|grad|kilo|kilogramm|gramm|kilometer|meter|liter|mal"
            + "|personen|leute)" + R + "))";

    /** Each captures hour and minute, the minute may be missing. */
    private static final Pattern DIGITS = Pattern.compile(
            L + "(" + AT + ")(\\d{1,2})([:.])(\\d{2})( uhr)?" + R + "(?!\\.\\d|\\.? ?(?:€|euro|prozent|%))");
    private static final Pattern O_CLOCK = Pattern.compile(
            L + AT + "(" + INT + "|ein) uhr" + R + "(?: (" + INT + ")" + R + MEASURE + ")?");
    private static final Pattern HALF = Pattern.compile(
            L + AT + "(halb|viertel|dreiviertel|drei viertel) (" + INT + ")(?: uhr)?" + R);
    private static final Pattern BEFORE_AFTER = Pattern.compile(L + AT + "(viertel|" + INT + ")(?: minuten?)?"
            + " (vor|nach) (halb )?(" + INT + ")(?:[:.](\\d{2}))?(?: uhr)?" + R + "(?![:.]\\d)" + MEASURE);
    private static final Pattern AT_HOUR = Pattern.compile(
            L + "(?:um|gegen) " + ABOUT + "(" + INT + ")" + R + "(?![:.,]\\d)" + MEASURE);
    /** "Für 9" may just as well be a number of things. */
    private static final Pattern FOR_HOUR = Pattern.compile(L + "(?:auf|für|ab) " + ABOUT + "(" + INT + ")" + R
            + "(?=[.,!?]?$|[,!?]? (?:ein|einstellen|stellen|setzen|an|daran|dass|bitte|heute|morgen|übermorgen"
            + "|am|früh|morgens|vormittags|nachmittags|abends)" + R + ")");
    private static final Pattern ONLY_HOUR = Pattern.compile(L + "(" + INT + ")" + R + "(?=[.!?]?$"
            + "| (?:stellen|heute|morgen|übermorgen|am|früh|morgens|nachmittags|abends)" + R + ")");
    private static final Pattern MIDNIGHT = Pattern.compile(L + "(?:um |ab )?mitternachts?" + R);

    private static final String AMOUNT = "(?:\\d{1,4}(?:[.,]\\d{1,2})?|eine[rn]?|halbe[nr]?|dreiviertel|viertel"
            + "|anderthalb|\\p{L}{2,8}einhalb|" + INT + ")";
    private static final String SPAN = "(?:" + AMOUNT + " ){1,2}(?:(?:dreiviertel|viertel)?stunden?|std|h"
            + "|minuten?|min|sekunden?|sek)" + R;
    private static final String SPANS = ABOUT + "(" + SPAN + "(?:,? (?:und )?" + SPAN + ")*)";
    private static final Pattern IN = Pattern.compile(L + "in " + SPANS);
    private static final Pattern IN_OR_ON = Pattern.compile(L + "(?:in|auf|für|nach) " + SPANS);

    private static final String PART = "(?:früh|morgen|vormittag|mittag|nachmittag|abend|nacht)";
    private static final Pattern PART_AFTER_TIME = Pattern.compile("^ (?:(?:am|in der) )?(früh|morgens?"
            + "|vormittags?|mittags?|nachmittags?|abends?|nachts?)" + R);
    private static final Pattern ONLY_PART = Pattern.compile(L + "(?:am (morgen|vormittag|mittag|nachmittag|abend)"
            + "|(morgens|vormittags|mittags|nachmittags|abends|nachts)|in der (früh|nacht))" + R);

    private static final String WEEKDAY = "(montag|dienstag|mittwoch|donnerstag|freitag|samstag|sonnabend|sonntag)";
    private static final List<String> WEEKDAYS = Arrays.asList("montag", "dienstag", "mittwoch", "donnerstag",
            "freitag", "samstag", "sonntag");
    private static final List<String> MONTHS = Arrays.asList("januar", "februar", "märz", "april", "mai", "juni",
            "juli", "august", "september", "oktober", "november", "dezember");
    private static final String ON = "(?:(?:für|ab|auf|am|den|diese[nr]?|nächste[nr]?|kommende[nr]?) )*";

    private static final Pattern NEAR_DAY = Pattern.compile(
            L + "(?:(?:für|ab|auf) )?(heute|übermorgen|(?<!am )morgen)(?: (" + PART + "))?" + R);
    private static final Pattern NEXT_WEEK = Pattern.compile(L + "(?:(?:für|ab|auf) )?nächste[rn]? woche"
            + "(?: (?:am )?" + WEEKDAY + "(?: ?(" + PART + "))?)?" + R);
    private static final Pattern ON_WEEKDAY = Pattern.compile(
            L + ON + WEEKDAY + "(?: ?(" + PART + "))?( nächste[rn]? woche)?" + R);
    private static final Pattern DATE = Pattern.compile(L + ON + "(\\d{1,2})(?:\\. ?| )("
            + String.join("|", MONTHS) + ")(?: (\\d{4}))?" + R);
    private static final Pattern SHORT_DATE = Pattern.compile(
            L + "(?:" + ON + "(\\d{1,2})\\. ?(\\d{1,2})\\.(\\d{4}|\\d{2})?|am (\\d{1,2})\\.(\\d{1,2}))" + R);
    private static final Pattern IN_DAYS = Pattern.compile(L + "in " + ABOUT + "(einem|einer|" + INT
            + ") (tag|woche|monat|jahr)(?:en|e|n)?" + R);

    private static final Pattern REPEATS = Pattern.compile(L + "(?:täglich|wöchentlich|monatlich|jährlich"
            + "|stündlich|werktags|wochentags|(?:mon|diens|donners|frei|sams|sonn)tags|mittwochs"
            + "|jede[nrs]? (?:\\p{L}+ )?(?:(?:werk)?tag|woche|monat|jahr|(?:halbe )?stunde|minute|" + PART + "|"
            + WEEKDAY + "\\p{L}*)|alle (?:\\p{L}+ |\\d+ )?(?:minuten|stunden|tage|wochen|monate|jahre))" + R);

    /** What follows is not about the time any more, if there already was one. */
    private static final Pattern CONTENT = Pattern.compile(L + "(?:dass|daran|das ich)" + R);

    private enum Part {
        MORNING(8), FORENOON(10), NOON(12), AFTERNOON(15), EVENING(19), NIGHT(22);

        final int usual;

        Part(int usual) {
            this.usual = usual * HOUR;
        }

        static Part of(String word) {
            return word == null ? null
                    : word.startsWith("früh") || word.startsWith("morgen") ? MORNING
                    : word.startsWith("vormittag") ? FORENOON
                    : word.startsWith("mittag") ? NOON
                    : word.startsWith("nachmittag") ? AFTERNOON
                    : word.startsWith("abend") ? EVENING : NIGHT;
        }

        /** @param minutes since midnight as said, for which "8" may also mean 20:00 */
        int place(int minutes) {
            switch (this) {
                case NOON: return minutes < 5 * HOUR ? minutes + HALF_DAY : minutes;
                case AFTERNOON: return minutes < HALF_DAY ? minutes + HALF_DAY : minutes;
                case EVENING: return minutes + HALF_DAY;
                case NIGHT: return minutes >= 8 * HOUR ? minutes + HALF_DAY : minutes;
                default: return minutes;
            }
        }
    }

    /** Something that was found in the sentence. */
    private static class Found {
        final int start;
        int end;

        Found(int start, int end) {
            this.start = start;
            this.end = end;
        }
    }

    private static final class Clock extends Found {
        /** Since midnight, or -1 for {@link #span}. */
        int minutes = -1;
        /** Whether it may also be 12 hours later. */
        boolean vague;
        /** "Halb eins", which may as well be half an hour after midnight. */
        boolean pastTwelve;
        long span;

        Clock(Matcher m) {
            super(m.start(), m.end());
        }
    }

    private static final class Day extends Found {
        /** Null if there is no such day. */
        LocalDate date;
        Part part;
        boolean isWeekday, isDate, isJustToday;

        Day(Matcher m) {
            super(m.start(), m.end());
        }
    }

    /** When it is meant to happen, or null if the sentence does not say. May be over. */
    final LocalDateTime at;
    /** The sentence without the time. */
    final String rest;
    /** Whether it is meant to happen again and again. */
    final boolean repeats;
    /** From now on in milliseconds, or 0 if the user named a time of day. */
    private final long span;

    /** "Um 3" means the afternoon. */
    static TimeWords ofReminder(String sentence, LocalDateTime now) {
        return new TimeWords(sentence, now, false);
    }

    /** "Um 5" means the morning. */
    static TimeWords ofAlarm(String sentence, LocalDateTime now) {
        return new TimeWords(sentence, now, true);
    }

    private TimeWords(String sentence, LocalDateTime now, boolean alarm) {
        String text = sentence.trim().replaceAll("\\s+", " ")
                .replaceAll("(\\d) ?½", "$1,5").replace("½", "0,5");
        String low = lower(text);

        Clock clock = clock(low, alarm);
        Matcher content = CONTENT.matcher(low);
        if (content.find() && clock != null && clock.start < content.start()) {
            low = low.substring(0, content.start());
        }
        List<Found> used = new ArrayList<>();
        if (clock != null) used.add(clock);

        Day day = day(low, clock, now.toLocalDate(), used);
        Part part = day == null ? null : day.part;
        if (clock != null && clock.minutes >= 0) {
            Matcher m = PART_AFTER_TIME.matcher(low.substring(clock.end));
            // "Um 9 morgen" means tomorrow.
            if (m.find() && !(m.group(1).equals("morgen") && m.group().equals(" morgen"))) {
                part = Part.of(m.group(1));
                clock.end += m.end();
            }
        }
        if (part == null) {
            Matcher m = ONLY_PART.matcher(low);
            if (m.find()) {
                part = Part.of(m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3));
                used.add(new Found(m.start(), m.end()));
            }
        }

        repeats = REPEATS.matcher(low).find();
        span = clock == null ? 0 : clock.span;
        at = at(now, clock, day, part, alarm);
        rest = without(text, used);
    }

    /** @param now in milliseconds, the same moment the sentence was read for */
    long millis(long now) {
        // Stays right in the night in which the clocks change.
        return span > 0 ? now + span : at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private static LocalDateTime at(LocalDateTime now, Clock clock, Day day, Part part, boolean alarm) {
        if (day != null && day.date == null) return null;
        if (clock != null && clock.span > 0) return now.plus(clock.span, ChronoUnit.MILLIS);

        LocalDateTime today = now.toLocalDate().atStartOfDay();
        boolean anyDay = day == null;
        boolean isToday = !anyDay && day.date.equals(now.toLocalDate());
        LocalDateTime start = anyDay ? today : day.date.atStartOfDay();

        int minutes;
        if (clock == null) {
            if (alarm || part == null && (anyDay || day.isJustToday)) return null;
            minutes = part == null ? DEFAULT_HOUR * HOUR : part.usual;
        } else {
            minutes = clock.minutes;
            if (clock.vague && part != null) {
                minutes = part.place(minutes);
                boolean night = part == Part.NIGHT && minutes < 8 * HOUR;
                // "Heute Nacht um 3" is after midnight.
                if (night && !anyDay && !(isToday && start.plusMinutes(minutes).isAfter(now))) minutes += DAY;
            } else if (clock.vague) {
                boolean midnight = alarm && anyDay && clock.pastTwelve;
                if (midnight) minutes -= HALF_DAY;
                if (!alarm && minutes < EARLIEST) minutes += HALF_DAY;
                boolean twiceADay = minutes < HALF_DAY && (isToday || anyDay && !alarm || midnight);
                if (twiceADay && !start.plusMinutes(minutes).isAfter(now)
                        && start.plusMinutes(minutes + HALF_DAY).isAfter(now)) {
                    minutes += HALF_DAY;
                }
            }
        }
        LocalDateTime at = start.plusMinutes(minutes);
        return anyDay && !at.isAfter(now) ? at.plusDays(1) : at;
    }

    /** The first time of day or span of time in the sentence. */
    private static Clock clock(String low, boolean alarm) {
        Clock first = null;
        Matcher m = (alarm ? IN_OR_ON : IN).matcher(low);
        if (m.find()) {
            Clock c = new Clock(m);
            c.span = VoiceCommand.duration(m.group(1).replaceAll(",(?!\\d)", ""));
            if (c.span > 0) first = c;
        }
        m = DIGITS.matcher(low);
        while (m.find()) {
            // "2.50" is only a time if something says so, and "20.10." is a date.
            if (m.group(3).equals(".") && (m.group(1).isEmpty() && m.group(5) == null
                    || low.startsWith(".", m.end()))) continue;
            first = earlier(first, clock(m, number(m.group(2)), 0, Integer.parseInt(m.group(4)),
                    m.group(2).startsWith("0")));
        }
        m = O_CLOCK.matcher(low);
        while (m.find()) {
            int minute = m.group(2) == null ? 0 : number(m.group(2));
            Clock c = clock(m, m.group(1).equals("ein") ? 1 : number(m.group(1)), 0, minute,
                    m.group(1).startsWith("0"));
            // "Um 9 Uhr 2 Liter Milch": nobody says such minutes before anything but the rest of the frame.
            if (c != null && m.group(2) != null && !mayBeMinute(minute, low.substring(m.end()))) {
                c.minutes -= minute;
                c.end = m.start(2) - 1;
            }
            first = earlier(first, c);
        }
        m = HALF.matcher(low);
        while (m.find()) {
            String fraction = m.group(1);
            first = earlier(first, clock(m, number(m.group(2)), -1,
                    fraction.equals("halb") ? 30 : fraction.equals("viertel") ? 15 : 45, false));
        }
        m = BEFORE_AFTER.matcher(low);
        while (m.find()) {
            int distance = m.group(1).equals("viertel") ? 15 : number(m.group(1));
            int minute = (m.group(3) == null ? 0 : -30) + (m.group(5) == null ? 0 : Integer.parseInt(m.group(5)));
            if (distance > 59) continue;
            first = earlier(first, clock(m, number(m.group(4)), 0,
                    minute + (m.group(2).equals("vor") ? -distance : distance), false));
        }
        for (Pattern p : alarm ? new Pattern[]{AT_HOUR, FOR_HOUR, ONLY_HOUR} : new Pattern[]{AT_HOUR, FOR_HOUR}) {
            m = p.matcher(low);
            while (m.find()) {
                first = earlier(first, clock(m, number(m.group(1)), 0, 0, m.group(1).startsWith("0")));
            }
        }
        m = MIDNIGHT.matcher(low);
        if (m.find()) first = earlier(first, clock(m, 24, 0, 0, true));
        return first;
    }

    /** @return null if there is no such time */
    private static Clock clock(Matcher m, int hour, int hours, int minute, boolean exact) {
        if (hour < 0 || hour > 24 || minute > 59 && hours == 0) return null;
        Clock c = new Clock(m);
        c.minutes = (hour + hours) * HOUR + minute;
        c.vague = !exact && hour >= 1 && hour <= 12;
        // "Halb eins" and "Viertel vor eins" are half an hour and three quarters after twelve.
        if (c.vague && c.minutes < HOUR) {
            c.minutes += HALF_DAY;
            c.pastTwelve = true;
        }
        return c.minutes < 0 || c.minutes > DAY ? null : c;
    }

    private static boolean mayBeMinute(int minute, String after) {
        return minute < 60 && (minute >= 10 && minute % 5 == 0 || after.matches("[.,!?]?|[,!?:]? (?:an|ein"
                + "|einstellen|stellen|daran|dass|bescheid|bitte|heute|morgen|übermorgen|am|zu|mit|den|die|das"
                + "|früh|morgens|abends)(?: .*)?"));
    }

    private static Clock earlier(Clock a, Clock b) {
        return a == null ? b : b == null ? a
                : b.start < a.start || b.start == a.start && b.end > a.end ? b : a;
    }

    /** @param used gets the parts of the sentence that name the day */
    private static Day day(String low, Clock clock, LocalDate today, List<Found> used) {
        List<Day> days = days(low, today);
        Day day = null;
        for (Day d : days) {
            boolean moreExact = day != null && (day.isJustToday && (clock == null || d.start < clock.start)
                    || day.isWeekday && d.isDate && d.start - day.end <= 2);
            if (day == null || moreExact) {
                day = d;
                used.add(d);
            }
        }
        Matcher m = IN_DAYS.matcher(low);
        if (m.find()) {
            int count = m.group(1).startsWith("eine") ? 1 : number(m.group(1));
            LocalDate from = day == null || day.date == null ? today : day.date;
            day = new Day(m);
            day.date = m.group(2).equals("tag") ? from.plusDays(count)
                    : m.group(2).equals("woche") ? from.plusWeeks(count)
                    : m.group(2).equals("monat") ? from.plusMonths(count) : from.plusYears(count);
            used.add(day);
        }
        return day;
    }

    /** In the order of the sentence. */
    private static List<Day> days(String low, LocalDate today) {
        List<Day> days = new ArrayList<>();
        Matcher m = NEAR_DAY.matcher(low);
        while (m.find()) {
            Day d = new Day(m);
            d.part = Part.of(m.group(2));
            d.date = today.plusDays(m.group(1).equals("heute") ? 0 : m.group(1).equals("morgen") ? 1 : 2);
            d.isJustToday = m.group(1).equals("heute") && d.part == null;
            days.add(d);
        }
        LocalDate nextMonday = today.with(DayOfWeek.MONDAY).plusWeeks(1);
        m = NEXT_WEEK.matcher(low);
        while (m.find()) {
            Day d = new Day(m);
            d.part = Part.of(m.group(2));
            d.date = m.group(1) == null ? today.plusWeeks(1) : nextMonday.plusDays(weekday(m.group(1)));
            days.add(d);
        }
        m = ON_WEEKDAY.matcher(low);
        while (m.find()) {
            Day d = new Day(m);
            d.part = Part.of(m.group(2));
            d.isWeekday = true;
            int ahead = (weekday(m.group(1)) + 1 - today.getDayOfWeek().getValue() + 7) % 7;
            d.date = m.group(3) != null ? nextMonday.plusDays(weekday(m.group(1)))
                    : today.plusDays(ahead == 0 ? 7 : ahead);
            days.add(d);
        }
        m = DATE.matcher(low);
        while (m.find()) {
            days.add(date(m, m.group(1), MONTHS.indexOf(m.group(2)) + 1, m.group(3), today));
        }
        m = SHORT_DATE.matcher(low);
        while (m.find()) {
            boolean dotted = m.group(1) != null;
            days.add(date(m, m.group(dotted ? 1 : 4), Integer.parseInt(m.group(dotted ? 2 : 5)),
                    m.group(3), today));
        }
        days.sort((a, b) -> a.start != b.start ? Integer.compare(a.start, b.start)
                : Integer.compare(b.end, a.end));
        return days;
    }

    /** @param year null for the next time there is such a day */
    private static Day date(Matcher m, String day, int month, String year, LocalDate today) {
        Day d = new Day(m);
        d.isDate = true;
        try {
            int y = year == null ? today.getYear() : Integer.parseInt(year) + (year.length() == 2 ? 2000 : 0);
            d.date = LocalDate.of(y, month, Integer.parseInt(day));
            if (year == null && d.date.isBefore(today)) d.date = d.date.plusYears(1);
        } catch (DateTimeException e) {
            d.date = null;
        }
        return d;
    }

    /** 0 for Monday. */
    private static int weekday(String name) {
        return name.equals("sonnabend") ? 5 : WEEKDAYS.indexOf(name);
    }

    private static int number(String word) {
        return (int) VoiceCommand.number(word.replace("ß", "ss"));
    }

    private static String without(String text, List<Found> used) {
        StringBuilder s = new StringBuilder(text);
        for (Found f : used) {
            for (int i = f.start; i < f.end; i++) s.setCharAt(i, ' ');
        }
        return s.toString().replaceAll(" +", " ").replaceAll(" ([,.!?:])", "$1")
                .replaceFirst("^[ ,.!?:]+", "").trim();
    }

    /** Keeps every letter in its place, which toLowerCase does not promise. */
    private static String lower(String text) {
        StringBuilder s = new StringBuilder(text);
        for (int i = 0; i < s.length(); i++) s.setCharAt(i, Character.toLowerCase(s.charAt(i)));
        return s.toString();
    }
}
