package de.drmanima.zemra;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/** Shows the page from the app's own files. Everything the page needs from the phone is in {@link Bridge}. */
public class MainActivity extends Activity {
    static final String TAG = "Zemra";
    private static final String HOST = "zemra.localhost";
    private static final Map<String, String> TYPES = Map.of("html", "text/html", "js", "text/javascript", "css", "text/css",
            "json", "application/json", "flac", "audio/flac", "mp3", "audio/mpeg", "woff2", "font/woff2", "txt", "text/plain");

    private WebView web;
    private Bridge bridge;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        bridge = new Bridge(this);
        remember(getIntent());
        createWeb();
    }

    private void createWeb() {
        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setTextZoom(100);
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.println(m.messageLevel() == ConsoleMessage.MessageLevel.ERROR ? Log.ERROR : Log.INFO, TAG, m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return HOST.equals(request.getUrl().getHost()) ? file(request.getUrl().getPath()) : missing();
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !HOST.equals(request.getUrl().getHost());
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // The system took the page away (usually to free memory): build it again
                Log.w(TAG, "Page restarted, crashed: " + detail.didCrash());
                ((ViewGroup) view.getParent()).removeView(view);
                view.destroy();
                createWeb();
                return true;
            }
        });
        web.addJavascriptInterface(bridge, "Zemra");
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            bridge.insets(insets);
            return v.onApplyWindowInsets(insets);
        });
        setContentView(web);
        fullScreen();
        web.loadUrl("https://" + HOST + "/index.html");
    }

    private WebResourceResponse file(String path) {
        if (path == null || path.contains("..")) return missing();
        String type = TYPES.getOrDefault(path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT), "application/octet-stream");
        try {
            return new WebResourceResponse(type, type.startsWith("text/") || type.endsWith("json") ? "utf-8" : null, getAssets().open("www" + path));
        } catch (IOException e) {
            return missing();
        }
    }

    private static WebResourceResponse missing() {
        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    private void fullScreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    void tell(String event, String json) {
        runOnUiThread(() -> web.evaluateJavascript("window.zemraNative&&zemraNative('" + event + "'," + json + ")", null));
    }

    void keepOn(boolean on) {
        runOnUiThread(() -> {
            if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        });
    }

    /** What was tapped in the menu behind the icon: day, fly or order. */
    private void remember(Intent intent) {
        String a = intent == null || intent.getAction() == null ? "" : intent.getAction();
        if (a.startsWith("de.drmanima.zemra.")) bridge.open = a.substring(a.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        remember(intent);
        tell("open", "null");
    }

    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) fullScreen();
    }

    @Override
    protected void onPause() {
        super.onPause();
        tell("pause", "null");
        bridge.pause();
        web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        web.onResume();
        tell("resume", "null");
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        web.evaluateJavascript("!!(window.zemraBack&&zemraBack())", used -> {
            if (!"true".equals(used)) moveTaskToBack(true);
        });
    }

    @Override
    protected void onDestroy() {
        bridge.close();
        web.destroy();
        super.onDestroy();
    }
}
