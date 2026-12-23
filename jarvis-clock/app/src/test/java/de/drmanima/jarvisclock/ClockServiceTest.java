package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.Settings;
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
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowCameraCharacteristics;
import org.robolectric.shadows.ShadowPackageManager;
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

    @Test
    public void resizingNearTheTopDoesNotMoveTheClock() {
        drag(100, -120);
        int x = lp().x, y = lp().y;
        tap();
        tap();
        longPress();
        assertEquals(220, lp().width);
        assertOnScreen();
        wait(Duration.ofSeconds(9));
        assertEquals(200, lp().width);
        assertEquals(x, lp().x);
        assertEquals(y, lp().y);
    }

    @Test
    public void closeButtonLeavesTheMenuWithoutCollapsing() {
        longPress();
        tapAt(110, 110);
        assertEquals(200, lp().width);
        wait(Duration.ofMinutes(2));
        assertFalse(isRinging());
    }

    @Test
    public void timerRingsWhenDoneAndATapSilencesIt() {
        openPresets();
        tapItem(0, 8); // 1 minute
        assertEquals(200, lp().width);
        wait(Duration.ofSeconds(58));
        assertFalse(isRinging());
        wait(Duration.ofSeconds(2));
        assertTrue(isRinging());
        assertNotNull(timerNotification());

        tap();
        assertFalse(isRinging());
        assertNull(timerNotification());
        assertEquals("the tap must not collapse the clock", 200, lp().width);
    }

    @Test
    public void unattendedTimerStopsRingingButKeepsItsNotification() {
        openPresets();
        tapItem(0, 8);
        wait(Duration.ofSeconds(125));
        assertFalse(isRinging());
        assertNotNull(timerNotification());
    }

    @Test
    public void timerWakesASleepingPhone() {
        openPresets();
        long before = SystemClock.elapsedRealtime();
        tapItem(2, 8); // 5 minutes
        assertEquals(1, alarms().size());
        long at = alarms().get(0).getTriggerAtMs();
        assertTrue("at " + (at - before), at - before >= 300_000 && at - before < 301_000);

        service.destroy();
        assertTrue(alarms().isEmpty());
    }

    @Test
    public void pausedTimerDoesNotRing() {
        openPresets();
        tapItem(0, 8);
        longPress();
        tapItem(1, 4); // pause
        assertTrue(alarms().isEmpty());
        wait(Duration.ofMinutes(5));
        assertFalse(isRinging());

        longPress();
        tapItem(1, 4); // resume
        wait(Duration.ofMinutes(1));
        assertTrue(isRinging());
    }

    @Test
    public void extendedTimerRingsLater() {
        openPresets();
        tapItem(0, 8);
        longPress();
        tapItem(0, 4); // +1 minute
        wait(Duration.ofSeconds(80));
        assertFalse(isRinging());
        wait(Duration.ofSeconds(40));
        assertTrue(isRinging());
    }

    @Test
    public void menuOpensFromTheCollapsedClockAndReturnsToTheEdge() {
        tap();
        drag(300, 0);
        int y = lp().y;
        openPresets();
        assertEquals(220, lp().width);
        assertOnScreen();
        tapItem(7, 8); // stopwatch
        assertEquals(64, lp().width);
        assertEquals(400 - 64, lp().x);
        assertEquals(y, lp().y);
        assertTrue(alarms().isEmpty());
    }

    @Test
    public void timerSurvivesAKilledServiceButNotAReboot() {
        Settings.Global.putInt(service.get().getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        openPresets();
        tapItem(2, 8); // 5 minutes
        shadowOf(alarmManager()).getScheduledAlarms().clear();

        start(); // no destroy: the system killed the first service
        assertEquals(1, alarms().size());

        shadowOf(alarmManager()).getScheduledAlarms().clear();
        Settings.Global.putInt(service.get().getContentResolver(), Settings.Global.BOOT_COUNT, 8);
        start();
        assertTrue(alarms().isEmpty());
    }

    @Test
    public void closingTheClockStopsTheRinging() {
        openPresets();
        tapItem(0, 8);
        wait(Duration.ofMinutes(1));
        assertTrue(isRinging());
        service.destroy();
        assertFalse(isRinging());
        assertNull(timerNotification());
    }

    @Test
    public void volumeStaysOpenAndCountsQuickTaps() {
        AudioManager audio = service.get().getSystemService(AudioManager.class);
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0);
        longPress();
        view().layout(0, 0, lp().width, lp().height);
        for (int i = 0; i < 3; i++) quickTapItem(1, 4); // louder
        wait(Duration.ofSeconds(1));
        assertEquals(8, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        tapItem(2, 4); // quieter
        assertEquals(7, audio.getStreamVolume(AudioManager.STREAM_MUSIC));

        assertEquals("still open", 220, lp().width);
        wait(Duration.ofSeconds(9));
        assertEquals("closes by itself", 200, lp().width);
    }

    @Test
    public void doubleTapOnTimerDoesNotStartAPreset() {
        longPress();
        view().layout(0, 0, lp().width, lp().height);
        quickTapItem(0, 4);
        quickTapItem(0, 4);
        wait(Duration.ofSeconds(1));
        assertTrue(alarms().isEmpty());
        assertEquals(220, lp().width);
    }

    @Test
    public void runningTimerStillLeadsToTheQuickMenu() {
        openPresets();
        tapItem(0, 8);
        longPress();
        tapItem(3, 4); // menu
        tapItem(0, 4); // timer: back to its controls
        tapItem(2, 4); // end
        assertTrue(alarms().isEmpty());
        assertEquals(200, lp().width);
    }

    @Test
    public void switchesTheLight() throws Exception {
        CameraManager cameras = restartWithFlash();
        longPress();
        tapItem(3, 5);
        assertTrue(shadowOf(cameras).getTorchMode("0"));
        assertEquals(200, lp().width);
        longPress();
        tapItem(3, 5);
        assertFalse(shadowOf(cameras).getTorchMode("0"));
    }

    @Test
    public void closingTheClockTurnsItsLightOff() throws Exception {
        CameraManager cameras = restartWithFlash();
        longPress();
        tapItem(3, 5);
        service.destroy();
        assertFalse(shadowOf(cameras).getTorchMode("0"));
    }

    @Test
    public void opensFavoriteApps() {
        ComponentName mail = installApp("com.example.mail");
        ComponentName maps = installApp("com.example.maps");
        assertEquals(2, FavoriteApps.installed(service.get()).size());
        FavoriteApps.pick(service.get(), FavoriteApps.installed(service.get()));

        longPress();
        tapItem(4, 5);
        assertEquals(maps, nextActivity().getComponent());
        assertEquals(200, lp().width);

        shadowOf(service.get().getPackageManager()).removePackage("com.example.maps");
        shadowOf(service.get().getPackageManager()).removeActivity(maps);
        longPress();
        tapItem(3, 4);
        assertEquals(mail, nextActivity().getComponent());
    }

    @Test
    public void withoutFavoritesTheMenuOffersToPickThem() {
        longPress();
        tapItem(3, 4);
        Intent intent = nextActivity();
        assertEquals(MainActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue(intent.getBooleanExtra(MainActivity.EXTRA_PICK_APPS, false));
    }

    private void openPresets() {
        longPress();
        tapItem(0, 4);
    }

    private CameraManager restartWithFlash() throws Exception {
        service.destroy();
        CameraManager cameras = service.get().getSystemService(CameraManager.class);
        CameraCharacteristics flash = ShadowCameraCharacteristics.newCameraCharacteristics();
        ShadowCameraCharacteristics shadow = Shadow.extract(flash);
        shadow.set(CameraCharacteristics.FLASH_INFO_AVAILABLE, true);
        shadowOf(cameras).addCamera("0", flash);
        start();
        shadowOf(Looper.getMainLooper()).idle();
        return cameras;
    }

    private ComponentName installApp(String name) {
        ComponentName component = new ComponentName(name, name + ".Main");
        ShadowPackageManager pm = shadowOf(service.get().getPackageManager());
        pm.addActivityIfNotPresent(component);
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addIntentFilterForActivity(component, launcher);
        return component;
    }

    private Intent nextActivity() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private void quickTapItem(int index, int count) {
        double angle = 2 * Math.PI * index / count;
        float x = 110 + 70 * (float) Math.sin(angle), y = 110 - 70 * (float) Math.cos(angle);
        touch(MotionEvent.ACTION_DOWN, x, y);
        touch(MotionEvent.ACTION_UP, x, y);
        wait(Duration.ofMillis(100));
    }

    private void longPress() {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        wait(Duration.ofSeconds(1));
        touch(MotionEvent.ACTION_UP, 0, 0);
    }

    /** Taps the middle of a menu sector; item 0 is at the top. */
    private void tapItem(int index, int count) {
        double angle = 2 * Math.PI * index / count;
        tapAt(110 + 70 * (float) Math.sin(angle), 110 - 70 * (float) Math.cos(angle));
    }

    private void tapAt(float x, float y) {
        // The window manager is simulated, so give the view its new size by hand.
        view().layout(0, 0, lp().width, lp().height);
        touch(MotionEvent.ACTION_DOWN, x, y);
        touch(MotionEvent.ACTION_UP, x, y);
        wait(Duration.ofSeconds(1));
    }

    private void wait(Duration duration) {
        shadowOf(Looper.getMainLooper()).idleFor(duration);
    }

    private boolean isRinging() {
        return shadowOf(service.get().getSystemService(Vibrator.class)).isVibrating();
    }

    private Object timerNotification() {
        return shadowOf(service.get().getSystemService(NotificationManager.class)).getNotification(2);
    }

    private AlarmManager alarmManager() {
        return (AlarmManager) service.get().getSystemService(Context.ALARM_SERVICE);
    }

    private List<ShadowAlarmManager.ScheduledAlarm> alarms() {
        return shadowOf(alarmManager()).getScheduledAlarms();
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
