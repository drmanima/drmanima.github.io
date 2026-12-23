package de.drmanima.jarvisclock;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.MotionEvent;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowToast;

@RunWith(RobolectricTestRunner.class)
// Not 34: creating an activity there needs classes newer than compileSdk 34.
@Config(sdk = {28, 33})
public class ListenActivityTest {

    private static final String[] MICROPHONE = {Manifest.permission.RECORD_AUDIO};

    private final ActivityController<ListenActivity> controller =
            Robolectric.buildActivity(ListenActivity.class);
    private final ListenActivity activity = controller.get();

    @After
    public void close() {
        ListenActivity.close();
    }

    @Test
    public void listensAsSoonAsItIsVisible() {
        allowMicrophone();
        controller.create().start();
        assertNull(nextAction());
        controller.resume();
        assertEquals(ClockService.ACTION_LISTEN, nextAction());
        controller.pause().resume();
        assertNull("only once", nextAction());
    }

    @Test
    public void asksForTheMicrophoneFirst() {
        controller.create().start().resume();
        assertArrayEquals(MICROPHONE, shadowOf(activity).getLastRequestedPermission().requestedPermissions);
        assertNull(nextAction());

        controller.pause();
        allowMicrophone();
        activity.onRequestPermissionsResult(1, MICROPHONE, new int[]{PackageManager.PERMISSION_GRANTED});
        controller.resume();
        assertEquals(ClockService.ACTION_LISTEN, nextAction());
    }

    @Test
    public void givesUpWithoutTheMicrophone() {
        controller.create().start().resume();
        activity.onRequestPermissionsResult(1, MICROPHONE, new int[]{PackageManager.PERMISSION_DENIED});
        assertTrue(activity.isFinishing());
        assertNull(nextAction());
        assertEquals("Ohne Mikrofon kann ich dich nicht hören. Du kannst es in den Einstellungen der App erlauben.",
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aTapNextToTheClockStopsListening() {
        allowMicrophone();
        controller.create().start().resume();
        nextAction();
        activity.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5, 5, 0));
        assertTrue(activity.isFinishing());
        controller.pause().stop();
        assertEquals(ClockService.ACTION_STOP_LISTENING, nextAction());
    }

    @Test
    public void doesNotStayBehindOtherApps() {
        allowMicrophone();
        controller.create().start().resume();
        nextAction();
        assertFalse(activity.isFinishing());
        controller.pause().stop();
        assertTrue(activity.isFinishing());
        assertEquals(ClockService.ACTION_STOP_LISTENING, nextAction());
    }

    @Test
    public void closedByTheClockItDoesNotAnswerBack() {
        allowMicrophone();
        controller.create().start().resume();
        nextAction();
        ListenActivity.close();
        assertTrue(activity.isFinishing());
        controller.pause().stop().destroy();
        assertNull(nextAction());
    }

    private void allowMicrophone() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(MICROPHONE);
    }

    private String nextAction() {
        Intent intent = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        return intent == null ? null : intent.getAction();
    }
}
