package de.drmanima.jarvisclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What the user wants to be reminded of. Works without the clock, see {@link ReminderReceiver}. */
final class Reminders {

    static final class Reminder {
        /** Higher for those that were added later. */
        final int id;
        final long at;
        /** May be empty. */
        final String text;

        Reminder(int id, long at, String text) {
            this.id = id;
            this.at = at;
            this.text = text;
        }
    }

    private static final String PREF_LIST = "reminders", PREF_LAST_ID = "lastReminder";

    /** Start and end of a word. */
    private static final String L = "(?<![\\p{L}\\p{N}])", R = "(?![\\p{L}\\p{N}])";
    /** What comes before the text, up to the word that shows what kind of sentence it is. */
    private static final Pattern FRAME = Pattern.compile(
            "^.*?" + L + "(mich|uns|erinnerung(?:en)?|bescheid)" + R + "[ ,.:!]*", Pattern.CASE_INSENSITIVE);
    private static final Pattern AFTER_FRAME = Pattern.compile("^(?:(?:bitte|mal|doch|ein|bescheid|sagen|geben"
            + "|stellen|einstellen|machen|erstellen|daran|dran)" + R + "[ ,.:!]*)+", Pattern.CASE_INSENSITIVE);
    private static final Pattern INTRO = Pattern.compile("^(?:an|ans|am|für|fürs)(?: |$)", Pattern.CASE_INSENSITIVE);
    private static final Pattern THAT_I = Pattern.compile("^(?:dass?|daß) ich ", Pattern.CASE_INSENSITIVE);
    private static final Pattern ARTICLE = Pattern.compile("^(?:de[nmr]|die|das|eine?[nmr]?) ");
    private static final Pattern END = Pattern.compile(
            "[ ,.!?]+(?:erinnern|erinnerst|bitte)$|[ ,.!?]+$");
    private static final Pattern END_OF_REMINDER = Pattern.compile("[ ,.!?]+(?:ein|einstellen|stellen|einrichten"
            + "|anlegen|erstellen|eintragen|setzen|löschen|entfernen|streichen|stornieren|vergessen)$");
    private static final Pattern MODAL = Pattern.compile(
            " ?" + L + "(?:muss|soll|sollte|müsste|will|wollte|möchte|darf|kann)(?=$|,| und )");
    private static final Pattern PART_OF_SENTENCE = Pattern.compile("(?=, | und )");

    /** Verbs that may stand anywhere: "dass ich noch zu Rossmann gehe einkaufen". */
    private static final Set<String> VERBS = new HashSet<>(Arrays.asList(
            "gehe", "fahre", "kaufe", "einkaufe", "hole", "mache", "bringe", "rufe", "anrufe", "schreibe", "nehme"));
    private static final Set<String> NO_VERBS = new HashSet<>(Arrays.asList(
            "alle", "beide", "viele", "bitte", "heute", "keine", "eine", "meine", "deine", "diese"));
    /** "zu kaufen" */
    private static final Pattern TO_DO = Pattern.compile("(^| )zu (\\p{Ll}+n)$");
    /** "anzurufen" */
    private static final Pattern TO_DO_JOINED = Pattern.compile("(^| )(an|ab|auf|aus|ein|mit|vor|nach|weg|zurück"
            + "|los|hin|her|um|zu|fertig|frei|fest|bei|raus|rein|runter|hoch|vorbei|sauber|statt|teil)zu(\\p{Ll}+n)$");

    private Reminders() { }

