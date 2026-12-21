package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Intent;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowWindowManagerImpl;

import java.time.Duration;
import java.util.List;

/** Screen is 400x800 px at density 1, so dp and px are the same. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34}, qualifiers = "w400dp-h800dp-mdpi")
public class ClockServiceTest {

    private ServiceController<ClockService> service;

    @Before
    public void start() {
        service = Robolectric.buildService(ClockService.class, new Intent()).create().startCommand(0, 1);
    }

    @Test
    public void tapCollapsesToTheEdgeAndExpandsAgain() {
        assertEquals(200, lp().width);
        tap();
        assertEquals(64, lp().width);
        assertEquals(0, lp().x);
        tap();
        assertEquals(200, lp().width);
        assertOnScreen();
    }

    @Test
    public void draggingMovesWithoutCollapsing() {
        drag(50, 100);
        assertEquals(200, lp().width);
        assertEquals(74, lp().x);
        assertEquals(220, lp().y);
    }

    @Test
    public void collapsedClockDocksToTheNearerEdgeAndExpandsOnScreen() {
        tap();
        drag(300, 0);
        assertEquals(64, lp().width);
        assertEquals(400 - 64, lp().x);
        tap();
        assertEquals(200, lp().width);
        assertOnScreen();
    }

    @Test
    public void clockCannotBeLostOffScreen() {
        drag(5000, 5000);
        assertOnScreen();
        drag(-5000, -5000);
        assertOnScreen();
    }

    @Test
    public void doubleTapChangesSizeOnly() {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        touch(MotionEvent.ACTION_UP, 0, 0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        touch(MotionEvent.ACTION_UP, 0, 0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertEquals(260, lp().width);
    }

    @Test
    public void stateSurvivesRestart() {
        tap();
        drag(300, 90);
        int x = lp().x, y = lp().y;
        service.destroy();
        assertTrue(views().isEmpty());

        start();
        assertEquals(64, lp().width);
        assertEquals(x, lp().x);
        assertEquals(y, lp().y);
    }

    @Test
    public void rightDockedClockStaysRightAfterRotation() {
        tap();
        drag(300, 0);
        RuntimeEnvironment.setQualifiers("w800dp-h400dp-land-mdpi");
        service.get().onConfigurationChanged(service.get().getResources().getConfiguration());
        assertEquals(800 - 64, lp().x);
    }

    @Test
    public void closingRightAfterATapDoesNotCrash() {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        touch(MotionEvent.ACTION_UP, 0, 0);
        service.destroy();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private void tap() {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        touch(MotionEvent.ACTION_UP, 0, 0);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private void drag(int dx, int dy) {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        touch(MotionEvent.ACTION_MOVE, dx, dy);
        touch(MotionEvent.ACTION_UP, dx, dy);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent e = MotionEvent.obtain(now, now, action, x, y, 0);
        view().dispatchTouchEvent(e);
        e.recycle();
    }

    private void assertOnScreen() {
        WindowManager.LayoutParams p = lp();
        assertTrue("x=" + p.x, p.x >= 0 && p.x + p.width <= 400);
        assertTrue("y=" + p.y, p.y >= 0 && p.y + p.height <= 800);
    }

    private WindowManager.LayoutParams lp() {
        return (WindowManager.LayoutParams) view().getLayoutParams();
    }

    private View view() {
        return views().get(0);
    }

    private List<View> views() {
        ShadowWindowManagerImpl wm = Shadow.extract(service.get().getSystemService(WindowManager.class));
        return wm.getViews();
    }
}
