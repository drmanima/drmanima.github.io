package de.drmanima.jarvisclock;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads the notifications of the user's AIs when asked to. Android only grants access to those of
 * all apps; the others are skipped, and nothing is stored.
 */
public class AiNotifications extends NotificationListenerService {

    static final class Message {
        final Ai ai;
        final long at;
        /** Ready to be spoken. */
        final String text;

        Message(Ai ai, long at, String text) {
            this.ai = ai;
            this.at = at;
            this.text = text;
        }
    }

    /** Set while Android gives access. */
    private static AiNotifications connected;

    @Override
    public void onListenerConnected() {
        connected = this;
    }

    @Override
    public void onListenerDisconnected() {
        if (connected == this) connected = null;
    }

    @Override
    public void onDestroy() {
        if (connected == this) connected = null;
        super.onDestroy();
    }

    /** Whether the user has given access in the phone's settings. */
    static boolean isAllowed(Context context) {
        String allowed = Settings.Secure.getString(
                context.getContentResolver(), "enabled_notification_listeners");
        if (allowed == null) return false;
        ComponentName self = new ComponentName(context, AiNotifications.class);
        for (String name : allowed.split(":")) {
            if (self.equals(ComponentName.unflattenFromString(name))) return true;
        }
        return false;
    }

    /**
     * @param only whose notifications to read, or null for those of all AIs
     * @return what is in the status bar right now, newest first, or null without access
     */
    static List<Message> current(Ai only) {
        if (connected == null) return null;
        StatusBarNotification[] active;
        try {
            active = connected.getActiveNotifications();
        } catch (RuntimeException e) {
            Log.w("JarvisClock", "Cannot read notifications", e);
            return null;
        }
        List<Message> messages = new ArrayList<>();
        if (active == null) return messages;
        for (Ai ai : Ai.values()) {
            if (only != null && only != ai) continue;
            List<Message> own = messages(active, ai, false);
            messages.addAll(own.isEmpty() ? messages(active, ai, true) : own);
        }
        messages.sort((a, b) -> Long.compare(b.at, a.at));
        return messages;
    }

    /** @param summaries whether to read those that stand for a group of others, or all but those */
    private static List<Message> messages(StatusBarNotification[] active, Ai ai, boolean summaries) {
        List<Message> messages = new ArrayList<>();
        for (StatusBarNotification n : active) {
            boolean summary = (n.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0;
            if (!n.getPackageName().equals(ai.packageName) || n.isOngoing() || summary != summaries) continue;
            String text = text(ai, n.getNotification().extras);
            if (!text.isEmpty()) messages.add(new Message(ai, n.getPostTime(), text));
        }
        return messages;
    }

    private static String text(Ai ai, Bundle extras) {
        String title = speakable(extras.getCharSequence(Notification.EXTRA_TITLE));
        CharSequence body = extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (TextUtils.isEmpty(body)) body = extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence[] lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (TextUtils.isEmpty(body) && lines != null) body = TextUtils.join("\n", lines);
        String text = speakable(body);
        return title.equals(ai.label) || text.startsWith(title) ? text : speakable(title + "\n" + text);
    }

    /** One line without formatting, emojis and addresses, which nobody wants to listen to. */
    private static String speakable(CharSequence text) {
        if (text == null) return "";
        StringBuilder spoken = new StringBuilder();
        for (String line : text.toString().replaceAll("https?://\\S+", "Link").split("\n")) {
            line = line.replaceFirst("^\\s*[-*•#>]+\\s+", "")
                    .replaceAll("[*`#|~]", "")
                    .replaceAll("(?!°)[\\p{So}\\p{Sk}\\x{FE0F}\\x{200D}]", "")
                    .replaceAll("[\\s_]+", " ")
                    .trim();
            if (line.isEmpty()) continue;
            if (spoken.length() > 0) {
                spoken.append(".!?:;,…".indexOf(spoken.charAt(spoken.length() - 1)) < 0 ? ". " : " ");
            }
            spoken.append(line);
        }
        return spoken.toString();
    }
}
