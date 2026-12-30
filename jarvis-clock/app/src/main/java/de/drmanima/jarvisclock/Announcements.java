package de.drmanima.jarvisclock;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** The German sentences the clock speaks. */
final class Announcements {

    private static final int AGENDA_MAX = 4;
    private static final int NEWS_MAX = 3;
    /** In letters; the clock speaks about 15 per second. */
    private static final int NEWS_LENGTH = 200;

    private Announcements() { }

    /** Everything the clock knows right now, most important first. */
    static String status(long now, long uptime, ClockTimer timer, StatusMonitor status) {
        StringBuilder s = new StringBuilder();
        int hour = calendar(now).get(Calendar.HOUR_OF_DAY);
        s.append(hour >= 5 && hour < 11 ? "Guten Morgen."
                : hour >= 11 && hour < 18 ? "Guten Tag." : "Guten Abend.");
        s.append(' ').append(time(now));

        if (timer.mode() == ClockTimer.Mode.COUNTDOWN) {
            String left = duration(timer.remaining(uptime));
            s.append(timer.isRunning() ? " Der Timer läuft noch " + left
                    : " Der Timer ist angehalten, übrig: " + left).append('.');
        } else if (timer.mode() == ClockTimer.Mode.STOPWATCH) {
            s.append(" Die Stoppuhr steht bei ").append(duration(timer.elapsed(uptime))).append('.');
        }
        if (status.eventAt > now) {
            s.append(" Dein nächster Termin ").append(day(now, status.eventAt))
                    .append(" um ").append(clock(status.eventAt));
            if (!status.eventTitle.isEmpty()) s.append(": ").append(status.eventTitle);
            s.append('.');
        }
        if (status.alarmAt > now) {
            s.append(" Der Wecker klingelt ").append(day(now, status.alarmAt))
                    .append(" um ").append(clock(status.alarmAt)).append('.');
        }
        if (status.battery >= 0) {
            s.append(status.charging ? " Der Akku lädt und ist bei "
                    : status.battery <= StatusMonitor.LOW_BATTERY ? " Achtung, der Akku ist nur noch bei "
                    : " Der Akku ist bei ").append(status.battery).append(" Prozent.");
        }
        return s.toString();
    }

    static String time(long now) {
        return "Es ist " + clock(now) + ".";
    }

    static String timerStarted(long total) {
        return "Timer über " + duration(total) + " läuft.";
    }

    /** The next appointments; nobody wants to listen to more than a few. */
    static String agenda(long now, List<StatusMonitor.Event> events) {
        if (events.isEmpty()) return "In den nächsten 24 Stunden hast du keinen Termin mit Uhrzeit.";
        StringBuilder s = new StringBuilder();
        for (StatusMonitor.Event e : events.subList(0, Math.min(events.size(), AGENDA_MAX))) {
            s.append(day(now, e.begin).equals("heute") ? "Heute" : "Morgen")
                    .append(" um ").append(clock(e.begin)).append(": ")
                    .append(e.title.isEmpty() ? "ein Termin ohne Titel" : e.title).append(". ");
        }
        int more = events.size() - AGENDA_MAX;
        if (more > 0) s.append("Dazu ").append(more == 1 ? "ein weiterer." : more + " weitere.");
        return s.toString().trim();
    }

    /** @param only whose news these are, or null for all AIs */
    static String aiNews(long now, Ai only, List<AiNotifications.Message> messages) {
        if (messages.isEmpty()) {
            return "Von " + (only == null ? "deinen KIs" : only.label) + " ist gerade keine Mitteilung da.";
        }
        StringBuilder s = new StringBuilder();
        boolean cut = false;
        for (AiNotifications.Message m : messages.subList(0, Math.min(messages.size(), NEWS_MAX))) {
            String text = m.text;
            if (text.length() > NEWS_LENGTH) {
                int end = text.lastIndexOf(' ', NEWS_LENGTH);
                text = text.substring(0, end > 0 ? end : NEWS_LENGTH) + " …";
                cut = true;
            } else if (Character.isLetterOrDigit(text.charAt(text.length() - 1))) {
                text += ".";
            }
            s.append(m.ai.label).append(' ').append(ago(now, m.at)).append(": ").append(text).append(' ');
        }
        int more = messages.size() - NEWS_MAX;
        if (more > 0) s.append("Dazu ").append(more == 1 ? "eine weitere. " : more + " weitere. ");
        if (cut) s.append("Den Rest liest du in der App.");
        return s.toString().trim();
    }

