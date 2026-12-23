package de.drmanima.jarvisclock;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;

import java.util.Locale;

/**
 * Speaks German text with the phone's own speech output. The engine only runs while it is needed;
 * a new announcement replaces the current one. All callbacks arrive on the main thread.
 */
final class Speaker {

    interface Listener {
        /** The voice can be heard from now on. */
        void onStart();

        /** Called exactly once, also after {@link #stop}; failed if nothing could be spoken. */
        void onEnd(boolean failed);
    }

    /** No announcement takes longer, so a hanging speech engine is given up after this. */
    private static final long TIMEOUT = 60_000;

    private final Context context;
    private final AudioManager audio;
    private final PowerManager.WakeLock wakeLock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Announcement current;

    Speaker(Context context) {
        this.context = context;
        audio = context.getSystemService(AudioManager.class);
        wakeLock = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisClock:speech");
        wakeLock.setReferenceCounted(false);
    }

    /** @param usage one of the USAGE constants of {@link AudioAttributes}; decides on the volume */
    void speak(String text, int usage, Listener listener) {
        stop();
        current = new Announcement(text, usage, listener);
        current.start();
    }

    boolean isSpeaking() {
        return current != null;
    }

    void stop() {
        if (current != null) current.end(false);
    }

    private final class Announcement extends UtteranceProgressListener {

        private final String text;
        private final Listener listener;
        private final AudioAttributes attributes;
        private final AudioFocusRequest focus;
        private final Runnable giveUp = () -> end(true);
        private TextToSpeech tts;

        Announcement(String text, int usage, Listener listener) {
            this.text = text;
            this.listener = listener;
            attributes = new AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build();
            // Music gets quieter while the clock speaks.
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(attributes)
                    .build();
        }

        void start() {
            wakeLock.acquire(TIMEOUT);
            main.postDelayed(giveUp, TIMEOUT);
            // Posted, because the engine may answer before the constructor has returned.
            tts = new TextToSpeech(context, status -> main.post(() -> onReady(status)));
        }

        private void onReady(int status) {
            if (current != this) return;
            if (status != TextToSpeech.SUCCESS
                    || tts.setLanguage(Locale.GERMANY) < TextToSpeech.LANG_AVAILABLE) {
                end(true);
                return;
            }
            preferOfflineVoice();
            tts.setPitch(0.9f);
            tts.setAudioAttributes(attributes);
            tts.setOnUtteranceProgressListener(this);
            audio.requestAudioFocus(focus);
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis") != TextToSpeech.SUCCESS) {
                end(true);
            }
        }

        /** Announcements contain appointments, which should not leave the phone. */
        private void preferOfflineVoice() {
            try {
                Voice voice = tts.getVoice();
                if (voice == null || !voice.isNetworkConnectionRequired()) return;
                for (Voice v : tts.getVoices()) {
                    if (v.getLocale().getLanguage().equals("de") && !v.isNetworkConnectionRequired()
                            && !v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) {
                        tts.setVoice(v);
                        return;
                    }
                }
            } catch (RuntimeException e) {
                // Some engines do not support listing voices; their default has to do.
                Log.w("JarvisClock", "Cannot choose a voice", e);
            }
        }

        void end(boolean failed) {
            if (current != this) return;
            current = null;
            main.removeCallbacks(giveUp);
            tts.stop();
            tts.shutdown();
            audio.abandonAudioFocusRequest(focus);
            if (wakeLock.isHeld()) wakeLock.release();
            listener.onEnd(failed);
        }

        @Override
        public void onStart(String id) {
            main.post(() -> {
                if (current == this) listener.onStart();
            });
        }

        @Override
        public void onDone(String id) {
            main.post(() -> end(false));
        }

        @Override
        public void onError(String id) {
            main.post(() -> end(true));
        }
    }
}
