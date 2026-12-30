package de.drmanima.jarvisclock;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Switch;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowPackageManager;

import java.util.ArrayList;

@RunWith(RobolectricTestRunner.class)
// Not 34: creating an activity there needs classes newer than compileSdk 34.
@Config(sdk = {28, 33})
public class MainActivityTest {

    @Test
    public void picksAtMostFourApps() throws Exception {
        ShadowPackageManager pm = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        for (String name : "a b c d e f".split(" ")) {
            ComponentName app = new ComponentName("com.example." + name, "com.example." + name + ".Main");
            pm.addActivityIfNotPresent(app);
            pm.addIntentFilterForActivity(app, launcher);
        }
        MainActivity activity = Robolectric.buildActivity(MainActivity.class,
                new Intent().putExtra(MainActivity.EXTRA_PICK_APPS, true)).setup().get();
        AlertDialog dialog = awaitDialog();
        ListView list = dialog.getListView();
        assertEquals(6, list.getCount());

        for (int i = 0; i < 5; i++) shadowOf(list).performItemClick(i);
        assertTrue(list.isItemChecked(3));
        assertFalse("the fifth is refused", list.isItemChecked(4));
        shadowOf(list).performItemClick(0); // swap the first for the last
        shadowOf(list).performItemClick(5);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();

        StringBuilder picked = new StringBuilder();
        for (FavoriteApps.App app : FavoriteApps.picked(activity)) {
            picked.append(app.component.getPackageName().substring(12));
        }
        assertEquals("bcdf", picked.toString());
    }

    @Test
    public void givesAnAppANickname() throws Exception {
        ComponentName app = new ComponentName("com.example.tan", "com.example.tan.Main");
        ShadowPackageManager pm = shadowOf(RuntimeEnvironment.getApplication().getPackageManager());
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addActivityIfNotPresent(app);
        pm.addIntentFilterForActivity(app, launcher);
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();

        nameFirstApp(activity, " Bank ");
        assertEquals("Bank", FavoriteApps.installed(activity).get(0).nickname);
        assertTrue(nameFirstApp(activity, "").contains("„Bank“"));
        assertEquals("", FavoriteApps.installed(activity).get(0).nickname);
    }

    @Test
    @Config(sdk = 33)
    public void listeningForTheNameNeedsTheMicrophone() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        Switch wake = wakeSwitch(controller.get());
        assertFalse(wake.isChecked());

