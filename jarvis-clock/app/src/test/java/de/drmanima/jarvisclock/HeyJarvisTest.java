package de.drmanima.jarvisclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.KeyguardManager;
import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioRecord;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowSpeechRecognizer;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.shadows.ShadowToneGenerator;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

/** The clock waits for its name, with the real models and a simulated microphone. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w400dp-h800dp-mdpi")
public class HeyJarvisTest {

    private final Microphone microphone = new Microphone();
    private ServiceController<? extends ClockService> service;

    @Before
    public void setUp() {
        ShadowAudioRecord.setSource(microphone);
        ShadowPackageManager pm = shadowOf(app().getPackageManager());
        ComponentName google = new ComponentName("com.example.google", "Recognition");
        pm.addServiceIfNotPresent(google);
        pm.addIntentFilterForService(google, new IntentFilter(RecognitionService.SERVICE_INTERFACE));
        app().getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(Manifest.permission.RECORD_AUDIO);
        switchOn(true);
    }

    @After
    public void tearDown() {
        if (service != null) service.destroy();
        ShadowAudioRecord.clearSource();
    }

    @Test
    public void listensToACommandAfterItsName() throws Exception {
        start();
        assertTrue(isMicrophoneOpen());
        microphone.play("guten_morgen.wav");
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer());

        microphone.play("hey_dscharvis.wav");
        waitUntil(() -> ShadowSpeechRecognizer.getLatestSpeechRecognizer() != null);
        assertEquals(1, ShadowToneGenerator.getPlayedTones().size());
        assertFalse("leaves the microphone to the speech recognition", isMicrophoneOpen());

        hear("Timer 10 Minuten");
        assertEquals("Timer über 10 Minuten läuft.", ShadowToast.getTextOfLatestToast());
        assertTrue("waits for its name again", isMicrophoneOpen());
    }

    @Test
    public void tellsAndroidThatItUsesTheMicrophone() {
        start();
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, service.get().getForegroundServiceType());
        assertEquals("Hört auf „Hey Jarvis“", notificationTitle());

        switchOn(false);
        restart();
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.get().getForegroundServiceType());
        assertEquals("Jarvis Uhr aktiv", notificationTitle());
    }

    @Test
    public void leavesTheMicrophoneAloneUnlessSwitchedOn() throws Exception {
        switchOn(false);
        start();
        assertFalse(isMicrophoneOpen());
        switchOn(true);
        restart();
        assertTrue(isMicrophoneOpen());
        switchOn(false);
        restart();
        assertFalse(isMicrophoneOpen());
    }

    @Test
    public void needsThePermission() throws Exception {
        shadowOf(RuntimeEnvironment.getApplication()).denyPermissions(Manifest.permission.RECORD_AUDIO);
        start();
        assertFalse(isMicrophoneOpen());
    }

    @Test
    @Config(sdk = 28)
    public void wouldBlockTheMicrophoneForOtherAppsBeforeAndroid10() throws Exception {
        start();
        assertFalse(isMicrophoneOpen());
    }

    @Test
    public void withTheScreenOffItOnlyWaitsWhileCharging() throws Exception {
        start();
        turnScreen(false);
        assertFalse(isMicrophoneOpen());
        plugIn(true);
        assertTrue(isMicrophoneOpen());
        plugIn(false);
        assertFalse(isMicrophoneOpen());
        turnScreen(true);
        assertTrue(isMicrophoneOpen());
    }

    @Test
    public void ignoresItsNameDuringACall() throws Exception {
        start();
        AudioManager audio = app().getSystemService(AudioManager.class);
        audio.setMode(AudioManager.MODE_IN_CALL);
        microphone.play("hey_dscharvis.wav");
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer());
        assertTrue(ShadowToneGenerator.getPlayedTones().isEmpty());

        audio.setMode(AudioManager.MODE_NORMAL);
        assertTrue(isMicrophoneOpen());
        microphone.play("hey_dscharvis.wav");
        waitUntil(() -> ShadowSpeechRecognizer.getLatestSpeechRecognizer() != null);
    }

    @Test
    public void doesNotWaitForItsNameWhileTheTimerRings() throws Exception {
        start();
        sayHeyJarvis();
        hear("Timer 1 Minute");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(1));
        assertFalse(isMicrophoneOpen());
        service.get().onStartCommand(new Intent(ClockService.ACTION_SILENCE), 0, 3);
        assertTrue(isMicrophoneOpen());
    }

    @Test
    public void closingTheClockReleasesTheMicrophone() throws Exception {
        start();
        assertTrue(isMicrophoneOpen());
        service.destroy();
        service = null;
        assertFalse(isMicrophoneOpen());
    }

    @Test
    public void worksWithoutTheNameIfAndroidRefusesTheMicrophone() throws Exception {
        BackgroundClockService.refuses = true;
        start(BackgroundClockService.class);
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, service.get().getForegroundServiceType());
        assertFalse(isMicrophoneOpen());
        assertEquals("Jarvis Uhr aktiv", notificationTitle());
    }

    @Test
    public void keepsTheMicrophoneWhenATimerWakesItInTheBackground() throws Exception {
        BackgroundClockService.refuses = false;
        start(BackgroundClockService.class);
        assertTrue(isMicrophoneOpen());
        BackgroundClockService.refuses = true;
        restart(ClockService.ACTION_TIMER_DONE);
        assertTrue(isMicrophoneOpen());
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                | ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE, service.get().getForegroundServiceType());
    }

    @Test
    public void comesToTheFrontIfAndroidRefusesTheSpeechRecognition() throws Exception {
        start();
        sayHeyJarvis();
        shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
                .triggerOnError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(ListenActivity.class.getName(), nextActivity().getComponent().getClassName());

        restart(ClockService.ACTION_LISTEN);
        shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
                .triggerOnError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull("does not try forever", nextActivity());
        assertEquals("Die Spracherkennung darf das Mikrofon nicht nutzen", ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void keepsPrivateThingsPrivateWhileLocked() throws Exception {
        shadowOf(app().getSystemService(KeyguardManager.class)).setIsDeviceLocked(true);
        start();
        for (String command : new String[]{"Was steht an", "öffne Maps",
                "Frag Claude wie spät es ist", "Was sagen meine KIs", "Ruf 0171 1234567 an",
                "Spiel Atemlos", "Tippe auf Senden", "Zeig Nummern", "Runter", "Zurück",
                "Welche Erinnerungen habe ich", "Lösch alle Erinnerungen", "Zeig meine Wecker"}) {
            ShadowToast.reset();
            sayHeyJarvis();
            hear(command);
            assertEquals("Entsperre dafür zuerst dein Handy.", ShadowToast.getTextOfLatestToast());
        }
        sayHeyJarvis();
        hear("Timer 10 Minuten");
        assertEquals("Timer über 10 Minuten läuft.", ShadowToast.getTextOfLatestToast());
    }

    /** Started while the app is not visible: Android 14 then refuses the microphone. */
    public static class BackgroundClockService extends ClockService {

        static boolean refuses;

        @Override
        void showNotification(Notification notification, int type) {
            if (refuses && (type & ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) != 0) {
                throw new SecurityException("must be in the eligible state");
            }
            super.showNotification(notification, type);
        }
    }

    private static final class Microphone implements ShadowAudioRecord.AudioRecordSource {

        final AtomicInteger reads = new AtomicInteger();
        private volatile ByteBuffer sound = ByteBuffer.allocate(0);

        @Override
        public int readInShortArray(short[] data, int offset, int size, boolean blocking) {
            reads.incrementAndGet();
            for (int i = 0; i < size; i++) {
                data[offset + i] = sound.remaining() < 2 ? 0 : sound.getShort();
            }
            try {
                Thread.sleep(1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return size;
        }

        /** Plays the recording to whoever listens and waits until it is over. */
        void play(String recording) throws Exception {
            sound = WakeWordTest.recording(recording);
            for (int i = 0; i < 500 && sound.remaining() >= 2
                    && ShadowSpeechRecognizer.getLatestSpeechRecognizer() == null; i++) {
                Thread.sleep(10);
                shadowOf(Looper.getMainLooper()).idle();
            }
            shadowOf(Looper.getMainLooper()).idle();
            sound = ByteBuffer.allocate(0);
        }
    }

    private void start() {
        start(ClockService.class);
    }

    private <T extends ClockService> void start(Class<T> type) {
        service = Robolectric.buildService(type, new Intent()).create().startCommand(0, 1);
    }

    private void restart() {
        restart(null);
    }

    private void restart(String action) {
        service.get().onStartCommand(new Intent(action), 0, 2);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void switchOn(boolean on) {
        app().getSharedPreferences(ClockService.PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(ClockService.PREF_WAKE_WORD, on).apply();
    }

    private void turnScreen(boolean on) {
        shadowOf(app().getSystemService(PowerManager.class)).turnScreenOn(on);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void plugIn(boolean plugged) {
        app().sendBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(BatteryManager.EXTRA_LEVEL, 50)
                .putExtra(BatteryManager.EXTRA_PLUGGED, plugged ? BatteryManager.BATTERY_PLUGGED_AC : 0));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void sayHeyJarvis() throws Exception {
        SpeechRecognizer before = ShadowSpeechRecognizer.getLatestSpeechRecognizer();
        assertTrue(isMicrophoneOpen());
        microphone.sound = WakeWordTest.recording("hey_dscharvis.wav");
        waitUntil(() -> ShadowSpeechRecognizer.getLatestSpeechRecognizer() != before);
        microphone.sound = ByteBuffer.allocate(0);
    }

    private void hear(String text) {
        Bundle results = new Bundle();
        results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,
                new ArrayList<>(Collections.singletonList(text)));
        shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer()).triggerOnResults(results);
        shadowOf(Looper.getMainLooper()).idle();
    }

    /** Whether someone keeps reading from it; loading the models may take a moment. */
    private boolean isMicrophoneOpen() throws InterruptedException {
        for (int i = 0; i < 15; i++) {
            Thread.sleep(20);
            shadowOf(Looper.getMainLooper()).idle();
        }
        int before = microphone.reads.get();
        for (int i = 0; i < 100 && microphone.reads.get() < before + 3; i++) Thread.sleep(2);
        return microphone.reads.get() >= before + 3;
    }

    private void waitUntil(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 500 && !condition.getAsBoolean(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(condition.getAsBoolean());
    }

    private String notificationTitle() {
        return shadowOf(service.get()).getLastForegroundNotification()
                .extras.getString(Notification.EXTRA_TITLE);
    }

    private Intent nextActivity() {
        return shadowOf(RuntimeEnvironment.getApplication()).getNextStartedActivity();
    }

    private static Context app() {
        return RuntimeEnvironment.getApplication();
    }
}
