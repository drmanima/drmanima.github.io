package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.graphics.Rect;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NumbersViewTest {

    private static final Rect SCREEN = new Rect(0, 0, 400, 800);

    @Test
    public void aNumberStandsInTheCornerOfItsButton() {
        List<Rect> places = NumbersView.places(Arrays.asList(new Rect(10, 20, 200, 80)), 20, SCREEN);
        assertEquals(10, places.get(0).left);
        assertEquals(20, places.get(0).top);
        assertEquals(20, places.get(0).height());
    }

    @Test
    public void numbersDoNotCoverEachOther() {
        List<Rect> buttons = new ArrayList<>();
        for (int i = 0; i < 120; i++) buttons.add(new Rect(5 * (i % 7), 9 * (i / 10), 300, 300));
        assertReadable(NumbersView.places(buttons, 20, SCREEN));
    }

    @Test
    public void numbersStayOnTheScreen() {
        List<Rect> buttons = Arrays.asList(new Rect(-50, -30, 60, 10), new Rect(395, 795, 500, 900),
                new Rect(395, 795, 500, 900));
        assertReadable(NumbersView.places(buttons, 20, SCREEN));
    }

    private static void assertReadable(List<Rect> places) {
        for (int i = 0; i < places.size(); i++) {
            assertTrue(places.get(i).toString(), SCREEN.contains(places.get(i)));
            for (int k = 0; k < i; k++) {
                assertFalse((k + 1) + " and " + (i + 1), Rect.intersects(places.get(i), places.get(k)));
            }
        }
    }
}
