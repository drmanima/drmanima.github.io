package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.SearchManager;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.PointF;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import org.junit.After;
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
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowCameraCharacteristics;
import org.robolectric.shadows.ShadowNotificationListenerService;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowSpeechRecognizer;
import org.robolectric.shadows.ShadowTextToSpeech;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.shadows.ShadowWindowManagerImpl;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/** Screen is 400x800 px at density 1, so dp and px are the same. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 34}, qualifiers = "w400dp-h800dp-mdpi")
public class ClockServiceTest {

    private ServiceController<ClockService> service;
    private StatusMonitorTest.FakeCalendar calendar;

    @Before
    public void setUp() {
        start();
        service.get().getSystemService(AudioManager.class)
                .setStreamVolume(AudioManager.STREAM_MUSIC, 5, 0);
    }

    @After
    public void tearDown() {
        if (ScreenControl.get() != null) ScreenControl.get().onUnbind(null);
    }

    private void start() {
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
        tapItem("1 MIN");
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
        tapItem("1 MIN");
        wait(Duration.ofSeconds(125));
        assertFalse(isRinging());
        assertNotNull(timerNotification());
    }

    @Test
    public void timerWakesASleepingPhone() {
        openPresets();
        long before = SystemClock.elapsedRealtime();
        tapItem("5 MIN");
        assertEquals(1, alarms().size());
        long at = alarms().get(0).getTriggerAtMs();
        assertTrue("at " + (at - before), at - before >= 300_000 && at - before < 301_000);

        service.destroy();
        assertTrue(alarms().isEmpty());
    }

    @Test
    public void pausedTimerDoesNotRing() {
        openPresets();
        tapItem("1 MIN");
        longPress();
        tapItem("PAUSE");
        assertTrue(alarms().isEmpty());
        wait(Duration.ofMinutes(5));
        assertFalse(isRinging());

        longPress();
        tapItem("WEITER");
        wait(Duration.ofMinutes(1));
        assertTrue(isRinging());
    }

    @Test
    public void extendedTimerRingsLater() {
        openPresets();
        tapItem("1 MIN");
        longPress();
        tapItem("+1 MIN");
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
        tapItem("STOPP UHR");
        assertEquals(64, lp().width);
        assertEquals(400 - 64, lp().x);
        assertEquals(y, lp().y);
        assertTrue(alarms().isEmpty());
    }

    @Test
    public void timerSurvivesAKilledServiceButNotAReboot() {
        Settings.Global.putInt(service.get().getContentResolver(), Settings.Global.BOOT_COUNT, 7);
        openPresets();
        tapItem("5 MIN");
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
        tapItem("1 MIN");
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
        for (int i = 0; i < 3; i++) quickTapItem("LAUTER");
        wait(Duration.ofSeconds(1));
        assertEquals(8, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        tapItem("LEISER");
        assertEquals(7, audio.getStreamVolume(AudioManager.STREAM_MUSIC));

        assertEquals("still open", 220, lp().width);
        wait(Duration.ofSeconds(9));
        assertEquals("closes by itself", 200, lp().width);
    }

    @Test
    public void doubleTapOnTimerDoesNotStartAPreset() {
        longPress();
        view().layout(0, 0, lp().width, lp().height);
        quickTapItem("TIMER");
        quickTapAt(110, 40); // the same place again, which is now a preset
        wait(Duration.ofSeconds(1));
        assertTrue(alarms().isEmpty());
        assertEquals(220, lp().width);
    }

    @Test
    public void runningTimerStillLeadsToTheQuickMenu() {
        openPresets();
        tapItem("1 MIN");
        longPress();
        tapItem("MENÜ");
        tapItem("TIMER"); // back to its controls
        tapItem("ENDE");
        assertTrue(alarms().isEmpty());
        assertEquals(200, lp().width);
    }

    @Test
    public void switchesTheLight() throws Exception {
        CameraManager cameras = restartWithFlash();
        longPress();
        tapItem("LICHT AN");
        assertTrue(shadowOf(cameras).getTorchMode("0"));
        assertEquals(200, lp().width);
        longPress();
        tapItem("LICHT AUS");
        assertFalse(shadowOf(cameras).getTorchMode("0"));
    }

    @Test
    public void closingTheClockTurnsItsLightOff() throws Exception {
        CameraManager cameras = restartWithFlash();
        longPress();
        tapItem("LICHT AN");
        service.destroy();
        assertFalse(shadowOf(cameras).getTorchMode("0"));
    }

    @Test
    public void opensFavoriteApps() {
        ComponentName mail = installApp("com.example.mail", "Mail");
        ComponentName maps = installApp("com.example.maps", "Maps");
        assertEquals(2, FavoriteApps.installed(service.get()).size());
        FavoriteApps.pick(service.get(), FavoriteApps.installed(service.get()));

        longPress();
        tapItem("Maps");
        assertEquals(maps, nextActivity().getComponent());
        assertEquals(200, lp().width);

        shadowOf(service.get().getPackageManager()).removePackage("com.example.maps");
        shadowOf(service.get().getPackageManager()).removeActivity(maps);
        longPress();
        tapItem("Mail");
        assertEquals(mail, nextActivity().getComponent());
    }

    @Test
    public void withoutFavoritesTheMenuOffersToPickThem() {
        longPress();
        tapItem("APPS WÄHLEN");
        Intent intent = nextActivity();
        assertEquals(MainActivity.class.getName(), intent.getComponent().getClassName());
        assertTrue(intent.getBooleanExtra(MainActivity.EXTRA_PICK_APPS, false));
    }

    @Test
    public void announcesTheTimeOnRequest() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        longPress();
        tapItem("ANSAGE");
        assertEquals(200, lp().width);
        String text = letSpeak();
        assertTrue(text, text.contains("Es ist ") && text.contains(" Uhr"));
        assertTrue("engine is released", shadowOf(tts()).isShutdown());
    }

    @Test
    public void aTapStopsTheAnnouncementAndNothingElse() {
        longPress();
        tapItem("ANSAGE");
        assertFalse(shadowOf(tts()).isShutdown());
        tap();
        assertTrue(shadowOf(tts()).isShutdown());
        assertEquals(200, lp().width);
        tap();
        assertEquals("the next tap collapses again", 64, lp().width);
    }

    @Test
    public void saysWhyItStaysSilent() {
        longPress();
        tapItem("ANSAGE");
        letSpeak(); // German is not installed
        assertEquals("Keine deutsche Sprachausgabe gefunden", ShadowToast.getTextOfLatestToast());

        service.get().getSystemService(AudioManager.class)
                .setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        TextToSpeech before = tts();
        longPress();
        tapItem("ANSAGE");
        assertEquals("Medienlautstärke ist auf 0", ShadowToast.getTextOfLatestToast());
        assertSame(before, tts());
    }

    @Test
    public void aHangingSpeechEngineIsGivenUp() {
        longPress();
        tapItem("ANSAGE");
        wait(Duration.ofSeconds(61));
        assertTrue(shadowOf(tts()).isShutdown());
    }

    @Test
    public void announcesTheEndOfTheTimerWhileItRings() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        openPresets();
        tapItem("5 MIN");
        wait(Duration.ofMinutes(5));
        assertEquals("Dein Timer über 5 Minuten ist abgelaufen.", letSpeak());
        assertTrue(isRinging());
    }

    @Test
    public void timerRingsWithoutAnnouncementIfSwitchedOff() {
        prefs().edit().putBoolean(ClockService.PREF_SPEAK_TIMER, false).apply();
        openPresets();
        tapItem("1 MIN");
        wait(Duration.ofMinutes(1));
        assertTrue(isRinging());
        assertNull(tts());
    }

    @Test
    public void announcesAppointmentsOnceTenMinutesBefore() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        switchRemindersOn();
        remindOfAppointmentIn(15 * 60);
        assertEquals(1, alarms().size());
        assertEquals(calendar.begin - ClockService.REMIND_BEFORE, alarms().get(0).getTriggerAtMs());
        assertNull(tts());

        remindOfAppointmentIn(10 * 60 - 1);
        assertEquals("In 10 Minuten beginnt: Zahnarzt.", letSpeak());
        assertTrue(alarms().isEmpty());
        TextToSpeech first = tts();
        remind();
        assertSame("only once", first, tts());
    }

    @Test
    public void doesNotAnnounceAppointmentsThatAreAlmostHere() throws Exception {
        switchRemindersOn();
        remindOfAppointmentIn(5 * 60);
        assertNull(tts());
    }

    @Test
    public void keepsQuietAboutAppointmentsWhenMuted() throws Exception {
        switchRemindersOn();
        service.get().getSystemService(AudioManager.class)
                .setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        remindOfAppointmentIn(10 * 60 - 1);
        assertNull(tts());
    }

    @Test
    public void switchingRemindersOffCancelsTheWakeUp() throws Exception {
        switchRemindersOn();
        remindOfAppointmentIn(15 * 60);
        assertEquals(1, alarms().size());
        prefs().edit().putBoolean(ClockService.PREF_SPEAK_EVENTS, false).apply();
        remindOfAppointmentIn(10 * 60 - 1);
        assertTrue(alarms().isEmpty());
        assertNull(tts());
    }

    @Test
    public void wakeUpsReachTheService() {
        new WakeReceiver().onReceive(service.get(), new Intent(ClockService.ACTION_REMIND));
        Intent started = shadowOf(RuntimeEnvironment.getApplication()).getNextStartedService();
        assertEquals(ClockService.class.getName(), started.getComponent().getClassName());
        assertEquals(ClockService.ACTION_REMIND, started.getAction());
    }

    @Test
    public void speakButtonOpensTheMicrophone() {
        longPress();
        tapItem("SPRECHEN");
        assertEquals(200, lp().width);
        assertEquals(ListenActivity.class.getName(), nextActivity().getComponent().getClassName());
        assertNull("not before the microphone may be used", ShadowSpeechRecognizer.getLatestSpeechRecognizer());
    }

    @Test
    public void listensInGermanAndIfPossibleOffline() {
        listen();
        Intent intent = recognizer().getLastRecognizerIntent();
        assertEquals("de-DE", intent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
        assertTrue(intent.getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false));
    }

    @Test
    public void asksTheInternetIfThePhoneCannotDoItAlone() {
        listen();
        fail(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE);
        assertFalse(recognizer().getLastRecognizerIntent()
                .getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true));
        hear("Timer 10 Minuten");
        assertEquals(1, alarms().size());

        listen();
        assertFalse("remembers it", recognizer().getLastRecognizerIntent()
                .getBooleanExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true));
        fail(SpeechRecognizer.ERROR_NETWORK);
        assertEquals("Die Spracherkennung ist nicht erreichbar", ShadowToast.getTextOfLatestToast());
        assertTrue(recognizer().isDestroyed());
    }

    @Test
    public void voiceStartsATimer() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        long before = SystemClock.elapsedRealtime();
        listen();
        hear("Dscharvis Timer 10 Minuten");
        assertTrue(recognizer().isDestroyed());
        assertEquals(before + 600_000, alarms().get(0).getTriggerAtMs(), 5_000);
        assertEquals("Timer über 10 Minuten läuft.", letSpeak());
    }

    @Test
    public void voiceStopsTheTimer() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        openPresets();
        tapItem("5 MIN");
        listen();
        hear("Timer stopp");
        assertTrue(alarms().isEmpty());
        assertEquals("Timer beendet.", letSpeak());
        listen();
        hear("Timer stopp");
        assertEquals("Es läuft kein Timer.", letSpeak());
    }

    @Test
    public void asksHowLongTheTimerShouldRun() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        listen();
        hear("Stell einen Timer");
        assertTrue(alarms().isEmpty());
        assertEquals("Wie lange? Sag zum Beispiel: Timer 10 Minuten.", letSpeak());
    }

    @Test
    public void voiceOpensAnApp() throws Exception {
        installApp("com.example.mail", "Mail");
        ComponentName maps = installApp("com.example.maps", "Google Maps");
        listen();
        hear("öffne Mapps", "öffne Maps");
        waitForApps();
        assertEquals(maps, nextActivity().getComponent());
    }

    @Test
    public void voiceOpensAnAppByItsNickname() throws Exception {
        ComponentName bank = installApp("com.example.tan", "S-pushTAN");
        FavoriteApps.setNickname(service.get(), bank, "Bank");
        listen();
        hear("öffne Bank");
        waitForApps();
        assertEquals(bank, nextActivity().getComponent());
    }

    @Test
    public void letsTheUserChooseBetweenSimilarApps() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        installApp("com.example.maps", "Google Maps");
        ComponentName go = installApp("com.example.go", "Maps Go");
        listen();
        hear("öffne Maps");
        waitForApps();
        assertNull(nextActivity());
        assertEquals(Arrays.asList("Google Maps", "Maps Go"), menuLabels());
        assertEquals("Welche meinst du?", letSpeak());
        tapItem("Maps Go");
        assertEquals(go, nextActivity().getComponent());
        assertEquals(200, lp().width);
    }

    @Test
    public void saysIfThereIsNoSuchApp() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        installApp("com.example.mail", "Mail");
        listen();
        hear("öffne Netflix");
        waitForApps();
        assertNull(nextActivity());
        assertEquals("Ich finde keine App namens netflix.", letSpeak());
    }

    @Test
    public void voiceSwitchesTheLight() throws Exception {
        CameraManager cameras = restartWithFlash();
        for (int i = 0; i < 2; i++) {
            listen();
            hear("Licht an");
            assertTrue("stays on", shadowOf(cameras).getTorchMode("0"));
        }
        listen();
        hear("Licht aus");
        assertFalse(shadowOf(cameras).getTorchMode("0"));
    }

    @Test
    public void saysIfThereIsNoLight() {
        listen();
        hear("Licht an");
        assertEquals("Licht gerade nicht verfügbar", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void voiceChangesTheVolume() {
        AudioManager audio = service.get().getSystemService(AudioManager.class);
        listen();
        hear("lauter");
        assertEquals(6, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
        listen();
        hear("leiser");
        assertEquals(5, audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test
    public void answersQuestions() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        listen();
        hear("Wie spät ist es");
        String text = letSpeak();
        assertTrue(text, text.startsWith("Es ist ") && text.contains(" Uhr"));

        listen();
        hear("Was steht an");
        assertEquals("Ich darf deinen Kalender noch nicht lesen. Erlaube das in der App.", letSpeak());

        switchRemindersOn();
        remindOfAppointmentIn(60 * 60);
        listen();
        hear("Was steht an");
        text = letSpeak();
        assertTrue(text, text.endsWith(": Zahnarzt."));
    }

    @Test
    public void callsAfterSayingWhom() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Ich rufe Anna Müller an.", letSpeak());
        assertNull("not before the user could object", nextActivity());
        finishSpeaking();
        wait(Duration.ofSeconds(2));
        assertCalls(Intent.ACTION_CALL, "0171 1111111");
        wait(Duration.ofSeconds(20));
        assertNull("only once", nextActivity());
    }

    @Test
    public void aTapStopsTheCallAndNothingElse() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        letSpeak();
        tap();
        assertEquals("Anruf abgebrochen", ShadowToast.getTextOfLatestToast());
        wait(Duration.ofSeconds(20));
        assertNull(nextActivity());
        assertEquals(200, lp().width);

        listen();
        hear("Ruf Anna an");
        waitForApps();
        letSpeak();
        longPress();
        wait(Duration.ofSeconds(20));
        assertNull(nextActivity());
        assertTrue(menuLabels().isEmpty());
    }

    @Test
    public void aTapStopsTheCallWhileTheNameIsStillSpoken() throws Exception {
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertFalse(shadowOf(tts()).isShutdown());
        tap();
        assertTrue(shadowOf(tts()).isShutdown());
        wait(Duration.ofSeconds(20));
        assertNull(nextActivity());
    }

    @Test
    public void aNewCommandOrClosingTheClockStopsTheCall() throws Exception {
        mute();
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        listen();
        hear("Licht aus");
        wait(Duration.ofSeconds(20));
        assertNull(nextActivity());

        listen();
        hear("Ruf Anna an");
        waitForApps();
        service.destroy();
        wait(Duration.ofSeconds(20));
        assertNull(nextActivity());
    }

    @Test
    public void callsWithoutSpeakingIfThePhoneIsMuted() throws Exception {
        mute();
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Ich rufe Anna Müller an. Antippen = abbrechen", ShadowToast.getTextOfLatestToast());
        wait(Duration.ofSeconds(2));
        assertNull(nextActivity());
        wait(Duration.ofSeconds(3));
        assertCalls(Intent.ACTION_CALL, "0171 1111111");
    }

    @Test
    public void aHangingSpeechEngineDoesNotDelayTheCallForLong() throws Exception {
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        wait(Duration.ofSeconds(9));
        assertCalls(Intent.ACTION_CALL, "0171 1111111");
        wait(Duration.ofMinutes(2));
        assertNull(nextActivity());
    }

    @Test
    public void asksWhomToCall() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        PhoneBookTest.FakeContacts contacts = allowCalls();
        contacts.add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Anna Schmidt", "0171 2222222", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Wen meinst du?", letSpeak());
        assertEquals(Arrays.asList("Anna Müller", "Anna Schmidt"), menuLabels());
        tapItem("Anna Schmidt");
        assertCalls(Intent.ACTION_CALL, "0171 2222222");
    }

    @Test
    public void asksIfItIsNotSureWhomToCall() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        allowCalls().add("Jana Meyer", "0171 1111111", Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Jana Maier an");
        waitForApps();
        assertEquals("Meinst du Jana Meyer? Dann tippe auf den Namen.", letSpeak());
        wait(Duration.ofSeconds(2));
        assertNull(nextActivity());
        tapItem("Jana Meyer");
        assertCalls(Intent.ACTION_CALL, "0171 1111111");
    }

    @Test
    public void asksWhichNumberToCall() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        PhoneBookTest.FakeContacts contacts = allowCalls();
        contacts.add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        contacts.add("Anna Müller", "0431 222222", Phone.TYPE_HOME);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Welche Nummer von Anna Müller?", letSpeak());
        assertEquals(2, menuLabels().size());
        assertTrue(menuLabels().toString(), menuLabels().get(1).endsWith(" …2222"));
        tapItem(menuLabels().get(1));
        assertCalls(Intent.ACTION_CALL, "0431 222222");
    }

    @Test
    public void saysWhyItCannotCall() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        listen();
        hear("Ruf Anna an");
        assertEquals("Ich darf deine Kontakte noch nicht lesen. Erlaube das in der App.", letSpeak());

        PhoneBookTest.FakeContacts contacts = allowCalls();
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Ich finde anna nicht in deinen Kontakten.", letSpeak());

        for (int i = 0; i < 9; i++) contacts.add("Anna " + i, "0171 111111" + i, Phone.TYPE_MOBILE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        assertEquals("Da passen zu viele. Sag bitte auch den Nachnamen.", letSpeak());
        assertTrue(menuLabels().isEmpty());
    }

    @Test
    public void onlyShowsTheNumberIfItMayNotCall() throws Exception {
        mute();
        allowCalls().add("Anna Müller", "0171 1111111", Phone.TYPE_MOBILE);
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.CALL_PHONE);
        listen();
        hear("Ruf Anna an");
        waitForApps();
        wait(Duration.ofSeconds(5));
        assertCalls(Intent.ACTION_DIAL, "0171 1111111");
    }

    @Test
    public void showsASpokenNumberBeforeCallingIt() {
        listen();
        hear("Ruf 0171 1234567 an");
        assertCalls(Intent.ACTION_DIAL, "01711234567");
    }

    @Test
    public void controlsTheMusicOfAnyApp() {
        for (Object[] c : new Object[][]{{"Pause", KeyEvent.KEYCODE_MEDIA_PAUSE},
                {"Weiter", KeyEvent.KEYCODE_MEDIA_PLAY}, {"Nächstes Lied", KeyEvent.KEYCODE_MEDIA_NEXT},
                {"Vorheriges Lied", KeyEvent.KEYCODE_MEDIA_PREVIOUS}}) {
            listen();
            hear((String) c[0]);
            assertTrue("waits until the music is back", mediaKeys().isEmpty());
            wait(Duration.ofSeconds(1));
            List<KeyEvent> keys = mediaKeys();
            assertEquals(2, keys.size());
            assertEquals(c[1], keys.get(0).getKeyCode());
            assertEquals(KeyEvent.ACTION_DOWN, keys.get(0).getAction());
            assertEquals(c[1], keys.get(1).getKeyCode());
            assertEquals(KeyEvent.ACTION_UP, keys.get(1).getAction());
            shadowOf(service.get().getSystemService(AudioManager.class)).clearDispatchedMediaKeyEvents();
        }
    }

    @Test
    public void looksForMusicInTheAppTheUserNames() {
        installPlayer("com.example.spotify", "Spotify");
        installPlayer("com.example.tube", "YouTube Music");
        assertPlays("highway to hell", "com.example.spotify", "Spiel Highway to Hell auf Spotify");
        assertPlays("ein hoch auf uns", null, "Spiel ein Hoch auf uns");
        assertPlays("", "com.example.spotify", "Spiel Musik auf Spotify");
        assertPlays("", "com.example.tube", "Spiel YouTube Music");
    }

    @Test
    public void saysIfNoAppCanLookForMusic() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        installApp("com.example.mail", "Mail");
        listen();
        hear("Spiel Highway to Hell");
        assertNull(nextActivity());
        assertEquals("Ich finde keine App, die Musik auf Zuruf spielt.", letSpeak());
    }

    @Test
    public void setsAReminder() {
        mute();
        listen();
        hear("Erinnere mich in 20 Minuten an die Pizza");
        assertTrue(lastToast(), lastToast().matches("Okay, ich erinnere dich .* um .*: Pizza\\."));
        Reminders.Reminder reminder = Reminders.all(service.get()).get(0);
        assertEquals("Pizza", reminder.text);
        assertEquals(20 * 60_000, reminder.at - System.currentTimeMillis(), 61_000);
    }

    @Test
    public void takesTheGuessThatHasATime() {
        mute();
        listen();
        hear("Erinnere mich um neuen an die Pizza", "Erinnere mich morgen um neun an die Pizza");
        assertEquals("Okay, ich erinnere dich morgen um 9 Uhr: Pizza.", lastToast());
    }

    @Test
    public void saysWhyItCannotRemind() {
        mute();
        for (String[] c : new String[][]{
                {"Erinnere mich an die Pizza",
                        "Sag bitte auch, wann. Zum Beispiel: Erinnere mich um 15 Uhr an den Einkauf."},
                {"Erinnere mich heute um 0 Uhr an die Pizza", "Das ist schon vorbei."},
                {"Erinnere mich jeden Tag um 9 an die Pizza",
                        "Regelmäßig erinnern kann ich noch nicht, nur an einem bestimmten Tag."}}) {
            listen();
            hear(c[0]);
            assertEquals(c[1], lastToast());
        }
        assertTrue(Reminders.all(service.get()).isEmpty());
    }

    @Test
    public void saysIfTheUserWouldNotSeeTheReminder() {
        mute();
        shadowOf(service.get().getSystemService(NotificationManager.class)).setNotificationsEnabled(false);
        listen();
        hear("Erinnere mich morgen um 9 an die Pizza");
        assertEquals("Okay, ich erinnere dich morgen um 9 Uhr: Pizza."
                + " Erlaube der Uhr aber bitte noch Mitteilungen.", lastToast());
    }

    @Test
    public void listsReminders() {
        mute();
        remember("Pizza", "Rossmann");
        listen();
        hear("Welche Erinnerungen habe ich");
        assertTrue(lastToast(), lastToast().contains("Pizza") && lastToast().contains("Rossmann"));
    }

    @Test
    public void deletesTheReminderTheUserNames() {
        mute();
        remember("Pizza", "zu Rossmann gehen");
        listen();
        hear("Lösch die Erinnerung an Rossmann");
        assertTrue(lastToast(), lastToast().startsWith("Gelöscht: ") && lastToast().endsWith("zu Rossmann gehen."));
        assertEquals("Pizza", Reminders.all(service.get()).get(0).text);
        listen();
        hear("Lösch die Erinnerung");
        assertTrue("there is only one", Reminders.all(service.get()).isEmpty());
        listen();
        hear("Lösch die Erinnerung");
        assertEquals("Du hast keine Erinnerungen.", lastToast());
    }

    @Test
    public void deletesTheLastOneOrAll() {
        mute();
        remember("Pizza", "Rossmann", "Müll");
        Reminders.add(service.get(), System.currentTimeMillis() + 60_000, "neu");
        listen();
        hear("Lösch die letzte Erinnerung");
        assertTrue(lastToast(), lastToast().endsWith("neu."));
        assertEquals(3, Reminders.all(service.get()).size());
        listen();
        hear("Lösch alle Erinnerungen");
        assertEquals("Alle 3 Erinnerungen gelöscht.", lastToast());
        assertTrue(Reminders.all(service.get()).isEmpty());
    }

    @Test
    public void asksWhichReminderToDelete() {
        mute();
        remember("Pizza", "Rossmann");
        listen();
        hear("Lösch die Erinnerung");
        assertEquals("Welche soll ich löschen?", lastToast());
        assertEquals(2, Reminders.all(service.get()).size());
        assertTrue(menuLabels().get(1), menuLabels().get(1).endsWith(" Rossmann"));
        tapItem(menuLabels().get(1));
        assertEquals("Pizza", Reminders.all(service.get()).get(0).text);
        assertEquals(1, Reminders.all(service.get()).size());

        remember("Rossmann");
        listen();
        hear("Lösch die Erinnerung an Rosmann");
        assertEquals("not sure enough", 2, Reminders.all(service.get()).size());
        assertEquals("Welche soll ich löschen?", lastToast());
    }

    @Test
    public void deletesAReminderByItsTime() {
        mute();
        listen();
        hear("Erinnere mich morgen um 9 Uhr an die Pizza");
        listen();
        hear("Lösch die Erinnerung morgen um 10 Uhr");
        assertEquals("there is only one, but it is another one", 1, Reminders.all(service.get()).size());
        assertEquals("Welche soll ich löschen?", lastToast());
        listen();
        hear("Lösch die Erinnerung morgen um 9 Uhr");
        assertTrue(Reminders.all(service.get()).isEmpty());
    }

    @Test
    public void plansRemindersAgainThatTheSystemHasForgotten() {
        remember("Pizza");
        AlarmManager am = service.get().getSystemService(AlarmManager.class);
        for (ShadowAlarmManager.ScheduledAlarm a : new ArrayList<>(alarms())) am.cancel(a.operation);
        assertTrue(alarms().isEmpty());
        Robolectric.buildService(ClockService.class).create();
        assertEquals(1, alarms().size());
    }

    @Test
    public void saysAReminderAloud() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        Intent speak = new Intent(ClockService.ACTION_SPEAK_REMINDER)
                .putExtra(ClockService.EXTRA_TEXT, "Erinnerung: Pizza.");
        service.get().onStartCommand(speak, 0, 2);
        assertEquals("Erinnerung: Pizza.", letSpeak());
    }

    @Test
    public void doesNotSayAReminderIfThePhoneIsSilent() {
        service.get().getSystemService(AudioManager.class).setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
        service.get().onStartCommand(new Intent(ClockService.ACTION_SPEAK_REMINDER)
                .putExtra(ClockService.EXTRA_TEXT, "Erinnerung: Pizza."), 0, 2);
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance());
    }

    @Test
    public void setsTheAlarmOfThePhone() {
        mute();
        listen();
        hear("Weck mich um 16:45 Uhr");
        Intent set = nextActivity();
        assertEquals(AlarmClock.ACTION_SET_ALARM, set.getAction());
        assertEquals(16, set.getIntExtra(AlarmClock.EXTRA_HOUR, -1));
        assertEquals(45, set.getIntExtra(AlarmClock.EXTRA_MINUTES, -1));
        assertTrue(set.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, false));
        assertTrue((set.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);

        // What the alarm app does with it
        Calendar alarm = Calendar.getInstance();
        alarm.set(Calendar.HOUR_OF_DAY, 16);
        alarm.set(Calendar.MINUTE, 45);
        alarm.set(Calendar.SECOND, 0);
        if (alarm.getTimeInMillis() <= System.currentTimeMillis()) alarm.add(Calendar.DAY_OF_YEAR, 1);
        alarmManager().setAlarmClock(new AlarmManager.AlarmClockInfo(alarm.getTimeInMillis(), null),
                PendingIntent.getActivity(service.get(), 9, new Intent("ring"), PendingIntent.FLAG_IMMUTABLE));
        wait(Duration.ofSeconds(4));
        assertTrue(lastToast(), lastToast().matches("Der Wecker klingelt (heute|morgen) um 16 Uhr 45\\."));
    }

    @Test
    public void admitsThatTheAlarmIsNotSet() {
        mute();
        listen();
        hear("Weck mich um 7");
        wait(Duration.ofSeconds(4));
        assertEquals("Der Wecker ist noch nicht gestellt. Entsperre dein Handy oder schau in die Uhr-App.",
                lastToast());
    }

    @Test
    public void saysWhichAlarmsItCannotSet() {
        mute();
        for (String[] c : new String[][]{
                {"Stell den Wecker", "Auf wie viel Uhr? Sag zum Beispiel: Weck mich um 7 Uhr."},
                {"Weck mich übermorgen um 7",
                        "Der Wecker reicht nur 24 Stunden weit. Für später nimm eine Erinnerung."},
                {"Weck mich jeden Tag um 7", "Regelmäßige Wecker stellst du in der Uhr-App."}}) {
            listen();
            hear(c[0]);
            assertEquals(c[1], lastToast());
            assertNull(c[0], nextActivity());
        }
    }

    @Test
    public void showsTheAlarms() {
        mute();
        listen();
        hear("Lösch den Wecker");
        assertEquals(AlarmClock.ACTION_SHOW_ALARMS, nextActivity().getAction());
        listen();
        hear("Wann klingelt der Wecker");
        assertEquals("Es ist kein Wecker gestellt.", lastToast());
    }

    @Test
    public void tapsOnAButtonByItsName() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo cancel = screen.addButton("Abbrechen"), send = screen.addButton("Senden");
        listen();
        hear("Tippe auf Senden");
        waitForApps();
        assertFalse("waits until the screen for listening is gone", ScreenControlTest.isTapped(send));
        letScreenSettle();
        assertTrue(ScreenControlTest.isTapped(send));
        assertFalse(ScreenControlTest.isTapped(cancel));
        assertEquals(0, numbers());
        assertFalse(isListening());
    }

    @Test
    public void numbersEverythingUntilTheUserIsDone() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo first = screen.addButton("Anna"), second = screen.addButton("Bernd");
        listen();
        hear("Zeig Nummern");
        letScreenSettle();
        assertEquals(2, numbers());
        assertTrue(isListening());

        hear("2");
        assertEquals("the old numbers are gone at once", 0, numbers());
        screen.addButton("Neu");
        letScreenSettle();
        assertTrue(ScreenControlTest.isTapped(second));
        assertFalse(ScreenControlTest.isTapped(first));
        assertEquals("numbers what is there now", 3, numbers());

        hear("runter");
        letScreenSettle();
        assertEquals(1, shadowOf(screen.service).getGesturesDispatched().size());
        assertEquals(3, numbers());

        hear("zurück");
        letScreenSettle();
        assertEquals(Arrays.asList(AccessibilityService.GLOBAL_ACTION_BACK),
                shadowOf(screen.service).getGlobalActionsPerformed());
        assertEquals(3, numbers());

        hear("fertig");
        letScreenSettle();
        assertEquals(0, numbers());
        assertFalse(isListening());
    }

    @Test
    public void silenceOrAnotherCommandRemovesTheNumbers() throws Exception {
        mute();
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Anna");
        showNumbers();
        fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
        letScreenSettle();
        assertEquals(0, numbers());
        assertFalse(isListening());

        showNumbers();
        hear("Timer 10 Minuten");
        letScreenSettle();
        assertEquals(0, numbers());
        assertFalse(isListening());
        assertEquals("Timer über 10 Minuten läuft.", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void asksOnceMoreIfItDoesNotUnderstandTheNumber() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo button = screen.addButton("Anna");
        showNumbers();
        hear("9");
        assertEquals("Die Nummer 9 gibt es hier nicht", ShadowToast.getTextOfLatestToast());
        assertEquals(1, numbers());
        assertTrue(isListening());
        hear("Banane");
        letScreenSettle();
        assertEquals("but not forever, it might be the television", 0, numbers());
        assertFalse(isListening());
        assertFalse(ScreenControlTest.isTapped(button));
    }

    @Test
    public void aTapOnTheClockRemovesTheNumbers() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Anna");
        showNumbers();
        tap();
        assertEquals(0, numbers());
        assertFalse(isListening());
        assertEquals("and does nothing else", 200, lp().width);

        showNumbers();
        hear("1");
        tap();
        letScreenSettle();
        assertEquals("they do not come back", 0, numbers());
        assertEquals(200, lp().width);
        tap();
        assertEquals(64, lp().width);
    }

    @Test
    public void closingTheClockRemovesTheNumbers() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Anna");
        showNumbers();
        service.destroy();
        letScreenSettle();
        assertTrue(views().isEmpty());
    }

    @Test
    public void aRingingTimerRemovesTheNumbers() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Anna");
        listen();
        hear("Timer 5 Sekunden");
        showNumbers();
        wait(Duration.ofSeconds(5));
        assertTrue(isRinging());
        assertEquals(0, numbers());
    }

    @Test
    public void asksWhichOneItShouldTap() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Abbrechen");
        AccessibilityNodeInfo first = screen.addButton("Anna Müller"), second = screen.addButton("Anna Beck");
        listen();
        hear("Tippe auf Anna");
        letScreenSettle();
        assertEquals("only what fits", 2, numbers());
        assertFalse("would hear itself", isListening());
        assertEquals("Welches meinst du? Sag die Nummer.", letSpeak());
        assertTrue(isListening());
        hear("zwei");
        letScreenSettle();
        assertTrue(ScreenControlTest.isTapped(second));
        assertFalse(ScreenControlTest.isTapped(first));
        assertEquals("the question is answered", 0, numbers());
        assertFalse(isListening());
    }

    @Test
    public void doesNotTapIfTheNameOnlyComesClose() throws Exception {
        mute();
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo button = screen.addButton("Löschen");
        listen();
        hear("Tippe auf Lösche");
        letScreenSettle();
        assertFalse(ScreenControlTest.isTapped(button));
        assertEquals("Welches meinst du? Sag die Nummer.", ShadowToast.getTextOfLatestToast());
        assertEquals(1, numbers());
        assertTrue(isListening());
    }

    @Test
    public void aTapWhileItAsksEndsTheQuestion() throws Exception {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        screen.addButton("Anna Müller");
        screen.addButton("Anna Beck");
        listen();
        hear("Tippe auf Anna");
        letScreenSettle();
        assertFalse(shadowOf(tts()).isShutdown());
        tap();
        assertTrue(shadowOf(tts()).isShutdown());
        assertEquals(0, numbers());
        assertFalse(isListening());
    }

    @Test
    public void saysWhatItCannotTap() throws Exception {
        mute();
        listen();
        hear("Tippe auf Senden");
        letScreenSettle();
        assertEquals("Ich darf den Bildschirm noch nicht bedienen. Erlaube das in der App.",
                ShadowToast.getTextOfLatestToast());

        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        listen();
        hear("Zeig Nummern");
        letScreenSettle();
        assertEquals("Ich finde hier nichts zum Antippen.", ShadowToast.getTextOfLatestToast());

        screen.addButton("Abbrechen");
        listen();
        hear("Tippe auf Senden");
        letScreenSettle();
        assertEquals("Ich finde hier kein „senden“. Sag „Zeig Nummern“, dann kannst du es auswählen.",
                ShadowToast.getTextOfLatestToast());
        assertFalse(isListening());
    }

    @Test
    public void doesNotTapOnAScreenThatHasChanged() throws Exception {
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo button = screen.addButton(null);
        AccessibilityNodeInfo name = screen.addText(button, "Anna");
        showNumbers();
        name.setText("Bernd");
        hear("1");
        letScreenSettle();
        assertFalse(ScreenControlTest.isTapped(button));
        assertEquals("Der Bildschirm hat sich geändert", ShadowToast.getTextOfLatestToast());
        assertEquals(1, numbers());
        assertTrue(isListening());
    }

    @Test
    public void doesNotTapWhileTheScreenIsLocked() throws Exception {
        mute();
        ScreenControlTest.FakeScreen screen = new ScreenControlTest.FakeScreen();
        AccessibilityNodeInfo button = screen.addButton("Anna");
        showNumbers();
        shadowOf(service.get().getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        hear("1");
        letScreenSettle();
        assertFalse(ScreenControlTest.isTapped(button));
        assertEquals("Entsperre dafür zuerst dein Handy.", ShadowToast.getTextOfLatestToast());
        assertEquals(0, numbers());
    }

    @Test
    public void handsAQuestionToTheAi() {
        installApp(Ai.CLAUDE.packageName, "Claude");
        acceptText(installApp(Ai.CHATGPT.packageName, "ChatGPT"));
        listen();
        hear("Frag ChatGPT, was ist ein Quasar?");
        Intent question = nextActivity();
        assertEquals(Intent.ACTION_SEND, question.getAction());
        assertEquals(Ai.CHATGPT.packageName, question.getPackage());
        assertEquals("text/plain", question.getType());
        assertEquals("Was ist ein Quasar?", question.getStringExtra(Intent.EXTRA_TEXT));
        assertTrue((question.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        assertNull(clipboard().getPrimaryClip());
    }

    @Test
    public void copiesTheQuestionIfTheAiDoesNotTakeText() {
        ComponentName claude = installApp(Ai.CLAUDE.packageName, "Claude");
        listen();
        hear("Frag Claude, was ist ein Quasar?");
        assertEquals(claude, nextActivity().getComponent());
        assertEquals("Was ist ein Quasar?",
                clipboard().getPrimaryClip().getItemAt(0).getText().toString());
        assertEquals("Frage kopiert: lange ins Textfeld tippen und einfügen",
                ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void opensTheAiIfThereIsNoQuestion() {
        ComponentName claude = installApp(Ai.CLAUDE.packageName, "Claude");
        acceptText(claude);
        listen();
        hear("Frag Claude");
        assertEquals(claude, nextActivity().getComponent());
        assertNull(clipboard().getPrimaryClip());
    }

    @Test
    public void saysIfTheAiIsNotInstalled() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        listen();
        hear("Frag Claude, was ist ein Quasar?");
        assertNull(nextActivity());
        assertEquals("Ich finde die App von Claude nicht auf deinem Handy.", letSpeak());
    }

    @Test
    public void readsWhatTheAisHaveToSay() {
        ShadowTextToSpeech.addLanguageAvailability(Locale.GERMANY);
        listen();
        hear("Was sagen meine KIs");
        assertEquals("Ich darf deine Mitteilungen noch nicht lesen. Erlaube das in der App.", letSpeak());

        AiNotificationsTest.allow(service.get());
        listen();
        hear("Was sagen meine KIs");
        assertEquals("Ich komme gerade nicht an deine Mitteilungen. Versuch es gleich noch einmal.", letSpeak());
        assertEquals(1, ShadowNotificationListenerService.getRebindRequestCount());

        ServiceController<AiNotifications> notifications =
                Robolectric.buildService(AiNotifications.class).create();
        notifications.get().onListenerConnected();
        try {
            AiNotificationsTest.show(notifications.get(), Ai.CLAUDE, 1, "Abgleich", "Kein neuer Stand.");
            AiNotificationsTest.show(notifications.get(), Ai.CHATGPT, 2, "Plan", "Fertig.");
            listen();
            hear("Was sagt Claude");
            String text = letSpeak();
            assertTrue(text, text.startsWith("Claude ") && text.endsWith(": Abgleich. Kein neuer Stand."));
            listen();
            hear("Was sagen meine KIs");
            text = letSpeak();
            assertTrue(text, text.contains("Abgleich") && text.contains("Plan. Fertig."));
        } finally {
            notifications.destroy();
        }
    }

    @Test
    public void showsTheAnswerIfThePhoneIsMuted() {
        service.get().getSystemService(AudioManager.class)
                .setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        listen();
        hear("Timer 10 Minuten");
        assertNull(tts());
        assertEquals("Timer über 10 Minuten läuft.", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void showsWhatItDidNotUnderstand() {
        listen();
        hear("Wie wird das Wetter");
        assertEquals("Das kenne ich nicht: „Wie wird das Wetter“", ShadowToast.getTextOfLatestToast());
        listen();
        fail(SpeechRecognizer.ERROR_NO_MATCH);
        assertEquals("Ich habe nichts verstanden", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void saysIfThePhoneHasNoSpeechRecognition() {
        service.get().onStartCommand(new Intent(ClockService.ACTION_LISTEN), 0, 2);
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
        assertEquals("Keine Spracherkennung auf diesem Handy gefunden", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void aTapStopsListeningAndNothingElse() {
        listen();
        tap();
        assertTrue(recognizer().isDestroyed());
        assertEquals(200, lp().width);
        tap();
        assertEquals("the next tap collapses again", 64, lp().width);
    }

    @Test
    public void leavingTheListeningScreenStopsListening() {
        listen();
        service.get().onStartCommand(new Intent(ClockService.ACTION_STOP_LISTENING), 0, 2);
        assertTrue(recognizer().isDestroyed());
    }

    @Test
    public void closingTheClockStopsListening() {
        listen();
        service.destroy();
        assertTrue(recognizer().isDestroyed());
    }

    @Test
    public void aHangingRecognizerIsGivenUp() {
        listen();
        wait(Duration.ofSeconds(21));
        assertTrue(recognizer().isDestroyed());
    }

    @Test
    public void theTimerRingsEvenWhileListening() {
        openPresets();
        tapItem("1 MIN");
        wait(Duration.ofSeconds(50));
        listen();
        wait(Duration.ofSeconds(10));
        assertTrue(recognizer().isDestroyed());
        assertTrue(isRinging());
    }

    @Test
    public void doesNotTalkWhileListening() throws Exception {
        switchRemindersOn();
        listen();
        remindOfAppointmentIn(10 * 60 - 1);
        assertNull(tts());
    }

    @Test
    public void musicPausesWhileListening() {
        ShadowAudioManager audio = shadowOf(service.get().getSystemService(AudioManager.class));
        listen();
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, audio.getLastAudioFocusRequest().durationHint);
        assertNull(audio.getLastAbandonedAudioFocusRequest());
        hear("lauter");
        assertNotNull(audio.getLastAbandonedAudioFocusRequest());
    }

    /** What {@link ListenActivity} does once it is visible. */
    private void listen() {
        ShadowPackageManager pm = shadowOf(service.get().getPackageManager());
        ComponentName google = new ComponentName("com.example.google", "Recognition");
        pm.addServiceIfNotPresent(google);
        pm.addIntentFilterForService(google, new IntentFilter(RecognitionService.SERVICE_INTERFACE));
        service.get().onStartCommand(new Intent(ClockService.ACTION_LISTEN), 0, 2);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private ShadowSpeechRecognizer recognizer() {
        return shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
    }

    /** The recognizer understands one of these. */
    private void hear(String... guesses) {
        Bundle results = new Bundle();
        results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                new ArrayList<>(Arrays.asList(guesses)));
        recognizer().triggerOnResults(results);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void fail(int error) {
        recognizer().triggerOnError(error);
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** The names of the apps are read in the background. */
    private void waitForApps() throws InterruptedException {
        for (int i = 0; i < 10; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private void switchRemindersOn() {
        shadowOf(RuntimeEnvironment.getApplication())
                .grantPermissions(Manifest.permission.READ_CALENDAR);
        prefs().edit().putBoolean(ClockService.PREF_SPEAK_EVENTS, true).apply();
        calendar = Robolectric.setupContentProvider(
                StatusMonitorTest.FakeCalendar.class, CalendarContract.AUTHORITY);
    }

    /** The simulated wall clock stands still, so the appointment moves instead. */
    private void remindOfAppointmentIn(int seconds) throws InterruptedException {
        calendar.begin = System.currentTimeMillis() + seconds * 1000L;
        remind();
    }

    /** What the wake-up for an appointment does, including the wait for the calendar. */
    private void remind() throws InterruptedException {
        service.get().onStartCommand(new Intent(ClockService.ACTION_REMIND), 0, 2);
        for (int i = 0; i < 10; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private SharedPreferences prefs() {
        return service.get().getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE);
    }

    private TextToSpeech tts() {
        return ShadowTextToSpeech.getLastTextToSpeechInstance();
    }

    /** The speech engine gets ready and speaks to the end. */
    private String letSpeak() {
        shadowOf(tts()).getOnInitListener().onInit(TextToSpeech.SUCCESS);
        shadowOf(Looper.getMainLooper()).idle();
        return shadowOf(tts()).getLastSpokenText();
    }

    private void openPresets() {
        longPress();
        tapItem("TIMER");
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

    private ComponentName installApp(String name, String label) {
        ComponentName component = new ComponentName(name, name + ".Main");
        ShadowPackageManager pm = shadowOf(service.get().getPackageManager());
        ActivityInfo info = pm.addActivityIfNotPresent(component);
        info.nonLocalizedLabel = label;
        pm.addOrUpdateActivity(info);
        IntentFilter launcher = new IntentFilter(Intent.ACTION_MAIN);
        launcher.addCategory(Intent.CATEGORY_LAUNCHER);
        pm.addIntentFilterForActivity(component, launcher);
        return component;
    }

    /** One hour apart, starting in an hour. */
    private void remember(String... texts) {
        long at = System.currentTimeMillis();
        for (String text : texts) Reminders.add(service.get(), at += 3_600_000, text);
    }

    private static String lastToast() {
        return ShadowToast.getTextOfLatestToast();
    }

    private void showNumbers() throws InterruptedException {
        listen();
        hear("Zeig Nummern");
        letScreenSettle();
        assertTrue(numbers() > 0);
        assertTrue(isListening());
    }

    /** Lets two seconds pass, including what the clock does with the screen in the background. */
    private void letScreenSettle() throws InterruptedException {
        for (int i = 0; i < 20; i++) {
            Thread[] threads = new Thread[Thread.activeCount() + 10];
            Thread.enumerate(threads);
            for (Thread t : threads) {
                if (t != null && t.getName().equals("screen")) t.join(5000);
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
        }
    }

    /** How many numbers are on the screen. */
    private int numbers() {
        int count = 0;
        for (View v : views()) {
            if (v instanceof NumbersView) count += ((NumbersView) v).count();
        }
        return count;
    }

    private boolean isListening() {
        SpeechRecognizer latest = ShadowSpeechRecognizer.getLatestSpeechRecognizer();
        return latest != null && !shadowOf(latest).isDestroyed();
    }

    private PhoneBookTest.FakeContacts allowCalls() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
                Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE);
        return Robolectric.setupContentProvider(
                PhoneBookTest.FakeContacts.class, ContactsContract.AUTHORITY);
    }

    private void assertCalls(String action, String number) {
        Intent call = nextActivity();
        assertNotNull(call);
        assertEquals(action, call.getAction());
        assertEquals("tel", call.getData().getScheme());
        assertEquals(number, call.getData().getSchemeSpecificPart());
        assertTrue((call.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    private void mute() {
        service.get().getSystemService(AudioManager.class)
                .setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
    }

    private void finishSpeaking() {
        shadowOf(tts()).getUtteranceProgressListener().onDone("jarvis");
        shadowOf(Looper.getMainLooper()).idle();
    }

    private List<KeyEvent> mediaKeys() {
        return shadowOf(service.get().getSystemService(AudioManager.class)).getDispatchedMediaKeyEvents();
    }

    private void installPlayer(String name, String label) {
        IntentFilter play = new IntentFilter(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
        play.addCategory(Intent.CATEGORY_DEFAULT);
        ShadowPackageManager pm = shadowOf(service.get().getPackageManager());
        pm.addIntentFilterForActivity(installApp(name, label), play);
        pm.getInternalMutablePackageInfo(name).applicationInfo.nonLocalizedLabel = label;
    }

    private void assertPlays(String query, String app, String said) {
        listen();
        hear(said);
        Intent play = nextActivity();
        assertNotNull(said, play);
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, play.getAction());
        assertEquals(said, query, play.getStringExtra(SearchManager.QUERY));
        assertEquals(said, app, play.getPackage());
        assertTrue((play.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
    }

    private void acceptText(ComponentName app) {
        IntentFilter share = new IntentFilter(Intent.ACTION_SEND);
        share.addCategory(Intent.CATEGORY_DEFAULT);
        try {
            share.addDataType("text/plain");
        } catch (IntentFilter.MalformedMimeTypeException e) {
            throw new AssertionError(e);
        }
        shadowOf(service.get().getPackageManager()).addIntentFilterForActivity(app, share);
    }

    private ClipboardManager clipboard() {
        return service.get().getSystemService(ClipboardManager.class);
    }

    private Intent nextActivity() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private void quickTapItem(String label) {
        PointF p = positionOf(label);
        quickTapAt(p.x, p.y);
    }

    private void quickTapAt(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y);
        touch(MotionEvent.ACTION_UP, x, y);
        wait(Duration.ofMillis(100));
    }

    private void longPress() {
        touch(MotionEvent.ACTION_DOWN, 0, 0);
        wait(Duration.ofSeconds(1));
        touch(MotionEvent.ACTION_UP, 0, 0);
    }

    private void tapItem(String label) {
        PointF p = positionOf(label);
        tapAt(p.x, p.y);
    }

    /** The middle of the menu sector with this label; the first one is at the top. */
    private PointF positionOf(String label) {
        List<String> labels = menuLabels();
        assertTrue(label + " is not in " + labels, labels.contains(label));
        double angle = 2 * Math.PI * labels.indexOf(label) / labels.size();
        return new PointF(110 + 70 * (float) Math.sin(angle), 110 - 70 * (float) Math.cos(angle));
    }

    private List<String> menuLabels() {
        List<String> labels = new ArrayList<>();
        List<MenuItem> menu = ((JarvisClockView) view()).menu;
        if (menu != null) for (MenuItem item : menu) labels.add(item.label.replace('\n', ' '));
        return labels;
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