    /** The earliest first. */
    static List<Reminder> all(Context context) {
        List<Reminder> all = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs(context).getString(PREF_LIST, "[]"));
            for (int i = 0; i < saved.length(); i++) {
                JSONObject r = saved.getJSONObject(i);
                all.add(new Reminder(r.getInt("id"), r.getLong("at"), r.getString("text")));
            }
        } catch (JSONException e) {
            Log.w("JarvisClock", "Cannot read reminders", e);
        }
        all.sort((a, b) -> a.at != b.at ? Long.compare(a.at, b.at) : Integer.compare(a.id, b.id));
        return all;
    }

    static void add(Context context, long at, String text) {
        List<Reminder> all = all(context);
        int id = prefs(context).getInt(PREF_LAST_ID, 0) + 1;
        prefs(context).edit().putInt(PREF_LAST_ID, id).apply();
        all.add(new Reminder(id, at, text));
        save(context, all);
    }

    static void remove(Context context, Reminder reminder) {
        List<Reminder> all = all(context);
        all.removeIf(r -> r.id == reminder.id);
        save(context, all);
    }

    static void clear(Context context) {
        save(context, new ArrayList<>());
    }

    /** Removes and returns what the user has to be reminded of now, and plans the next one. */
    static List<Reminder> takeDue(Context context, long now) {
        List<Reminder> due = new ArrayList<>(), later = new ArrayList<>();
        for (Reminder r : all(context)) (r.at <= now ? due : later).add(r);
        save(context, later);
        return due;
    }

    private static void save(Context context, List<Reminder> all) {
        JSONArray list = new JSONArray();
        try {
            for (Reminder r : all) {
                list.put(new JSONObject().put("id", r.id).put("at", r.at).put("text", r.text));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs(context).edit().putString(PREF_LIST, list.toString()).apply();
        planNext(context, all);
    }

    /** Some phones forget what is planned when they stop the app. What was missed comes right away. */
    static void plan(Context context) {
        planNext(context, all(context));
    }

    private static void planNext(Context context, List<Reminder> all) {
        long next = Long.MAX_VALUE;
        for (Reminder r : all) next = Math.min(next, r.at);

        AlarmManager am = context.getSystemService(AlarmManager.class);
        PendingIntent wakeUp = PendingIntent.getBroadcast(context, 0,
                new Intent(context, ReminderReceiver.class), PendingIntent.FLAG_IMMUTABLE);
        if (all.isEmpty()) {
            am.cancel(wakeUp);
        } else if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wakeUp);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, wakeUp);
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE);
    }

    /**
     * What a sentence like "Erinnere mich daran, dass ich zu Rossmann gehe" is about: "zu Rossmann gehen".
     *
     * @param sentence without the time
     */
    static String textOf(String sentence) {
        String text = sentence.trim().replaceAll("\\s+", " ");
        Matcher frame = FRAME.matcher(text);
        boolean reminder = false;
        if (frame.find()) {
            reminder = frame.group(1).toLowerCase(Locale.GERMAN).startsWith("erinnerung");
            text = AFTER_FRAME.matcher(text.substring(frame.end())).replaceFirst("");
        }
        text = INTRO.matcher(text).replaceFirst("");
        String before;
        do {
            before = text;
            text = END.matcher(text).replaceFirst("");
            if (reminder) text = END_OF_REMINDER.matcher(" " + text).replaceFirst("").trim();
        } while (!text.equals(before));

        Matcher that = THAT_I.matcher(text);
        boolean aboutMe = that.find();
        if (aboutMe) text = MODAL.matcher(text.substring(that.end())).replaceAll("");
        text = ARTICLE.matcher(text).replaceFirst("");

        StringBuilder result = new StringBuilder();
        for (String part : PART_OF_SENTENCE.split(text)) {
            part = TO_DO.matcher(part).replaceFirst("$1$2");
            part = TO_DO_JOINED.matcher(part).replaceFirst("$1$2$3");
            result.append(aboutMe ? infinitive(part) : part);
        }
        return toUser(result.toString().trim());
    }

    /** "zu Rossmann gehe" becomes "zu Rossmann gehen". */
    private static String infinitive(String part) {
        String[] words = part.split(" ");
        for (int i = 0; i < words.length; i++) {
            boolean last = i == words.length - 1;
            if (words[i].equals("bin") && last) {
                words[i] = "sein";
            } else if (VERBS.contains(words[i])
                    || last && words[i].matches("\\p{Ll}{2,}e") && !NO_VERBS.contains(words[i])) {
                words[i] += "n";
            }
        }
        return String.join(" ", words);
    }

    /** The clock says it to the user, so "mein" becomes "dein". */
    private static String toUser(String text) {
        return text.replaceAll(L + "([Mm])ein(e[mnrs]?|)" + R, "%$1%ein$2")
                .replace("%m%", "d").replace("%M%", "D")
                .replaceAll(L + "mi(ch|r)" + R, "di$1");
    }
}
