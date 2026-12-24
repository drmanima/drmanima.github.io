package de.drmanima.jarvisclock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import ai.onnxruntime.OrtException;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Waits for "Hey Jarvis". The sound is only looked at here and is neither stored nor sent anywhere.
 * Once the name is heard, or if the microphone fails, it has to be started again.
 */
final class WakeWordListener {

    private final Runnable onHeard;
    private final PowerManager.WakeLock wakeLock;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    /** Loaded when first needed. Only for the worker. */
    private WakeWord wakeWord;
    private boolean broken;
    private Session current;

    /** @param onHeard called on the main thread, after the microphone has been released */
    WakeWordListener(Context context, Runnable onHeard) {
        this.onHeard = onHeard;
        wakeLock = context.getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JarvisClock:name");
    }

    void start() {
        if (current != null || broken) return;
        current = new Session();
        worker.execute(current);
    }

    void stop() {
        if (current == null) return;
        current.wanted = false;
        current = null;
    }

    void close() {
        stop();
        worker.execute(() -> {
            try {
                if (wakeWord != null) wakeWord.close();
            } catch (OrtException e) {
                Log.w("JarvisClock", "Cannot close the models", e);
            }
        });
        worker.shutdown();
    }

    private final class Session implements Runnable {

        private volatile boolean wanted = true;

        @Override
        public void run() {
            boolean heard = false;
            boolean failed = false;
            try {
                if (wanted) heard = listen();
            } catch (IOException | OrtException | LinkageError e) {
                Log.e("JarvisClock", "The models do not run on this phone", e);
                failed = true;
            } catch (RuntimeException e) {
                Log.w("JarvisClock", "Microphone not available", e);
            }
            finish(heard, failed);
        }

        private void finish(boolean heard, boolean failed) {
            main.post(() -> {
                if (failed) broken = true;
                if (current != this) return;
                current = null;
                if (heard) onHeard.run();
            });
        }

        @SuppressLint("MissingPermission")
        private boolean listen() throws IOException, OrtException {
            if (wakeWord == null) wakeWord = new WakeWord();
            wakeWord.forget();
            int bufferSize = Math.max(WakeWord.RATE, AudioRecord.getMinBufferSize(
                    WakeWord.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT));
            AudioRecord microphone = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    WakeWord.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize);
            wakeLock.acquire();
            try {
                microphone.startRecording();
                short[] frame = new short[WakeWord.FRAME];
                while (wanted && microphone.read(frame, 0, frame.length) == frame.length) {
                    if (wakeWord.hears(frame)) return true;
                }
                return false;
            } finally {
                microphone.release();
                wakeLock.release();
            }
        }
    }
}
