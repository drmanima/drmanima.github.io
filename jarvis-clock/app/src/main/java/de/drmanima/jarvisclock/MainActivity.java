package de.drmanima.jarvisclock;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Start screen: requests the overlay permission and starts/stops the clock. */
public class MainActivity extends Activity {

    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(0xFF02111A);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("J.A.R.V.I.S. UHR");
        title.setTextColor(0xFF00E5FF);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);

        status = new TextView(this);
        status.setTextColor(Color.LTGRAY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, pad, 0, pad);

        Button start = new Button(this);
        start.setText("Uhr starten");
        start.setOnClickListener(v -> startClock());

        Button stop = new Button(this);
        stop.setText("Uhr beenden");
        stop.setOnClickListener(v -> stopService(new Intent(this, ClockService.class)));

        TextView help = new TextView(this);
        help.setText("Ziehen = verschieben\nTippen = ein-/ausklappen\nDoppeltippen = Größe ändern\nBenachrichtigung antippen = beenden");
        help.setTextColor(Color.GRAY);
        help.setGravity(Gravity.CENTER);
        help.setPadding(0, pad, 0, 0);

        root.addView(title);
        root.addView(status);
        root.addView(start);
        root.addView(stop);
        root.addView(help);
        setContentView(root);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText(Settings.canDrawOverlays(this)
                ? "Bereit."
                : "Bitte erlaube \"Über anderen Apps einblenden\".");
    }

    private void startClock() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        startForegroundService(new Intent(this, ClockService.class));
        moveTaskToBack(true);
    }
}
