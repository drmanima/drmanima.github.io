package de.drmanima.zemra;

import android.app.AlarmManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Environment;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.util.Base64;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.WindowInsets;
import android.webkit.JavascriptInterface;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What the page may ask of the phone. Its methods run on a thread of the WebView, not on the main one. */
public class Bridge {
    private static final Map<String, String> APPS = new LinkedHashMap<>();
    static {
        APPS.put("jarvis", "de.drmanima.jarvisclock");
        APPS.put("mff", "com.netmarble.mherosgb");
        APPS.put("fortnite", "com.epicgames.fortnite");
        APPS.put("claude", "com.anthropic.claude");
        APPS.put("chatgpt", "com.openai.chatgpt");
        APPS.put("spotify", "com.spotify.music");
    }

    private final MainActivity app;
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final Vibrator vibrator;
    private TextToSpeech voice;
    private boolean canSpeak;
    private final List<String> unsaid = new ArrayList<>();
    private volatile int top, bottom;
    volatile String open;

    Bridge(MainActivity app) {
        this.app = app;
        audio = app.getSystemService(AudioManager.class);
        vibrator = app.getSystemService(Vibrator.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(change -> {
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) app.tell("pause", "null");
                }).build();
        voice = new TextToSpeech(app.getApplicationContext(), status -> {
            synchronized (unsaid) {
                if (status != TextToSpeech.SUCCESS || voice == null) return;
                chooseVoice();
                for (String text : unsaid) say(text);
                unsaid.clear();
            }
        });
    }

    /** A deep German voice, if the phone has one that works offline. */
    private void chooseVoice() {
        int found = voice.setLanguage(Locale.GERMANY);
        canSpeak = found != TextToSpeech.LANG_MISSING_DATA && found != TextToSpeech.LANG_NOT_SUPPORTED;
        try {
            Set<Voice> all = voice.getVoices();
            if (all != null) for (Voice v : all) {
                String n = v.getName();
                if (v.isNetworkConnectionRequired() || v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                if (n.contains("de-de") && (n.contains("-deb-") || n.contains("-deg-"))) { voice.setVoice(v); break; }
            }
        } catch (RuntimeException e) {
            Log.w(MainActivity.TAG, "Voices not available", e);
        }
        voice.setPitch(0.84f);
        voice.setSpeechRate(1.0f);
    }

    private void say(String text) {
        if (canSpeak) voice.speak(text, TextToSpeech.QUEUE_ADD, null, text);
    }

    @JavascriptInterface
    public void speak(String text) {
        synchronized (unsaid) {
            if (canSpeak) say(text);
            else if (unsaid.size() < 8) unsaid.add(text);
        }
    }

    @JavascriptInterface
    public void hush() {
        synchronized (unsaid) {
            unsaid.clear();
            if (canSpeak) voice.stop();
        }
    }

    /** "30,120,16": on, off, on, in milliseconds. */
    @JavascriptInterface
    public void vibrate(String pattern) {
        if (vibrator == null || !vibrator.hasVibrator()) return;
        String[] p = pattern.split(",");
        long[] times = new long[p.length + 1];
        try {
            for (int i = 0; i < p.length; i++) times[i + 1] = Math.max(0, Math.min(400, Math.round(Double.parseDouble(p[i]))));
            vibrator.vibrate(VibrationEffect.createWaveform(times, -1));
        } catch (IllegalArgumentException e) {
            Log.w(MainActivity.TAG, "Vibration " + pattern, e);
        }
    }

    void insets(WindowInsets in) {
        float d = app.getResources().getDisplayMetrics().density;
        DisplayCutout c = in.getDisplayCutout();
        top = c == null ? 0 : Math.round(c.getSafeInsetTop() / d);
        bottom = c == null ? 0 : Math.round(c.getSafeInsetBottom() / d);
        app.tell("insets", "{top:" + top + ",bottom:" + bottom + "}");
    }

    @JavascriptInterface
    public String info() {
        StringBuilder apps = new StringBuilder();
        for (Map.Entry<String, String> a : APPS.entrySet())
            if (app.getPackageManager().getLaunchIntentForPackage(a.getValue()) != null) apps.append(apps.length() == 0 ? "" : ",").append('"').append(a.getKey()).append('"');
        AlarmManager.AlarmClockInfo next = app.getSystemService(AlarmManager.class).getNextAlarmClock();
        String o = open;
        open = null;
        return "{\"apps\":[" + apps + "],\"alarm\":" + (next == null ? "null" : next.getTriggerTime()) + ",\"insets\":{\"top\":" + top + ",\"bottom\":" + bottom + "},\"open\":" + (o == null ? "null" : "\"" + o + "\"") + "}";
    }

    @JavascriptInterface
    public boolean openApp(String id) {
        Intent start = APPS.containsKey(id) ? app.getPackageManager().getLaunchIntentForPackage(APPS.get(id)) : null;
        return start != null && start(start);
    }

    /** Hands a text to Claude or ChatGPT. The clipboard always gets it, too. */
    @JavascriptInterface
    public String sendTo(String id, String text) {
        app.runOnUiThread(() -> app.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Auftrag", text)));
        String pkg = APPS.get(id);
        if (pkg == null) return "missing";
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(pkg).putExtra(Intent.EXTRA_TEXT, text);
        if (app.getPackageManager().resolveActivity(send, PackageManager.MATCH_DEFAULT_ONLY) != null && start(send)) return "sent";
        return openApp(id) ? "copied" : "missing";
    }

    private boolean start(Intent intent) {
        try {
            app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            Log.w(MainActivity.TAG, "Cannot open " + intent.getPackage(), e);
            return false;
        }
    }

    // Saving into Downloads/Zemra works without any permission.
    private Uri file;
    private OutputStream out;

    @JavascriptInterface
    public synchronized boolean saveBegin(String name, String mime) {
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name.replaceAll("[\\\\/:*?\"<>|]", "_"));
        v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Zemra");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        try {
            file = app.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            out = file == null ? null : app.getContentResolver().openOutputStream(file);
            return out != null;
        } catch (IOException | RuntimeException e) {
            return failed(e);
        }
    }

