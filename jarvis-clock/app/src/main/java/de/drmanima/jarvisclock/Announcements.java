package de.drmanima.jarvisclock;

import java.util.Calendar;
import java.util.List;

/** The German sentences the clock speaks. */
final class Announcements {

    private static final int AGENDA_MAX = 4;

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
