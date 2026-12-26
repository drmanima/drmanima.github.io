package de.drmanima.jarvisclock;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

/** Finds the app or person a spoken name stands for. */
final class NameFinder {

    /** Ways in which a name can fit, best first. All get normalized names. */
    private interface Rule {
        boolean fits(String spoken, String name, String nickname);
    }

    private static final Rule[] EXACT = {
            (spoken, name, nickname) -> joined(spoken).equals(joined(nickname)),
            (spoken, name, nickname) -> joined(spoken).equals(joined(name)),
            (spoken, name, nickname) -> containsWords(name, spoken),
    };
    private static final Rule[] TOLERANT = {
            (spoken, name, nickname) -> spoken.length() >= 3 && joined(name).startsWith(joined(spoken)),
            (spoken, name, nickname) -> name.length() >= 3 && containsWords(spoken, name),
            (spoken, name, nickname) -> soundsLike(joined(spoken), joined(name))
                    || soundsLike(joined(spoken), joined(nickname)),
    };

    private NameFinder() { }

    /**
     * @param guesses what the user may have said, likeliest first
     * @return all things that fit equally well, or an empty list
     */
    static <T> List<T> find(List<String> guesses, List<T> things,
            Function<T, String> name, Function<T, String> nickname) {
        List<T> found = findExactly(guesses, things, name, nickname);
        return found.isEmpty() ? find(TOLERANT, guesses, things, name, nickname) : found;
    }

    /** Only finds what has all the words the user has said. */
    static <T> List<T> findExactly(List<String> guesses, List<T> things,
            Function<T, String> name, Function<T, String> nickname) {
        return find(EXACT, guesses, things, name, nickname);
    }

    private static <T> List<T> find(Rule[] rules, List<String> guesses, List<T> things,
            Function<T, String> name, Function<T, String> nickname) {
        for (Rule rule : rules) {
            for (String guess : guesses) {
                String spoken = normalize(guess);
                if (spoken.isEmpty()) continue;
                List<T> found = new ArrayList<>();
                for (T thing : things) {
                    if (rule.fits(spoken, normalize(name.apply(thing)), normalize(nickname.apply(thing)))) {
                        found.add(thing);
                    }
                }
                if (!found.isEmpty()) return found;
            }
        }
        return Collections.emptyList();
    }

    /** Finds "Anna Meyer" for "Anna Maier": people's names have many spellings. */
    static <T> List<T> soundAlike(List<String> guesses, List<T> things, Function<T, String> name) {
        List<T> found = new ArrayList<>();
        for (T thing : things) {
            String[] words = normalize(name.apply(thing)).split(" ");
            for (String guess : guesses) {
                if (allSoundLikeOneOf(normalize(guess).split(" "), words)) {
                    found.add(thing);
                    break;
                }
            }
        }
        return found;
    }

    private static boolean allSoundLikeOneOf(String[] spoken, String[] words) {
        for (String s : spoken) {
            boolean found = false;
            for (String word : words) {
                found |= !s.isEmpty() && sound(s).equals(sound(word))
                        && 2 * distance(s, word) <= Math.max(s.length(), word.length());
            }
            if (!found) return false;
        }
        return true;
    }

    /** The "Kölner Phonetik": German words that sound the same have the same digits. */
    private static String sound(String word) {
        StringBuilder code = new StringBuilder();
        char last = ' ';
        for (int i = 0; i < word.length(); i++) {
            char before = i == 0 ? ' ' : word.charAt(i - 1);
            char after = i + 1 == word.length() ? ' ' : word.charAt(i + 1);
            for (char digit : digits(word.charAt(i), before, after).toCharArray()) {
                // Vowels only count at the beginning, but they separate equal sounds.
                if (digit != last && (digit != '0' || i == 0)) code.append(digit);
                last = digit;
            }
        }
        return code.toString();
    }

    private static String digits(char c, char before, char after) {
        switch (c) {
            case 'a': case 'e': case 'i': case 'j': case 'o': case 'u': case 'y': return "0";
            case 'b': return "1";
            case 'p': return after == 'h' ? "3" : "1";
            case 'd': case 't': return "csz".indexOf(after) >= 0 ? "8" : "2";
            case 'f': case 'v': case 'w': return "3";
            case 'g': case 'k': case 'q': return "4";
            case 'c':
                return "sz".indexOf(before) < 0
                        && (before == ' ' ? "ahkloqrux" : "ahkoqux").indexOf(after) >= 0 ? "4" : "8";
            case 'x': return "ckq".indexOf(before) >= 0 ? "8" : "48";
            case 'l': return "5";
            case 'm': case 'n': return "6";
            case 'r': return "7";
            case 's': case 'z': return "8";
            default: return "";
        }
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