    @JavascriptInterface
    public synchronized boolean saveChunk(String base64) {
        if (out == null) return false;
        try {
            out.write(Base64.decode(base64, Base64.DEFAULT));
            return true;
        } catch (IOException | RuntimeException e) {
            return failed(e);
        }
    }

    @JavascriptInterface
    public synchronized String saveEnd() {
        if (out == null) return "";
        try {
            out.close();
            out = null;
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            app.getContentResolver().update(file, v, null, null);
            return file.toString();
        } catch (IOException | RuntimeException e) {
            failed(e);
            return "";
        }
    }

    private boolean failed(Exception e) {
        Log.w(MainActivity.TAG, "Saving failed", e);
        ContentResolver r = app.getContentResolver();
        try { if (out != null) out.close(); } catch (IOException ignored) { /* the disk is full */ }
        try { if (file != null) r.delete(file, null, null); } catch (RuntimeException ignored) { /* nothing to clean up */ }
        out = null;
        return false;
    }

    @JavascriptInterface
    public void share(String uri, String mime) {
        Uri u = Uri.parse(uri);
        Intent send = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(null, u));
        start(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    @JavascriptInterface
    public void focus(boolean on) {
        if (on) audio.requestAudioFocus(focus);
        else audio.abandonAudioFocusRequest(focus);
    }

    @JavascriptInterface
    public void keepOn(boolean on) {
        app.keepOn(on);
    }

    void pause() {
        hush();
    }

    void close() {
        audio.abandonAudioFocusRequest(focus);
        synchronized (unsaid) {
            canSpeak = false;
            voice.shutdown();
        }
    }
}
