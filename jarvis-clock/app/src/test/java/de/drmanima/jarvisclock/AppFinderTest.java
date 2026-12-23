package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;

import android.content.ComponentName;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppFinderTest {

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

    private void install(String... labels) {
        for (String label : labels) {
            installed.add(new FavoriteApps.App(new ComponentName(label, label), label, ""));
        }
    }

    private void assertFinds(String expected, String... guesses) {
        List<String> labels = new ArrayList<>();
        for (FavoriteApps.App app : AppFinder.find(Arrays.asList(guesses), installed)) labels.add(app.label);
        assertEquals(expected, String.join(", ", labels));
    }
}
