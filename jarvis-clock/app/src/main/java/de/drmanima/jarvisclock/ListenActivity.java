package de.drmanima.jarvisclock;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.MotionEvent;
import android.widget.Toast;

/**
 * Invisible, but in front while the clock listens, because Android reserves the microphone for the
 * app the user is looking at. A tap next to the clock or leaving the screen stops the listening.
 */
public class ListenActivity extends Activity {

    private static ListenActivity current;

    private boolean listening;

    /** For the clock, when it is done listening. */
    static void close() {
        if (current == null) return;
        current.finish();
        current = null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = this;
        if (savedInstanceState == null && !mayListen()) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (listening || !mayListen()) return;
        listening = true;
        tellClock(ClockService.ACTION_LISTEN);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (mayListen()) return;
        Toast.makeText(this, "Ohne Mikrofon kann ich dich nicht hören."
                + " Du kannst es in den Einstellungen der App erlauben.", Toast.LENGTH_LONG).show();
        finish();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        finish();
        return true;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (current == this) {
            current = null;
            if (listening) tellClock(ClockService.ACTION_STOP_LISTENING);
        }
        finish();
    }

    private boolean mayListen() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void tellClock(String action) {
        startService(new Intent(this, ClockService.class).setAction(action));
    }
}
