package de.drmanima.jarvisclock;

import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;

import java.util.List;

/**
 * Listens to one German sentence with the phone's own speech recognition. It only works while the
 * app may use the microphone: while {@link ListenActivity} is visible or the clock's service waits
 * for its name.
 */
final class Ear {

    /** After {@link #listen}, exactly one of onHeard and onFailed follows, unless it is stopped. */
    interface Listener {
        /** The user can speak from now on. */
        void onReady();

        /** @param guesses what the user may have said, likeliest first; never empty */
        void onHeard(List<String> guesses);

        /** @param denied Android did not let the app use the microphone */
        void onFailed(String reason, boolean denied);
    }

    private static final long TIMEOUT = 20_000;

    private final Context context;
    private final AudioManager audio;
    /** Pauses music, which would otherwise drown out the user. */
    private final AudioFocusRequest focus =
            new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build())
                    .build();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Attempt current;
    /** The phone cannot recognize German on its own. */
    private boolean needsInternet;

    Ear(Context context) {
        this.context = context;
        audio = context.getSystemService(AudioManager.class);
    }

    void listen(Listener listener) {
        stop();
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            listener.onFailed("Keine Spracherkennung auf diesem Handy gefunden", false);
            return;
        }
        audio.requestAudioFocus(focus);
        current = new Attempt(listener, needsInternet);
        main.postDelayed(() -> {
            if (current != null) current.fail(SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
        }, TIMEOUT);
    }

    boolean isListening() {
        return current != null;
    }

    void stop() {
        if (current == null) return;
        current.recognizer.destroy();
        current = null;
        main.removeCallbacksAndMessages(null);
        audio.abandonAudioFocusRequest(focus);
    }

    private static String reason(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "Ich habe nichts verstanden";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
            case SpeechRecognizer.ERROR_SERVER:
            case SpeechRecognizer.ERROR_SERVER_DISCONNECTED:
                return "Die Spracherkennung ist nicht erreichbar";
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return "Die Spracherkennung kann kein Deutsch";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "Die Spracherkennung darf das Mikrofon nicht nutzen";
            default:
                return "Die Spracherkennung klappt gerade nicht";
        }
    }

    private final class Attempt implements RecognitionListener {

        private final Listener listener;
        private final boolean online;
        final SpeechRecognizer recognizer = SpeechRecognizer.createSpeechRecognizer(context);

        Attempt(Listener listener, boolean online) {
            this.listener = listener;
            this.online = online;
            recognizer.setRecognitionListener(this);
            recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, !online));
        }

        void fail(int error) {
            if (current != this) return;
            Log.w("JarvisClock", "Speech recognition failed: " + error);
            stop();
            listener.onFailed(reason(error),
                    error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
        }

        @Override
        public void onReadyForSpeech(Bundle params) {
            if (current == this) listener.onReady();
        }

        @Override
        public void onResults(Bundle results) {
            if (current != this) return;
            List<String> guesses = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (guesses == null || guesses.isEmpty()) {
                fail(SpeechRecognizer.ERROR_NO_MATCH);
                return;
            }
            stop();
            listener.onHeard(guesses);
        }

        @Override
        public void onError(int error) {
            if (current != this) return;
            if (online || !isOfflineProblem(error)) {
                fail(error);
                return;
            }
            needsInternet = true;
            recognizer.destroy();
            current = new Attempt(listener, true);
        }

        private boolean isOfflineProblem(int error) {
            return error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE
                    || error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                    || error == SpeechRecognizer.ERROR_NETWORK
                    || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                    || error == SpeechRecognizer.ERROR_SERVER;
        }

        @Override public void onBeginningOfSpeech() { }
        @Override public void onRmsChanged(float rmsdB) { }
        @Override public void onBufferReceived(byte[] buffer) { }
        @Override public void onEndOfSpeech() { }
        @Override public void onPartialResults(Bundle partialResults) { }
        @Override public void onEvent(int eventType, Bundle params) { }
    }
}
