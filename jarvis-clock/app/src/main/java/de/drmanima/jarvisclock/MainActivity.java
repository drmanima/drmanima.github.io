package de.drmanima.jarvisclock;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Start screen: requests the overlay permission and starts/stops the clock. */
public class MainActivity extends Activity {

    /** Set to go straight to the choice of apps for the quick menu. */
    static final String EXTRA_PICK_APPS = "pickApps";

    private static final int REQUEST_MICROPHONE = 3;
    private static final String[] CALL_PERMISSIONS = {
            Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE};

    private TextView status;
    private Button calendar;
    private Button aiNews;
    private Button calls;
    private Button screenControl;
    /** Missing on phones that are too old for it. */
    private Switch wakeWord;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Reminders.plan(this);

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

        calendar = new Button(this);
        calendar.setText("Nächsten Termin anzeigen");
        calendar.setOnClickListener(v ->
                requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 2));

        calls = new Button(this);
        calls.setText("Anrufen per Sprache erlauben");
        calls.setOnClickListener(v -> requestPermissions(CALL_PERMISSIONS, 4));

        aiNews = new Button(this);
        aiNews.setText("Mitteilungen meiner KIs vorlesen");
        aiNews.setOnClickListener(v -> explainNotificationAccess());

        screenControl = new Button(this);
        screenControl.setOnClickListener(v -> changeScreenControl());

        Button apps = new Button(this);
        apps.setText("Apps fürs Schnellmenü");
        apps.setOnClickListener(v -> withApps(this::showAppChoice));

        Button nicknames = new Button(this);
        nicknames.setText("Spitznamen für Apps");
        nicknames.setOnClickListener(v -> withApps(this::showNicknames));

        Button reminders = new Button(this);
        reminders.setText("Erinnerungen ansehen");
        reminders.setOnClickListener(v -> showReminders());

        Switch speakTimer = speechSwitch("Timer-Ende ansagen", ClockService.PREF_SPEAK_TIMER, true);
        Switch speakEvents = speechSwitch("Termine 10 Minuten vorher ansagen",
                ClockService.PREF_SPEAK_EVENTS, false);

        if (Build.VERSION.SDK_INT >= ClockService.WAKE_WORD_SDK) {
            wakeWord = speechSwitch("Auf „Hey Jarvis“ hören", ClockService.PREF_WAKE_WORD, false);
        }

        TextView help = new TextView(this);
        help.setText("Ziehen = verschieben\nTippen = ein-/ausklappen\nDoppeltippen = Größe ändern\nLange drücken = Schnellmenü\nTippen während einer Ansage = Ruhe\nBenachrichtigung antippen = beenden"
                + "\n\nNach SPRECHEN im Schnellmenü oder nach „Hey Jarvis“ und dem Ton zum Beispiel:\n„Öffne Maps“\n„Ruf Anna an“ oder „Ruf Anna auf dem Handy an“\n„Pause“, „Weiter“ oder „Nächstes Lied“\n„Spiel … auf Spotify“\n„Timer 10 Minuten“ oder „Timer stopp“\n„Licht an“ oder „Licht aus“\n„Lauter“ oder „Leiser“\n„Wie spät ist es?“\n„Was steht an?“\n„Erinnere mich um 15:30 Uhr an den Einkauf“\n„Welche Erinnerungen habe ich?“\n„Weck mich um 7“\n„Frag Claude, …“ oder „Frag ChatGPT, …“\n„Was sagen meine KIs?“\n„Tippe auf Senden“\n„Zeig Nummern“, dann „7“, „Runter“, „Zurück“ und „Fertig“");
        help.setTextColor(Color.GRAY);
        help.setGravity(Gravity.CENTER);
        help.setPadding(0, pad, 0, 0);

        root.addView(title);
        root.addView(status);
        root.addView(start);
        root.addView(stop);
        root.addView(calendar);
        root.addView(calls);
        root.addView(aiNews);
        root.addView(screenControl);
        root.addView(reminders);
        root.addView(apps);
        root.addView(nicknames);
        root.addView(speakTimer);
        root.addView(speakEvents);
        if (wakeWord != null) root.addView(wakeWord);
        root.addView(help);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_PICK_APPS, false)) {
            withApps(this::showAppChoice);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        status.setText(Settings.canDrawOverlays(this)
                ? "Bereit."
                : "Bitte erlaube \"Über anderen Apps einblenden\".");
        calendar.setVisibility(checkSelfPermission(Manifest.permission.READ_CALENDAR)
                == PackageManager.PERMISSION_GRANTED ? View.GONE : View.VISIBLE);
        boolean mayCall = true;
        for (String p : CALL_PERMISSIONS) {
            mayCall &= checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED;
        }
        calls.setVisibility(mayCall ? View.GONE : View.VISIBLE);
        aiNews.setVisibility(AiNotifications.isAllowed(this) ? View.GONE : View.VISIBLE);
        showScreenControl(ScreenControl.isAllowed(this));
        updateClock();
    }

    private void explainNotificationAccess() {
        explainAccess("Zugriff auf Mitteilungen", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
                "Auf „Was sagen meine KIs?“ liest die Uhr vor, was Claude und ChatGPT melden."
                + "\n\nAndroid gibt den Zugriff nur für alle Mitteilungen zusammen. Die Uhr liest nur die"
                + " von Claude und ChatGPT, speichert nichts und hat keinen Internetzugriff."
                + "\n\nTippe auf „Weiter“ und schalte dort „Jarvis Uhr“ ein.");
    }

    private void explainScreenControl() {
        explainAccess("Zugriff auf den Bildschirm", Settings.ACTION_ACCESSIBILITY_SETTINGS,
                "Auf „Tippe auf Senden“ drückt die Uhr den Knopf, auf dem das steht. Auf „Zeig Nummern“"
                + " bekommt jeder Knopf eine Nummer, die du nur noch sagen musst."
                + "\n\nAndroid erlaubt das nur über die Bedienungshilfen, und dieser Zugriff ist mächtig:"
                + " Die App kann damit alles lesen, was auf dem Bildschirm steht, und überall tippen."
                + "\n\nDie Uhr liest den Bildschirm nur, wenn du es ihr sagst, und nur bei entsperrtem"
                + " Handy. Sie speichert nichts und hat keinen Internetzugriff. Manche Banking-Apps könnten"
                + " sich trotzdem daran stören. Du kannst den Zugriff hier jederzeit wieder ausschalten."
                + "\n\nTippe auf „Weiter“ und schalte dort „Jarvis Uhr“ ein. Oft steht sie unter"
                + " „Installierte Apps“ oder „Heruntergeladene Apps“.");
    }

    /** @param settings the screen on which the user can allow it */
    private void explainAccess(String title, String settings, String text) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setPositiveButton("Weiter", (d, which) -> open(new Intent(settings)))
                .setNegativeButton("Abbrechen", null);
        if (Build.VERSION.SDK_INT >= 33) {
            // Android locks this for apps from outside the Play Store until the user has tried it once.
            text += "\n\nGesperrt? Tippe dort einmal auf den Eintrag, komm hierher zurück und tippe auf"
                    + " „App-Info“. Wähle oben rechts ⋮ und „Eingeschränkte Einstellungen zulassen“."
                    + " Danach klappt es über „Weiter“.";
            dialog.setNeutralButton("App-Info", (d, which) -> open(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        }
        dialog.setMessage(text).show();
    }

    private void changeScreenControl() {
        if (!ScreenControl.isAllowed(this)) {
            explainScreenControl();
        } else if (ScreenControl.get() != null) {
            ScreenControl.get().switchOff();
            showScreenControl(false);
        } else {
            open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    private void showScreenControl(boolean allowed) {
        screenControl.setText(allowed ? "Bildschirm-Bedienung ausschalten" : "Bildschirm per Sprache bedienen");
    }

    private void open(Intent settings) {
        try {
            startActivity(settings);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Diese Einstellung fehlt auf deinem Handy.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request != REQUEST_MICROPHONE || mayUseMicrophone()) return;
        // Android may refuse right away, while the switch is still reporting its change.
        getSharedPreferences(ClockService.PREFS, MODE_PRIVATE).edit()
                .putBoolean(ClockService.PREF_WAKE_WORD, false).apply();
        wakeWord.setChecked(false);
        Toast.makeText(this, "Ohne Mikrofon kann die Uhr nicht auf ihren Namen hören.",
                Toast.LENGTH_LONG).show();
    }

    private boolean mayUseMicrophone() {
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    /** Only while the app is visible, Android lets the clock use the microphone from then on. */
    private void updateClock() {
        if (ClockService.running) startForegroundService(new Intent(this, ClockService.class));
    }

    private Switch speechSwitch(String text, String key, boolean byDefault) {
        SharedPreferences prefs = getSharedPreferences(ClockService.PREFS, MODE_PRIVATE);
        Switch view = new Switch(this);
        view.setText(text);
        view.setTextColor(Color.LTGRAY);
        int pad = (int) (12 * getResources().getDisplayMetrics().density);
        view.setPadding(0, pad, 0, pad);
        view.setChecked(prefs.getBoolean(key, byDefault));
        view.setOnCheckedChangeListener((v, on) -> {
            prefs.edit().putBoolean(key, on).apply();
            if (on && key.equals(ClockService.PREF_SPEAK_EVENTS)) {
                requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 2);
            }
            if (key.equals(ClockService.PREF_WAKE_WORD)) {
                if (on && !mayUseMicrophone()) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MICROPHONE);
                }
                updateClock();
            }
        });
        return view;
    }

    /** Reading the names of all apps takes a moment. */
    private void withApps(Consumer<List<FavoriteApps.App>> action) {
        new Thread(() -> {
            List<FavoriteApps.App> all = FavoriteApps.installed(this);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed()) action.accept(all);
            });
        }).start();
    }

    private void showAppChoice(List<FavoriteApps.App> all) {
        Set<ComponentName> picked = new HashSet<>();
        for (FavoriteApps.App app : FavoriteApps.picked(this)) picked.add(app.component);

        String[] labels = new String[all.size()];
        boolean[] checked = new boolean[all.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = all.get(i).label;
            checked[i] = picked.contains(all.get(i).component);
        }
        new AlertDialog.Builder(this)
                .setTitle("Bis zu " + FavoriteApps.MAX + " Apps wählen")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    if (isChecked && chosen(all, checked).size() > FavoriteApps.MAX) {
                        checked[which] = false;
                        ((AlertDialog) dialog).getListView().setItemChecked(which, false);
                        Toast.makeText(this, "Höchstens " + FavoriteApps.MAX + " Apps",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setPositiveButton("Speichern",
                        (dialog, which) -> FavoriteApps.pick(this, chosen(all, checked)))
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private void showReminders() {
        List<Reminders.Reminder> all = Reminders.all(this);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("Erinnerungen");
        if (all.isEmpty()) {
            dialog.setMessage("Noch keine. Sag zum Beispiel: „Erinnere mich um 15 Uhr an den Einkauf.“")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }
        String[] lines = new String[all.size()];
        for (int i = 0; i < lines.length; i++) {
            lines[i] = Announcements.line(System.currentTimeMillis(), all.get(i));
        }
        boolean[] checked = new boolean[lines.length];
        dialog.setMultiChoiceItems(lines, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Markierte löschen", (d, which) -> {
                    for (int i = 0; i < checked.length; i++) {
                        if (checked[i]) Reminders.remove(this, all.get(i));
                    }
                })
                .setNegativeButton("Schließen", null)
                .show();
    }

    private void showNicknames(List<FavoriteApps.App> all) {
        String[] lines = new String[all.size()];
        for (int i = 0; i < lines.length; i++) {
            FavoriteApps.App app = all.get(i);
            lines[i] = app.nickname.isEmpty() ? app.label : app.label + " – „" + app.nickname + "“";
        }
        new AlertDialog.Builder(this)
                .setTitle("Welche App?")
                .setItems(lines, (dialog, which) -> editNickname(all.get(which)))
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private void editNickname(FavoriteApps.App app) {
        EditText input = new EditText(this);
        input.setId(android.R.id.edit);
        input.setSingleLine();
        input.setHint("z. B. Bank");
        input.setText(app.nickname);
        new AlertDialog.Builder(this)
                .setTitle("Spitzname für " + app.label)
                .setView(input)
                .setPositiveButton("Speichern", (dialog, which) ->
                        FavoriteApps.setNickname(this, app.component, input.getText().toString()))
                .setNegativeButton("Abbrechen", null)
                .show();
    }

    private static List<FavoriteApps.App> chosen(List<FavoriteApps.App> all, boolean[] checked) {
        List<FavoriteApps.App> apps = new ArrayList<>();
        for (int i = 0; i < checked.length; i++) {
            if (checked[i]) apps.add(all.get(i));
        }
        return apps;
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
