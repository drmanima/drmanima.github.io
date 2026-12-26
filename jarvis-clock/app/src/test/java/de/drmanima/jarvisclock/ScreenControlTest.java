package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.accessibilityservice.GestureDescription;
import android.graphics.Rect;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAccessibilityService;
import org.robolectric.shadows.ShadowPath;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34}, qualifiers = "w400dp-h800dp-mdpi")
public class ScreenControlTest {

    private static final Rect NOWHERE = new Rect();

    private final FakeScreen screen = new FakeScreen();

    @After
    public void tearDown() {
        screen.service.onUnbind(null);
    }

    @Test
    public void findsWhatCanBeTapped() {
        screen.addButton("Senden");
        screen.add(node("Nur Text", 100));
        AccessibilityNodeInfo disabled = screen.addButton("Gesperrt");
        disabled.setEnabled(false);
        AccessibilityNodeInfo hidden = screen.addButton("Unsichtbar");
        hidden.setVisibleToUser(false);
        AccessibilityNodeInfo field = node("Nachricht", 200);
        field.setEditable(true);
        screen.add(field);
        assertEquals(Arrays.asList("Senden", "Nachricht"), names(screen.service.targets()));
    }

    @Test
    public void aRowIsKnownByAllItsTexts() {
        AccessibilityNodeInfo row = screen.addButton(null);
        row.setContentDescription("Chat");
        shadowOf(row).addChild(node("Anna", 0));
        shadowOf(row).addChild(node("Bis morgen", 20));
        AccessibilityNodeInfo call = node("Anrufen", new Rect(300, 0, 400, 50));
        call.setClickable(true);
        shadowOf(row).addChild(call);
        assertEquals(Arrays.asList("Chat|Anna|Bis morgen", "Anrufen"), names(screen.service.targets()));
    }

    @Test
    public void whatFillsTheWholeWindowIsNoButton() {
        screen.root.setClickable(true);
        screen.addButton("Senden");
        assertEquals(Arrays.asList("Senden"), names(screen.service.targets()));
    }

    @Test
    public void aButtonInAFrameOfTheSameSizeCountsOnce() {
        AccessibilityNodeInfo frame = screen.addButton(null);
        frame.setContentDescription("Nachricht");
        AccessibilityNodeInfo button = node("Senden", 0);
        button.setClickable(true);
        shadowOf(frame).addChild(button);
        List<ScreenControl.Target> targets = screen.service.targets();
        assertEquals(Arrays.asList("Nachricht|Senden"), names(targets));
        assertTrue(screen.service.tap(targets.get(0)));
        assertTrue("like a finger, which reaches the inner one", isTapped(button));
        assertFalse(isTapped(frame));
    }

    @Test
    public void doesNotReadPasswords() {
        AccessibilityNodeInfo password = screen.addButton("geheim");
        password.setPassword(true);
        password.setContentDescription("Passwort");
        assertEquals(Arrays.asList("Passwort"), names(screen.service.targets()));
    }

    @Test
    public void leavesOutTheKeyboardAndTheStatusBar() {
        screen.addButton("Senden");
        screen.show(window(AccessibilityWindowInfo.TYPE_INPUT_METHOD, false, button("q")),
                window(AccessibilityWindowInfo.TYPE_SYSTEM, false, button("Akku")));
        assertEquals(Arrays.asList("Senden"), names(screen.service.targets()));
        screen.show(window(AccessibilityWindowInfo.TYPE_SYSTEM, true, button("Alle löschen")));
        assertEquals("the notifications have been pulled down",
                Arrays.asList("Alle löschen", "Senden"), names(screen.service.targets()));
    }

    @Test
    public void findsTargetsByName() {
        screen.addButton("Senden");
        screen.addButton("Sprachnachricht senden");
        screen.addButton("Meyer");
        assertEquals("Senden", found(true, "senden"));
        assertEquals("Sprachnachricht senden", found(true, "sprachnachricht"));
        assertEquals("", found(true, "maier"));
        assertEquals("Meyer", found(false, "maier"));
        assertEquals("", found(true, "sende"));
        assertEquals("Senden", found(false, "sende"));
    }

