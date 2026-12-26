package de.drmanima.jarvisclock;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Sees what is on the screen and taps on it. Android only runs it while the user allows it in the
 * phone's settings. It does nothing on its own, just what the clock has been told to do.
 *
 * <p>Looking, tapping and scrolling have to wait for the app in front, so they do not belong on the
 * main thread.
 */
public class ScreenControl extends AccessibilityService {

    /** Something that can be tapped. */
    static final class Target {
        final Rect bounds;
        /** What it says, to the eyes or to a screen reader. */
        final List<String> texts = new ArrayList<>();
        private final AccessibilityNodeInfo node;
        /** What a finger would reach: the node or something inside of the same size. */
        private AccessibilityNodeInfo innermost;

        private Target(AccessibilityNodeInfo node, Rect bounds) {
            this.node = innermost = node;
            this.bounds = bounds;
        }

        private void describe(AccessibilityNodeInfo part) {
            add(part.getContentDescription());
            if (!part.isPassword()) add(part.getText());
            add(part.getHintText());
        }

        private void add(CharSequence text) {
            if (text == null || text.toString().trim().isEmpty()) return;
            if (!texts.contains(text.toString())) texts.add(text.toString());
        }

        /** Later texts are often a time or a progress, which may change. */
        private boolean looksLike(Target other) {
            return bounds.equals(other.bounds) && texts.isEmpty() == other.texts.isEmpty()
                    && (texts.isEmpty() || texts.get(0).equals(other.texts.get(0)));
        }
    }

    private static final class Label {
        final Target target;
        final String text;

        Label(Target target, String text) {
            this.target = target;
            this.text = text;
        }
    }

    /** Apps have several words for the same button, some of them not even German. */
    private static final List<String> SEND = Arrays.asList("senden", "send", "absenden", "abschicken");
    /** Some web pages are endless, but the user is waiting. */
    private static final long PATIENCE = 3_000;
    private static final long TOUCH = 50, SWIPE = 300;

    private static ScreenControl current;

    private NumbersView numbers;

    /** @return null if the user does not allow it */
    static ScreenControl get() {
        return current;
    }

