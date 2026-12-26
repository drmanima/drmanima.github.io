package de.drmanima.jarvisclock;

import android.content.Context;
import android.content.res.Resources;
import android.database.Cursor;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telephony.PhoneNumberUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The user's contacts with phone numbers. */
final class PhoneBook {

    /** Which of a contact's numbers the user means, as in "auf dem Handy". */
    enum Line {
        MOBILE("handy|handynummer|mobil|mobilnummer|mobiltelefon", Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE),
        HOME("festnetz|festnetznummer|zu ?hause|daheim|privat", Phone.TYPE_HOME, Phone.TYPE_MAIN),
        WORK("arbeit|büro|firma|dienstlich", Phone.TYPE_WORK, Phone.TYPE_WORK_MOBILE, Phone.TYPE_COMPANY_MAIN);

        /** Captures the contact's name and the word for the line. */
        private final Pattern spoken;
        private final List<Integer> types;

        Line(String words, Integer... types) {
            spoken = Pattern.compile("^(.+?)(?: (?:auf|über|unter|bei|am|im|in)"
                    + "(?: (?:de[mnr]|die|das|ihre[mnr]|seine[mnr]))?)? (" + words + ")$");
            this.types = Arrays.asList(types);
        }
    }

    static final class Number {
        final String number;
        private final int type;
        private final String label;
        /** The user made it the default. */
        private boolean preferred;

        private Number(String number, int type, String label, boolean preferred) {
            this.number = number;
            this.type = type;
            this.label = label;
            this.preferred = preferred;
        }

        /** "Mobil", for example. */
        String kind(Resources resources) {
            return Phone.getTypeLabel(resources, type, label).toString();
        }

        String lastDigits() {
            String digits = number.replaceAll("\\D", "");
            return digits.substring(Math.max(0, digits.length() - 4));
        }
    }

    static final class Contact {
        final String name;
        private final List<Number> all = new ArrayList<>();

        private Contact(String name) {
            this.name = name;
        }

        private void add(Number number) {
            for (Number known : all) {
                if (PhoneNumberUtils.compare(known.number, number.number)) {
                    known.preferred |= number.preferred;
                    return;
                }
            }
            all.add(number);
        }

        /**
         * @param line what the user asked for, or null
         * @return the only number that makes sense, or several to choose from
         */
        List<Number> numbers(Line line) {
            List<Number> numbers = new ArrayList<>();
            for (Number n : all) {
                if (line != null && line.types.contains(n.type)) numbers.add(n);
            }
            if (numbers.isEmpty()) numbers.addAll(all);
            for (Number n : numbers) {
                if (n.preferred) return Arrays.asList(n);
            }
            return numbers;
        }
    }

    static final class Result {
        final List<Contact> contacts;
        /** Whether the names are exactly what the user said, or just come close. */
        final boolean sure;
        final Line line;

        private Result(List<Contact> contacts, boolean sure, Line line) {
            this.contacts = contacts;
            this.sure = sure;
            this.line = line;
        }
    }

    private PhoneBook() { }

    /** @return the number if the user has said one instead of a name, or null */
    static String spokenNumber(String said) {
        return said.matches("\\+?\\d[\\d ]{2,}") ? said.replace(" ", "") : null;
    }

    /** Everyone with a number, by name. Slow with many contacts. */
    static List<Contact> read(Context context) {
        // Contacts of the same name are probably the same person, stored in several accounts.
        Map<String, Contact> contacts = new LinkedHashMap<>();
        String[] columns = {Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL, Phone.IS_SUPER_PRIMARY};
        try (Cursor c = context.getContentResolver()
                .query(Phone.CONTENT_URI, columns, null, null, Phone.DISPLAY_NAME)) {
            while (c != null && c.moveToNext()) {
                String name = c.getString(0), number = c.getString(1);
                if (name == null || number == null || number.isEmpty()) continue;
                contacts.computeIfAbsent(name, Contact::new)
                        .add(new Number(number, c.getInt(2), c.getString(3), c.getInt(4) != 0));
            }
        } catch (RuntimeException e) {
            Log.w("JarvisClock", "Cannot read contacts", e);
        }
        return new ArrayList<>(contacts.values());
    }

    /** @param guesses what the user may have said, likeliest first */
    static Result find(List<String> guesses, List<Contact> contacts) {
        Line line = null;
        List<String> names = new ArrayList<>();
        List<String> namesWithLine = new ArrayList<>();
        for (String guess : guesses) {
            String name = guess;
            for (Line l : Line.values()) {
                Matcher m = l.spoken.matcher(guess);
                if (!m.matches()) continue;
                if (line == null) line = l;
                name = m.group(1);
                namesWithLine.add(name + " " + m.group(2));
            }
            names.add(name);
        }
        // Some people have contacts such as "Mama Handy".
        for (List<String> attempt : Arrays.asList(guesses, namesWithLine, names)) {
            List<Contact> found = NameFinder.findExactly(attempt, contacts, c -> c.name, c -> "");
            if (!found.isEmpty()) return new Result(found, true, line);
        }
        Set<Contact> close = new LinkedHashSet<>(NameFinder.soundAlike(names, contacts, c -> c.name));
        close.addAll(NameFinder.find(names, contacts, c -> c.name, c -> ""));
        return new Result(new ArrayList<>(close), false, line);
    }
}
