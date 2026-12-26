package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Process;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34})
public class AiNotificationsTest {

    private ServiceController<AiNotifications> service;

    @Before
    public void setUp() {
        service = Robolectric.buildService(AiNotifications.class).create();
        service.get().onListenerConnected();
    }

    @After
    public void tearDown() {
        if (service != null) service.destroy();
    }

    @Test
    public void readsOnlyTheAisNewestFirst() {
        show(service.get(), Ai.CLAUDE, 1, "Abgleich", "Fertig.");
        show(service.get(), Ai.CHATGPT, 3, "Plan", "Steht.");
        show(service.get(), "com.whatsapp", 4, "Mama", "Ruf mal an");
        show(service.get(), Ai.CLAUDE, 2, "Frage", "Darf ich?");
        assertEquals(Arrays.asList("CHATGPT 3 Plan. Steht.", "CLAUDE 2 Frage. Darf ich?",
                "CLAUDE 1 Abgleich. Fertig."), current(null));
        assertEquals(Collections.singletonList("CHATGPT 3 Plan. Steht."), current(Ai.CHATGPT));
    }

    @Test
    public void readsTheLongText() {
        Notification.Builder n = notification("Abgleich", "Kurz");
        n.setStyle(new Notification.BigTextStyle().bigText("Die ganze Antwort."));
        show(service.get(), Ai.CLAUDE.packageName, 1, n.build());
        assertEquals(Collections.singletonList("CLAUDE 1 Abgleich. Die ganze Antwort."), current(null));
    }

    @Test
    public void readsOnlyWhatMakesSenseAloud() {
        show(service.get(), Ai.CLAUDE, 9, "Claude", "**Drei** Punkte:\n- `eins`\n- zwei ✅\n\nMehr: https://claude.ai/x?y=1");
        show(service.get(), Ai.CLAUDE, 8, "Hallo Welt", "Hallo Welt, wie geht es?");
        show(service.get(), Ai.CLAUDE, 7, "Nur Titel", "");
        show(service.get(), Ai.CLAUDE, 6, "", "");
        assertEquals(Arrays.asList("CLAUDE 9 Drei Punkte: eins. zwei. Mehr: Link",
                "CLAUDE 8 Hallo Welt, wie geht es?", "CLAUDE 7 Nur Titel"), current(null));
    }

    @Test
    public void ignoresNotificationsThatAreNoMessages() {
        show(service.get(), Ai.CHATGPT.packageName, 1,
                notification("Sprachmodus", "läuft").setOngoing(true).build());
        assertTrue(current(null).isEmpty());
    }

    @Test
    public void readsASummaryOnlyIfThereIsNothingElse() {
        show(service.get(), Ai.CLAUDE.packageName, 5,
                notification("2 neue Nachrichten", "").setGroup("g").setGroupSummary(true).build());
        assertEquals(Collections.singletonList("CLAUDE 5 2 neue Nachrichten"), current(null));
        show(service.get(), Ai.CLAUDE.packageName, 4,
                notification("Abgleich", "Fertig.").setGroup("g").build());
        assertEquals(Collections.singletonList("CLAUDE 4 Abgleich. Fertig."), current(null));
    }

    @Test
    public void knowsWhetherAndroidHasConnectedIt() {
        assertTrue(current(null).isEmpty());
        service.get().onListenerDisconnected();
        assertNull(AiNotifications.current(null));
        service.get().onListenerConnected();
        assertTrue(current(null).isEmpty());
        service.destroy();
        service = null;
        assertNull(AiNotifications.current(null));
    }

    @Test
    public void knowsWhetherTheUserAllowedIt() {
        Context context = RuntimeEnvironment.getApplication();
        assertFalse(AiNotifications.isAllowed(context));
        Settings.Secure.putString(context.getContentResolver(), "enabled_notification_listeners",
                "com.example/com.example.Listener");
        assertFalse(AiNotifications.isAllowed(context));
        allow(context);
        assertTrue(AiNotifications.isAllowed(context));
    }

    /** As the user does it in the phone's settings. */
    static void allow(Context context) {
        Settings.Secure.putString(context.getContentResolver(), "enabled_notification_listeners",
                "com.example/com.example.Listener:"
                        + new ComponentName(context, AiNotifications.class).flattenToString());
    }

    static void show(AiNotifications service, Ai ai, long at, String title, String text) {
        show(service, ai.packageName, at, title, text);
    }

    private static void show(AiNotifications service, String app, long at, String title, String text) {
        show(service, app, at, notification(title, text).build());
    }

    private static void show(AiNotifications service, String app, long at, Notification notification) {
        shadowOf(service).addActiveNotification(new StatusBarNotification(app, app, (int) at, null,
                1, 1, 0, notification, Process.myUserHandle(), at));
    }

    private static Notification.Builder notification(String title, String text) {
        return new Notification.Builder(RuntimeEnvironment.getApplication(), "c")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text);
    }

    private static List<String> current(Ai only) {
        List<String> lines = new ArrayList<>();
        for (AiNotifications.Message m : AiNotifications.current(only)) {
            lines.add(m.ai + " " + m.at + " " + m.text);
        }
        return lines;
    }
}