    static boolean isAllowed(Context context) {
        String allowed = Settings.Secure.getString(
                context.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (allowed == null) return false;
        ComponentName self = new ComponentName(context, ScreenControl.class);
        for (String name : allowed.split(":")) {
            if (self.equals(ComponentName.unflattenFromString(name))) return true;
        }
        return false;
    }

    /** Gives the permission back. */
    void switchOff() {
        disconnect();
        disableSelf();
    }

    @Override
    protected void onServiceConnected() {
        current = this;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    private void disconnect() {
        hideNumbers();
        if (current == this) current = null;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // The clock only looks at the screen when it is told to.
    }

    @Override
    public void onInterrupt() { }

    // ---- Looking

    /** Everything that can be tapped right now. */
    List<Target> targets() {
        return look().found;
    }

    /**
     * @param names what the user may have said, likeliest first
     * @param exactly whether the target must have all the words, or may just come close
     */
    static List<Target> named(List<String> names, List<Target> targets, boolean exactly) {
        List<String> words = new ArrayList<>(names);
        for (String name : names) {
            if (SEND.contains(name)) words.addAll(SEND);
        }
        List<Label> labels = new ArrayList<>();
        for (Target target : targets) {
            for (String text : target.texts) labels.add(new Label(target, text));
        }
        List<Label> found = new ArrayList<>();
        if (exactly) {
            found.addAll(NameFinder.findExactly(words, labels, l -> l.text, l -> ""));
        } else {
            found.addAll(NameFinder.soundAlike(words, labels, l -> l.text));
            found.addAll(NameFinder.find(words, labels, l -> l.text, l -> ""));
        }
        Set<Target> distinct = new LinkedHashSet<>();
        for (Label label : found) distinct.add(label.target);
        return new ArrayList<>(distinct);
    }

    private Look look() {
        Look look = new Look();
        for (AccessibilityNodeInfo root : roots()) {
            root.getBoundsInScreen(look.window);
            look.at(root, null);
        }
        return look;
    }

    /** The windows of apps, and others such as the notifications only while the user is in them. */
    private List<AccessibilityNodeInfo> roots() {
        List<AccessibilityNodeInfo> roots = new ArrayList<>();
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() != AccessibilityWindowInfo.TYPE_APPLICATION && !window.isActive()) continue;
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null) roots.add(root);
        }
        return roots;
    }

    private static final class Look {

        final List<Target> found = new ArrayList<>();
        final Rect window = new Rect();
        /** The largest area that can be scrolled, or empty. */
        final Rect scrollable = new Rect();
        private final long end = SystemClock.uptimeMillis() + PATIENCE;

        /** @param parent what a tap on this node would reach if it cannot be tapped itself */
        void at(AccessibilityNodeInfo node, Target parent) {
            if (node == null || !node.isVisibleToUser() || SystemClock.uptimeMillis() > end) return;
            Rect bounds = new Rect();
            node.getBoundsInScreen(bounds);
            if (node.isScrollable() && size(bounds) > size(scrollable)) scrollable.set(bounds);

            Target target = parent;
            if (node.isEnabled() && (node.isClickable() || node.isEditable()) && !bounds.isEmpty()) {
                if (parent != null && bounds.equals(parent.bounds)) {
                    parent.innermost = node;
                } else if (window.isEmpty() || !bounds.contains(window)) {
                    // The background of a whole window is no button.
                    target = new Target(node, bounds);
                    found.add(target);
                }
            }
            if (target != null) target.describe(node);
            for (int i = 0; i < node.getChildCount(); i++) at(node.getChild(i), target);
        }

        private static long size(Rect r) {
            return (long) r.width() * r.height();
        }
    }

    // ---- Doing

    /** @return false if something else might be there by now, which therefore has not been tapped */
    boolean tap(Target target) {
        if (!target.node.refresh()) return false;
        Look now = new Look();
        now.at(target.node, null);
        if (now.found.isEmpty() || !now.found.get(0).looksLike(target)) return false;
        if (!target.innermost.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            float x = target.bounds.exactCenterX(), y = target.bounds.exactCenterY();
            moveFinger(x, y, y, TOUCH);
        }
        return true;
    }

    /** @param clock where a finger would move the clock instead */
    void scroll(boolean down, Rect clock) {
        Rect area = look().scrollable;
        if (area.isEmpty()) {
            DisplayMetrics screen = getResources().getDisplayMetrics();
            area.set(0, 0, screen.widthPixels, screen.heightPixels);
        }
        float top = area.top + area.height() * 0.2f, bottom = area.top + area.height() * 0.8f;
        float from = down ? bottom : top;
        int x = area.centerX();
        for (int other : new int[]{area.left + area.width() / 10, area.right - area.width() / 10}) {
            if (clock.contains(x, (int) from)) x = other;
        }
        moveFinger(x, from, down ? top : bottom, SWIPE);
    }

    private void moveFinger(float x, float from, float to, long duration) {
        Path path = new Path();
        path.moveTo(x, from);
        path.lineTo(x, to);
        dispatchGesture(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duration))
                .build(), null, null);
    }

    void goBack() {
        performGlobalAction(GLOBAL_ACTION_BACK);
    }

    // ---- Numbers

    /** Numbers the targets from 1. Unlike the rest, only for the main thread. */
    void showNumbers(List<Target> targets) {
        hideNumbers();
        List<Rect> bounds = new ArrayList<>();
        for (Target target : targets) bounds.add(target.bounds);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        NumbersView view = new NumbersView(this, bounds);
        try {
            getSystemService(WindowManager.class).addView(view, lp);
            numbers = view;
        } catch (WindowManager.BadTokenException e) {
            // The user has just taken the permission away.
            Log.w("JarvisClock", "Cannot show numbers", e);
        }
    }

    void hideNumbers() {
        if (numbers == null) return;
        getSystemService(WindowManager.class).removeViewImmediate(numbers);
        numbers = null;
    }
}