    @Test
    public void knowsOtherWordsForSending() {
        screen.addButton("Löschen");
        screen.addButton("Send");
        assertEquals("Send", found(true, "senden"));
        assertEquals("Send", found(true, "abschicken"));
    }

    @Test
    public void severalTextsOfTheSameTargetCountOnce() {
        AccessibilityNodeInfo row = screen.addButton("Anna");
        row.setContentDescription("Anna");
        shadowOf(row).addChild(node("Anna", 0));
        assertEquals(1, ScreenControl.named(Arrays.asList("anna"), screen.service.targets(), true).size());
    }

    @Test
    public void touchesWhatDoesNotReactToAClick() {
        AccessibilityNodeInfo stubborn = screen.addButton("Senden");
        shadowOf(stubborn).setOnPerformActionListener((action, args) -> false);
        assertTrue(screen.service.tap(screen.service.targets().get(0)));
        float[][] stroke = gesture();
        assertEquals(200, stroke[0][0], 1);
        assertEquals(25, stroke[0][1], 1);
    }

    @Test
    public void doesNotTouchWhenTheClickWorked() {
        AccessibilityNodeInfo button = screen.addButton("Senden");
        assertTrue(screen.service.tap(screen.service.targets().get(0)));
        assertTrue(isTapped(button));
        assertTrue(shadowOf(screen.service).getGesturesDispatched().isEmpty());
    }

    @Test
    public void doesNotTapOnSomethingElseThanTheUserSaw() {
        AccessibilityNodeInfo row = screen.addButton(null);
        AccessibilityNodeInfo name = screen.addText(row, "Anna"), time = screen.addText(row, "vor 1 Min.");
        ScreenControl.Target target = screen.service.targets().get(0);

        name.setText("Bernd");
        assertFalse("the list has new content", screen.service.tap(target));
        name.setText("Anna");
        target.bounds.offset(0, 50);
        assertFalse("it was somewhere else", screen.service.tap(target));
        target.bounds.offset(0, -50);
        assertFalse(isTapped(row));
        time.setText("vor 2 Min.");
        assertTrue("still the same chat", screen.service.tap(target));
        assertTrue(isTapped(row));
    }

    @Test
    public void doesNotTapOnWhatIsGone() {
        AccessibilityNodeInfo button = node("Senden", 0);
        button.setClickable(true);
        shadowOf(button).setRefreshReturnValue(false);
        screen.add(button);
        assertFalse(screen.service.tap(screen.service.targets().get(0)));
        assertFalse(isTapped(button));
    }

    @Test
    public void scrollsLikeAFinger() {
        screen.service.scroll(true, NOWHERE);
        float[][] down = gesture();
        assertTrue("the finger moves up", down[1][1] < down[0][1] - 200);
        assertEquals(down[0][0], down[1][0], 1);
        screen.service.scroll(false, NOWHERE);
        float[][] up = gesture();
        assertTrue(up[1][1] > up[0][1] + 200);
    }

    @Test
    public void scrollsWhatCanBeScrolled() {
        AccessibilityNodeInfo small = node(null, new Rect(0, 0, 400, 100));
        small.setScrollable(true);
        screen.add(small);
        AccessibilityNodeInfo list = node(null, new Rect(0, 100, 400, 400));
        list.setScrollable(true);
        screen.add(list);
        screen.service.scroll(true, NOWHERE);
        for (float[] point : gesture()) {
            assertTrue(Arrays.toString(point), list(list).contains((int) point[0], (int) point[1]));
        }
    }

    @Test
    public void doesNotDragTheClockWhenScrolling() {
        Rect clock = new Rect(100, 400, 300, 800);
        screen.service.scroll(true, clock);
        float[] start = gesture()[0];
        assertFalse(clock.contains((int) start[0], (int) start[1]));
    }

    @Test
    public void isOnlyThereWhileTheUserAllowsIt() {
        assertSame(screen.service, ScreenControl.get());
        screen.service.onUnbind(null);
        assertNull(ScreenControl.get());
    }

