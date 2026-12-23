package de.drmanima.jarvisclock;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Finds the app a spoken name stands for. */
final class AppFinder {

    /** Ways in which a name can fit, best first. All get normalized names. */
    private interface Rule {
        boolean fits(String spoken, String name, String nickname);
    }

    private static final Rule[] RULES = {
            (spoken, name, nickname) -> joined(spoken).equals(joined(nickname)),
            (spoken, name, nickname) -> joined(spoken).equals(joined(name)),
            (spoken, name, nickname) -> containsWords(name, spoken),
            (spoken, name, nickname) -> spoken.length() >= 3 && joined(name).startsWith(joined(spoken)),
            (spoken, name, nickname) -> name.length() >= 3 && containsWords(spoken, name),
            (spoken, name, nickname) -> soundsLike(joined(spoken), joined(name))
                    || soundsLike(joined(spoken), joined(nickname)),
    };

    private AppFinder() { }

    /**
     * @param guesses what the user may have said, likeliest first
     * @return all apps that fit equally well, or an empty list
     */
    static List<FavoriteApps.App> find(List<String> guesses, List<FavoriteApps.App> apps) {
        for (Rule rule : RULES) {
            for (String guess : guesses) {
                String spoken = normalize(guess);
                if (spoken.isEmpty()) continue;
                List<FavoriteApps.App> found = new ArrayList<>();
                for (FavoriteApps.App app : apps) {
                    if (rule.fits(spoken, normalize(app.label), normalize(app.nickname))) found.add(app);
                }
                if (!found.isEmpty()) return found;
            }
        }
        return Collections.emptyList();
    }

    /** Lower-case words of plain letters and digits, separated by single spaces. */
    private static String normalize(String name) {
        return Normalizer.normalize(name.toLowerCase(Locale.GERMAN), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replace("ß", "ss")
                .replaceAll("[^\\p{L}\\p{N}]+", " ")
                .trim();
    }

    /** "whats app" and "WhatsApp" are the same. */
    private static String joined(String name) {
        return name.replace(" ", "");
    }

    private static boolean containsWords(String text, String words) {
        return (" " + text + " ").contains(" " + words + " ");
    }

    private static boolean soundsLike(String a, String b) {
        int length = Math.max(a.length(), b.length());
        return length >= 5 && distance(a, b) <= (length >= 8 ? 2 : 1);
    }

    /** Levenshtein distance: how many letters to insert, remove or replace. */
    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) row[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replaced = diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                diagonal = row[j];
                row[j] = Math.min(replaced, 1 + Math.min(row[j], row[j - 1]));
            }
        }
        return row[b.length()];
    }
}