        wake.performClick();
        assertArrayEquals(new String[]{Manifest.permission.RECORD_AUDIO},
                shadowOf(controller.get()).getLastRequestedPermission().requestedPermissions);
        controller.get().onRequestPermissionsResult(
                shadowOf(controller.get()).getLastRequestedPermission().requestCode,
                new String[]{Manifest.permission.RECORD_AUDIO}, new int[]{PackageManager.PERMISSION_DENIED});
        assertFalse("off again without the permission", wake.isChecked());
        assertFalse(isWakeWordOn());

        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        wake.performClick();
        assertTrue(wake.isChecked());
        assertTrue(isWakeWordOn());
    }

    @Test
    @Config(sdk = 33)
    public void aRunningClockLearnsOfTheChange() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        wakeSwitch(controller.get()).performClick();
        assertNull("the clock is not running", nextService());

        ServiceController<ClockService> clock = Robolectric.buildService(ClockService.class).create();
        wakeSwitch(controller.get()).performClick();
        assertEquals(ClockService.class.getName(), nextService().getComponent().getClassName());
        controller.pause().resume();
        assertEquals("opening the app gives the clock the microphone back",
                ClockService.class.getName(), nextService().getComponent().getClassName());

        clock.destroy();
        controller.pause().resume();
        assertNull(nextService());
    }

    @Test
    @Config(sdk = 28)
    public void oldPhonesCannotListenForTheName() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertNull(wakeSwitch(activity));
    }

    @Test
    public void asksForThePermissionsToCall() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        View button = button(controller.get(), "Anrufen per Sprache erlauben");
        assertEquals(View.VISIBLE, button.getVisibility());
        button.performClick();
        assertArrayEquals(new String[]{Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE},
                shadowOf(controller.get()).getLastRequestedPermission().requestedPermissions);

        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.READ_CONTACTS);
        controller.pause().resume();
        assertEquals("calling is still missing", View.VISIBLE, button.getVisibility());
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.CALL_PHONE);
        controller.pause().resume();
        assertEquals(View.GONE, button.getVisibility());
    }

    @Test
    public void explainsTheAccessToNotificationsBeforeAskingForIt() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        View button = button(controller.get(), "Mitteilungen meiner KIs vorlesen");
        assertEquals(View.VISIBLE, button.getVisibility());

        button.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        String text = shadowOf(dialog).getMessage().toString();
        assertTrue(text, text.contains("nur die von Claude und ChatGPT"));
        // Since Android 13, apps from outside the Play Store have to be unlocked first.
        boolean needsUnlocking = Build.VERSION.SDK_INT >= 33;
        assertEquals(text, needsUnlocking, text.contains("Eingeschränkte Einstellungen zulassen"));

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, nextActivity().getAction());
        if (needsUnlocking) {
            button.performClick();
            ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            Intent info = nextActivity();
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, info.getAction());
            assertEquals("package:" + controller.get().getPackageName(), info.getDataString());
        }

        AiNotificationsTest.allow(controller.get());
        controller.pause().resume();
        assertEquals(View.GONE, button.getVisibility());
    }

    @Test
    public void explainsWhatScreenControlMeansBeforeAskingForIt() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        button(controller.get(), "Bildschirm per Sprache bedienen").performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        String text = shadowOf(dialog).getMessage().toString();
        assertTrue(text, text.contains("alles lesen"));
        assertTrue(text, text.contains("Banking"));
        assertEquals(text, Build.VERSION.SDK_INT >= 33, text.contains("Eingeschränkte Einstellungen zulassen"));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(Settings.ACTION_ACCESSIBILITY_SETTINGS, nextActivity().getAction());
    }

    @Test
    public void switchesScreenControlOffAgain() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        ScreenControlTest.allow();
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        controller.pause().resume();
        button(controller.get(), "Bildschirm-Bedienung ausschalten").performClick();
        assertNull(ScreenControl.get());
        assertNull("no dialog", ShadowAlertDialog.getLatestAlertDialog());
        assertNotNull(button(controller.get(), "Bildschirm per Sprache bedienen"));
    }

    @Test
    public void plansRemindersAgainThatTheSystemHasForgotten() {
        Application app = RuntimeEnvironment.getApplication();
        Reminders.add(app, System.currentTimeMillis() + 3_600_000, "Pizza");
        AlarmManager am = app.getSystemService(AlarmManager.class);
        am.cancel(shadowOf(am).peekNextScheduledAlarm().operation);
        assertNull(shadowOf(am).peekNextScheduledAlarm());
        Robolectric.buildActivity(MainActivity.class).setup();
        assertNotNull(shadowOf(am).peekNextScheduledAlarm());
    }

    @Test
    public void showsAndDeletesReminders() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        View button = button(controller.get(), "Erinnerungen ansehen");
        button.performClick();
        assertTrue(shadowOf(ShadowAlertDialog.getLatestAlertDialog()).getMessage().toString()
                .contains("Erinnere mich"));

        long at = System.currentTimeMillis();
        Reminders.add(controller.get(), at + 3_600_000, "Pizza");
        Reminders.add(controller.get(), at + 7_200_000, "");
        button.performClick();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        CharSequence[] items = shadowOf(dialog).getItems();
        assertEquals(2, items.length);
        assertTrue(items[0].toString(), items[0].toString().endsWith(": Pizza"));
        shadowOf(dialog).clickOnItem(0);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(1, Reminders.all(controller.get()).size());
        assertEquals("", Reminders.all(controller.get()).get(0).text);
    }

    private View button(MainActivity activity, String text) {
        ArrayList<View> found = new ArrayList<>();
        activity.findViewById(android.R.id.content)
                .findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT);
        return found.get(0);
    }

    private Intent nextActivity() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private Switch wakeSwitch(MainActivity activity) {
        ArrayList<View> found = new ArrayList<>();
        activity.findViewById(android.R.id.content)
                .findViewsWithText(found, "Auf „Hey Jarvis“ hören", View.FIND_VIEWS_WITH_TEXT);
        return found.isEmpty() ? null : (Switch) found.get(0);
    }

    private boolean isWakeWordOn() {
        return RuntimeEnvironment.getApplication()
                .getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(ClockService.PREF_WAKE_WORD, false);
    }

    private Intent nextService() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
    }

    /** Returns the app's line in the list. */
    private String nameFirstApp(MainActivity activity, String nickname) throws Exception {
        ShadowAlertDialog.reset();
        ArrayList<View> buttons = new ArrayList<>();
        activity.findViewById(android.R.id.content)
                .findViewsWithText(buttons, "Spitznamen für Apps", View.FIND_VIEWS_WITH_TEXT);
        buttons.get(0).performClick();
        ListView list = awaitDialog().getListView();
        String line = list.getItemAtPosition(0).toString();
        shadowOf(list).performItemClick(0);
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ((EditText) dialog.findViewById(android.R.id.edit)).setText(nickname);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        return line;
    }

    private AlertDialog awaitDialog() throws InterruptedException {
        for (int i = 0; i < 100 && ShadowAlertDialog.getLatestAlertDialog() == null; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        return ShadowAlertDialog.getLatestAlertDialog();
    }
}
