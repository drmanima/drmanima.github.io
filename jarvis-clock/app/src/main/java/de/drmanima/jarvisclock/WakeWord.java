package de.drmanima.jarvisclock;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

/**
 * Recognizes "Hey Jarvis", spoken the English way with "Dsch", without any help from outside the
 * phone. This is the streaming algorithm of openWakeWord with its three models: sound becomes a
 * spectrogram, that becomes a description of the speech, and that becomes a score.
 */
final class WakeWord implements AutoCloseable {

    /** Samples per second, and samples to pass at once (80 ms). */
    static final int RATE = 16_000;
    static final int FRAME = 1280;

    private static final float THRESHOLD = 0.35f;

    /** The spectrogram of a frame also needs a bit of the sound before it. */
    private static final int OVERLAP = 480;
    private static final int BANDS = 32;
    private static final int WINDOW = 76 * BANDS;
    private static final int FEATURES = 96;
    private static final int HISTORY = 16 * FEATURES;

    private final OrtEnvironment env = OrtEnvironment.getEnvironment();
    private final OrtSession spectrogramModel;
    private final OrtSession speechModel;
    private final OrtSession nameModel;

    private final float[] samples = new float[OVERLAP + FRAME];
    private final float[] spectrogram = new float[WINDOW];
    private final float[] speech = new float[HISTORY];
    /** What {@link #spectrogram} and {@link #speech} look like after a quiet time. */
    private final float[] quietSpectrogram;
    private final float[] quietSpeech;

    /** Takes a moment. */
    WakeWord() throws IOException, OrtException {
        spectrogramModel = load("melspectrogram.onnx");
        speechModel = load("embedding_model.onnx");
        nameModel = load("hey_jarvis.onnx");

        Random noise = new Random(1);
        short[] frame = new short[FRAME];
        for (int i = 0; i < 32; i++) {
            for (int j = 0; j < FRAME; j++) frame[j] = (short) (noise.nextInt(41) - 20);
            score(frame);
        }
        quietSpectrogram = spectrogram.clone();
        quietSpeech = speech.clone();
    }

    /** Whether the name ends about here. Expects the frames of a recording one after the other. */
    boolean hears(short[] frame) throws OrtException {
        if (score(frame) < THRESHOLD) return false;
        forget();
        return true;
    }

    /** Between 0 and 1. */
    float score(short[] frame) throws OrtException {
        System.arraycopy(samples, FRAME, samples, 0, OVERLAP);
        for (int i = 0; i < FRAME; i++) samples[OVERLAP + i] = frame[i];

        float[] rows = run(spectrogramModel, samples, 1, samples.length);
        for (int i = 0; i < rows.length; i++) rows[i] = rows[i] / 10 + 2;
        append(spectrogram, rows);
        append(speech, run(speechModel, spectrogram, 1, WINDOW / BANDS, BANDS, 1));
        return run(nameModel, speech, 1, HISTORY / FEATURES, FEATURES)[0];
    }

    /** Before the next recording, which does not continue the last one. */
    void forget() {
        Arrays.fill(samples, 0);
        System.arraycopy(quietSpectrogram, 0, spectrogram, 0, WINDOW);
        System.arraycopy(quietSpeech, 0, speech, 0, HISTORY);
    }

    @Override
    public void close() throws OrtException {
        spectrogramModel.close();
        speechModel.close();
        nameModel.close();
    }

    /** Drops as much at the start as is added at the end. */
    private static void append(float[] history, float[] news) {
        System.arraycopy(history, news.length, history, 0, history.length - news.length);
        System.arraycopy(news, 0, history, history.length - news.length, news.length);
    }

    private float[] run(OrtSession model, float[] input, long... shape) throws OrtException {
        try (OnnxTensor tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(input), shape);
             OrtSession.Result result = model.run(Collections.singletonMap(
                     model.getInputNames().iterator().next(), tensor))) {
            FloatBuffer output = ((OnnxTensor) result.get(0)).getFloatBuffer();
            float[] values = new float[output.remaining()];
            output.get(values);
            return values;
        }
    }

    private OrtSession load(String name) throws IOException, OrtException {
        try (InputStream in = WakeWord.class.getResourceAsStream("/wakeword/" + name);
             OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            if (in == null) throw new FileNotFoundException(name);
            ByteArrayOutputStream model = new ByteArrayOutputStream();
            byte[] buffer = new byte[64 * 1024];
            for (int n = in.read(buffer); n > 0; n = in.read(buffer)) model.write(buffer, 0, n);
            // The models are small; more threads would only cost battery.
            options.setIntraOpNumThreads(1);
            return env.createSession(model.toByteArray(), options);
        }
    }
}
