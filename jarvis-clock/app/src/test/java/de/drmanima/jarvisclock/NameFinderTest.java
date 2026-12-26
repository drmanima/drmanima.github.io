package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;

import android.content.ComponentName;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NameFinderTest {

    private final List<FavoriteApps.App> installed = new ArrayList<>();

    @Test
    public void findsAnAppByItsNameOrAPartOfIt() {
        install("Google Maps", "WhatsApp", "YouTube", "Chrome", "Uhr");
        assertFinds("Google Maps", "google maps");
        assertFinds("Google Maps", "maps");
        assertFinds("WhatsApp", "whats app");
        assertFinds("YouTube", "you tube");
        assertFinds("Chrome", "google chrome browser");
    }

    @Test
    public void theExactNameWins() {
        install("Google", "Google Maps", "Google Fotos");
        assertFinds("Google", "google");
    }

    @Test
    public void returnsAllThatFitEquallyWell() {
        install("Google Maps", "Maps Go", "Mail");
        assertFinds("Google Maps, Maps Go", "maps");
    }

    @Test
    public void findsTheBeginningOfAName() {
        install("WetterOnline", "Wecker");
        assertFinds("WetterOnline", "wetter");
        assertFinds("", "we");
    }

    @Test
    public void theNicknameBeatsTheName() {
        install("Bank", "Notizen");
        installed.add(new FavoriteApps.App(new ComponentName("s", "s"), "S-pushTAN 2", "Bank"));
        assertFinds("S-pushTAN 2", "bank");
    }

    @Test
    public void toleratesSmallMishearings() {
        install("Threema", "Spotify", "DHL");
        assertFinds("Threema", "treema");
        assertFinds("Spotify", "spotifei");
        assertFinds("", "dhm");
        assertFinds("", "netflix");
    }

    @Test
    public void triesEveryGuessBeforeToleratingMistakes() {
        install("Threema", "Kamera");
        assertFinds("Kamera", "threma", "kamera");
    }

    @Test
    public void knowsNamesThatSoundTheSame() {
        assertSoundsLike("Anna Meyer", "anna maier");
        assertSoundsLike("Anna Meyer", "meier");
        assertSoundsLike("Stephan Schmidt", "stefan schmitt");
        assertSoundsLike("Kathrin Groß", "catrin gross");
        assertSoundsLike("Philipp", "filip");
        assertSoundsLike("Sophie", "sofie");
        assertSoundsLike("Jörg Müller", "jörg mueller");
        assertSoundsLike("", "anna mohr");
        assertSoundsLike("", "uwe");
    }

    private static void assertSoundsLike(String expected, String spoken) {
        List<String> names = Arrays.asList("Anna Meyer", "Stephan Schmidt", "Kathrin Groß", "Philipp",
                "Sophie", "Jörg Müller", "Bo");
        assertEquals(spoken, expected, String.join(", ",
                NameFinder.soundAlike(Collections.singletonList(spoken), names, n -> n)));
    }

    private void install(String... labels) {
        for (String label : labels) {
            installed.add(new FavoriteApps.App(new ComponentName(label, label), label, ""));
        }
    }

    private void assertFinds(String expected, String... guesses) {
        List<String> labels = new ArrayList<>();
        for (FavoriteApps.App app : NameFinder.find(
                Arrays.asList(guesses), installed, a -> a.label, a -> a.nickname)) labels.add(app.label);
        assertEquals(expected, String.join(", ", labels));
    }
}