    private static String ago(long now, long at) {
        long days = Math.round((midnight(now) - midnight(at)) / (24 * 60 * 60_000.0));
        return days <= 0 ? "um " + clock(at) : days == 1 ? "gestern um " + clock(at)
                : "vor " + days + " Tagen";
    }

    private static long midnight(long at) {
        Calendar c = calendar(at);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** "morgen um 9 Uhr" or "am 5. Januar um 9 Uhr" */
    static String when(long now, long at) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate();
        long days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(now).atZone(zone).toLocalDate(), day);
        String name = days == 0 ? "heute" : days == 1 ? "morgen" : days == 2 ? "übermorgen"
                : "am " + day.format(DateTimeFormatter.ofPattern(
                        days > 0 && days < 7 ? "EEEE" : days > 0 && days < 365 ? "d. MMMM" : "d. MMMM yyyy",
                        Locale.GERMAN));
        return name + " um " + clock(at);
    }

    /** What the user wants to be reminded of; nobody wants to listen to more than a few. */
    static String reminders(long now, List<Reminders.Reminder> reminders) {
        if (reminders.isEmpty()) return "Du hast keine Erinnerungen.";
        StringBuilder s = new StringBuilder();
        for (Reminders.Reminder r : reminders.subList(0, Math.min(reminders.size(), AGENDA_MAX))) {
            s.append(line(now, r)).append(". ");
        }
        int more = reminders.size() - AGENDA_MAX;
        if (more > 0) s.append("Dazu ").append(more == 1 ? "eine weitere." : more + " weitere.");
        return s.toString().trim();
    }

    /** "Heute um 15 Uhr 30: zu Rossmann gehen" */
    static String line(long now, Reminders.Reminder r) {
        String when = when(now, r.at);
        return when.substring(0, 1).toUpperCase(Locale.GERMAN) + when.substring(1)
                + (r.text.isEmpty() ? "" : ": " + r.text);
    }

    /** For reminders that are due at the same time. */
    static String remind(List<Reminders.Reminder> due) {
        StringBuilder s = new StringBuilder("Erinnerung:");
        for (Reminders.Reminder r : due) {
            s.append(' ').append(r.text.isEmpty() ? "Du wolltest jetzt erinnert werden" : r.text).append('.');
        }
        return s.toString();
    }

    static String timerDone(long total) {
        return "Dein Timer über " + duration(total) + " ist abgelaufen.";
    }

    /** For appointments that start at about the same time. */
    static String reminder(long now, List<StatusMonitor.Event> events) {
        StringBuilder titles = new StringBuilder();
        for (StatusMonitor.Event e : events) {
            if (titles.length() > 0) titles.append(" und ");
            titles.append(e.title.isEmpty() ? "dein Termin" : e.title);
        }
        long minutes = Math.round((events.get(0).begin - now) / 60_000.0);
        return "In " + (minutes == 1 ? "einer Minute" : minutes + " Minuten") + " beginnt: " + titles + ".";
    }

    /** "14 Uhr 5", as a speech engine reads it best. */
    private static String clock(long at) {
        Calendar c = calendar(at);
        int minute = c.get(Calendar.MINUTE);
        return c.get(Calendar.HOUR_OF_DAY) + " Uhr" + (minute == 0 ? "" : " " + minute);
    }

    private static String day(long now, long at) {
        return calendar(now).get(Calendar.DAY_OF_YEAR) == calendar(at).get(Calendar.DAY_OF_YEAR)
                ? "heute" : "morgen";
    }

    private static String duration(long millis) {
        long s = Math.round(millis / 1000.0);
        long hours = s / 3600, minutes = s / 60 % 60, seconds = s % 60;
        // Nobody needs the seconds of a time in hours.
        if (hours > 0) return join(unit(hours, "Stunde"), unit(minutes, "Minute"));
        return join(unit(minutes, "Minute"), minutes > 0 ? unit(seconds, "Sekunde")
                : seconds == 1 ? "eine Sekunde" : seconds + " Sekunden");
    }

    private static String unit(long count, String name) {
        return count == 0 ? "" : count == 1 ? "eine " + name : count + " " + name + "n";
    }

    private static String join(String a, String b) {
        return a.isEmpty() || b.isEmpty() ? a + b : a + " und " + b;
    }

    private static Calendar calendar(long at) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(at);
        return c;
    }
}
