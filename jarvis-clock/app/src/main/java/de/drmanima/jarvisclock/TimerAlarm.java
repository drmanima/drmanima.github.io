package de.drmanima.jarvisclock;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import java.io.IOException;

/** Alarm sound and vibration for a finished countdown. */
final class TimerAlarm {

    private static final AudioAttributes ALARM = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

    private final Context context;
    private MediaPlayer player;

    TimerAlarm(Context context) {
        this.context = context;
    }

    void start() {
        context.getSystemService(Vibrator.class).vibrate(
                VibrationEffect.createWaveform(new long[]{0, 500, 500}, 0), ALARM);
        if (!play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))) {
            play(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION));
        }
    }

    void stop() {
        context.getSystemService(Vibrator.class).cancel();
        release();
    }

    /** Quiet while the clock speaks, so that it can be understood. */
    void setQuiet(boolean quiet) {
        float volume = quiet ? 0.1f : 1f;
        if (player != null) player.setVolume(volume, volume);
    }

    private boolean play(Uri sound) {
        if (sound == null) return false;
        player = new MediaPlayer();
        try {
            player.setAudioAttributes(ALARM);
            player.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK);
            player.setDataSource(context, sound);
            player.setLooping(true);
            player.prepare();
            player.start();
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w("JarvisClock", "Cannot play " + sound, e);
            release();
            return false;
        }
    }

    private void release() {
        if (player != null) {
            player.release();
            player = null;
        }
    }
}