    @Test
    public void knowsWhetherItIsAllowed() {
        assertFalse(ScreenControl.isAllowed(RuntimeEnvironment.getApplication()));
        allow();
        assertTrue(ScreenControl.isAllowed(RuntimeEnvironment.getApplication()));
    }

    /** Like the switch in the phone's settings. */
    static void allow() {
        String me = RuntimeEnvironment.getApplication().getPackageName();
        Settings.Secure.putString(RuntimeEnvironment.getApplication().getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                "com.example/.Other:" + me + "/" + ScreenControl.class.getName());
    }

    static boolean isTapped(AccessibilityNodeInfo node) {
        return shadowOf(node).getPerformedActions().contains(AccessibilityNodeInfo.ACTION_CLICK);
    }

    private String found(boolean exactly, String name) {
        return String.join(", ", names(ScreenControl.named(
                Arrays.asList(name), screen.service.targets(), exactly)));
    }

    private static List<String> names(List<ScreenControl.Target> targets) {
        List<String> names = new ArrayList<>();
        for (ScreenControl.Target t : targets) names.add(String.join("|", t.texts));
        return names;
    }

    private static Rect list(AccessibilityNodeInfo node) {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        return bounds;
    }

    /** Where the last gesture started and where it ended. */
    private float[][] gesture() {
        List<ShadowAccessibilityService.GestureDispatch> all =
                shadowOf(screen.service).getGesturesDispatched();
        GestureDescription.StrokeDescription stroke = all.get(all.size() - 1).description().getStroke(0);
        List<ShadowPath.Point> points = ((ShadowPath) Shadow.extract(stroke.getPath())).getPoints();
        ShadowPath.Point start = points.get(0), end = points.get(points.size() - 1);
        return new float[][]{{start.getX(), start.getY()}, {end.getX(), end.getY()}};
    }

    private static AccessibilityNodeInfo button(String text) {
        AccessibilityNodeInfo root = node(null, new Rect(0, 0, 400, 300));
        AccessibilityNodeInfo button = node(text, 0);
        button.setClickable(true);
        shadowOf(root).addChild(button);
        return root;
    }

    private static AccessibilityNodeInfo node(String text, int y) {
        return node(text, new Rect(0, y, 400, y + 50));
    }

    private static AccessibilityNodeInfo node(String text, Rect bounds) {
        AccessibilityNodeInfo node = AccessibilityNodeInfo.obtain();
        node.setText(text);
        node.setBoundsInScreen(bounds);
        node.setVisibleToUser(true);
        node.setEnabled(true);
        return node;
    }

    private static AccessibilityWindowInfo window(int type, boolean active, AccessibilityNodeInfo root) {
        AccessibilityWindowInfo window = AccessibilityWindowInfo.obtain();
        shadowOf(window).setType(type);
        shadowOf(window).setActive(active);
        shadowOf(window).setRoot(root);
        return window;
    }

    /** An app that fills the screen, and the service that may look at it. */
    static final class FakeScreen {

        final ScreenControl service = Robolectric.setupService(ScreenControl.class);
        final AccessibilityNodeInfo root = node(null, new Rect(0, 0, 400, 800));
        private final AccessibilityWindowInfo app =
                window(AccessibilityWindowInfo.TYPE_APPLICATION, true, root);
        private int buttons;

        FakeScreen() {
            show();
            service.onServiceConnected();
        }

        /** @param above other windows in front of the app */
        void show(AccessibilityWindowInfo... above) {
            List<AccessibilityWindowInfo> windows = new ArrayList<>(Arrays.asList(above));
            windows.add(app);
            shadowOf(service).setWindows(windows);
        }

        /** Buttons stand below each other. */
        AccessibilityNodeInfo addButton(String text) {
            AccessibilityNodeInfo button = node(text, 50 * buttons++);
            button.setClickable(true);
            add(button);
            return button;
        }

        AccessibilityNodeInfo addText(AccessibilityNodeInfo row, String text) {
            AccessibilityNodeInfo node = node(text, 0);
            shadowOf(row).addChild(node);
            return node;
        }

        void add(AccessibilityNodeInfo node) {
            shadowOf(root).addChild(node);
        }
    }
}
