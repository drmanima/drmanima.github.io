package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.AlarmManager;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Intent;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34})
public class RemindersTest {

    private static final long MINUTE = 60_000;

    private final Application app = RuntimeEnvironment.getApplication();
    private final long now = System.currentTimeMillis();

    @After
    public void tearDown() {
        ClockService.running = false;
    }

    @Test
    public void findsWhatItIsAbout() {
        assertText("Rossmann", "Erinnere mich an Rossmann");
        assertText("Müll", "Hey Jarvis, erinnere mich bitte an den Müll");
        assertText("Müll", "Kannst du mich an den Müll erinnern");
        assertText("in Rossmann gehen, noch einkaufen",
                "Stell mir eine Erinnerung ein, dass ich in Rossmann gehe, noch einkaufe");
        assertText("noch zu Rossmann gehen", "Stell eine Erinnerung ein dass ich noch zu Rossmann gehe");
        assertText("einkaufen", "Erinnere mich daran, dass ich einkaufen muss");
        assertText("Milch kaufen", "Erinnere mich daran, Milch zu kaufen");
        assertText("Anna anrufen", "Erinnere mich Anna anzurufen");
        assertText("deine Mutter anrufen", "Erinnere mich daran, meine Mutter anzurufen");
        assertText("Wäsche", "Erinnerung: Wäsche");
        assertText("Rossmann", "Kannst du mir eine Erinnerung für Rossmann einstellen");
        assertText("Betten machen", "Erinnere mich Betten machen");
        assertText("dass Anna Geburtstag hat", "Erinnere mich daran, dass Anna Geburtstag hat");
        assertText("Pizza aus dem Ofen holen", "Sag mir Bescheid, dass ich die Pizza aus dem Ofen hole");
        assertText("", "Stell eine Erinnerung");
        assertText("Rossmann", "Lösch die Erinnerung an Rossmann");
    }

    @Test
    public void remembersThemInOrder() {
        Reminders.add(app, now + 20 * MINUTE, "später");
        Reminders.add(app, now + 10 * MINUTE, "früher");
        assertEquals("[früher, später]", texts());
        assertEquals("wakes the phone for the first one", now + 10 * MINUTE, alarm().triggerAtTime);
        assertEquals(AlarmManager.RTC_WAKEUP, alarm().type);
        Reminders.add(app, now + 30 * MINUTE, "zuletzt");
        assertEquals("a later one changes nothing", now + 10 * MINUTE, alarm().triggerAtTime);
        Reminders.remove(app, Reminders.all(app).get(2));
        assertEquals("only one alarm at a time", 1, alarms().getScheduledAlarms().size());

        Reminders.remove(app, Reminders.all(app).get(0));
        assertEquals("[später]", texts());
        assertEquals(now + 20 * MINUTE, alarm().triggerAtTime);
        Reminders.remove(app, Reminders.all(app).get(0));
        assertTrue(alarms().getScheduledAlarms().isEmpty());
    }

    @Test
    public void remindsWhenItIsTime() {
        Reminders.add(app, now - 1, "zu Rossmann gehen");
        Reminders.add(app, now + 10 * MINUTE, "später");
        receive(null);
        List<Notification> shown = notifications();
        assertEquals(1, shown.size());
        assertEquals("Erinnerung", shown.get(0).extras.getString(Notification.EXTRA_TITLE));
        assertEquals("zu Rossmann gehen", shown.get(0).extras.getString(Notification.EXTRA_TEXT));
        assertEquals("shows when it was due, in case the phone was off", now - 1, shown.get(0).when);
        assertEquals("does not remind twice", "[später]", texts());
        assertEquals(now + 10 * MINUTE, alarm().triggerAtTime);
        assertNull("the clock is not there to speak", shadowOf(app).getNextStartedService());
    }

    @Test
    public void severalAtOnceDoNotReplaceEachOther() {
        Reminders.add(app, now - 1, "eins");
        Reminders.add(app, now - 1, "zwei");
        receive(null);
        assertEquals(2, notifications().size());
    }

    @Test
    public void theClockSaysItToo() {
        ClockService.running = true;
        Reminders.add(app, now - 1, "eins");
        Reminders.add(app, now - 1, "zwei");
        receive(null);
        Intent speak = shadowOf(app).getNextStartedService();
        assertEquals(ClockService.ACTION_SPEAK_REMINDER, speak.getAction());
        assertEquals("Erinnerung: eins. zwei.", speak.getStringExtra(ClockService.EXTRA_TEXT));
    }

    @Test
    public void survivesARestartAndAnUpdate() {
        for (String action : new String[]{Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED}) {
            Reminders.add(app, now + 10 * MINUTE, "später");
            for (ShadowAlarmManager.ScheduledAlarm a : new ArrayList<>(alarms().getScheduledAlarms())) {
                app.getSystemService(AlarmManager.class).cancel(a.operation);
            }
            assertTrue(alarms().getScheduledAlarms().isEmpty());
            receive(action);
            assertEquals(action, now + 10 * MINUTE, alarm().triggerAtTime);
            Reminders.remove(app, Reminders.all(app).get(0));
        }
    }

    private void receive(String action) {
        new ReminderReceiver().onReceive(app, new Intent(action));
    }

    private String texts() {
        List<String> texts = new ArrayList<>();
        for (Reminders.Reminder r : Reminders.all(app)) texts.add(r.text);
        return texts.toString();
    }

    private ShadowAlarmManager alarms() {
        return shadowOf(app.getSystemService(AlarmManager.class));
    }

    private ShadowAlarmManager.ScheduledAlarm alarm() {
        return alarms().peekNextScheduledAlarm();
    }

    private List<Notification> notifications() {
        return shadowOf(app.getSystemService(NotificationManager.class)).getAllNotifications();
    }

    private static void assertText(String expected, String said) {
        assertEquals(said, expected, Reminders.textOf(said));
    }
}
