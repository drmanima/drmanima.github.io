package de.drmanima.jarvisclock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Animated HUD-style clock with battery ring, next alarm, next appointment and timer.
 * Collapsed, it is a small badge with only the time (or timer) and one ring.
 * With a menu set, it shows that menu as sectors around a close button.
 */
public class JarvisClockView extends View {

    /** Result of {@link #menuItemAt} for the close button and everything outside the menu. */
    static final int CLOSE = -1;

    private static final int CYAN = 0xFF00E5FF;
    private static final int CYAN_DIM = 0x6600E5FF;
    private static final int CYAN_FAINT = 0x2200E5FF;
    private static final int TIMER = 0xFFFFB300;
    private static final int TIMER_FLASH = 0x88FFB300;
    private static final int ALARM = 0xFF69F0AE;
    private static final int EVENT = 0xFFC7A6FF;
    private static final int LOW = 0xFFFF5252;
    private static final int LISTENING = 0xFFFFFFFF;

    private static final int BATTERY_SEGMENTS = 20;
    private static final long HALF_DAY = 12 * 60 * 60 * 1000L;
    private static final float MENU_CENTER = 0.32f;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint flash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bigText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE dd MMM", Locale.getDefault());
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.ROOT);

    private final ClockTimer timer;
    private final StatusMonitor status;
    private boolean collapsed;
    private boolean ringing;
    private boolean speaking;
    private boolean listening;
    /** The items on show, or null. */
    List<MenuItem> menu;

    // Center and radius of the current frame
    private float cx, cy, r;

    public JarvisClockView(Context context, ClockTimer timer, StatusMonitor status) {
        super(context);
        this.timer = timer;
        this.status = status;
        // Shadow-layer glow on shapes needs software rendering before Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(CYAN_DIM);

        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.BUTT);

        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);

        flash.setColor(TIMER_FLASH);

        bigText.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        bigText.setTextAlign(Paint.Align.CENTER);

        smallText.setTypeface(Typeface.MONOSPACE);
        smallText.setTextAlign(Paint.Align.CENTER);
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        invalidate();
    }

    void setRinging(boolean ringing) {
        this.ringing = ringing;
        invalidate();
    }

    void setSpeaking(boolean speaking) {
        this.speaking = speaking;
        invalidate();
    }

    void setListening(boolean listening) {
        this.listening = listening;
        invalidate();
    }

    /** Items clockwise from the top, or null to show the clock again. */
    void setMenu(List<MenuItem> items) {
        menu = items;
        invalidate();
    }

    /** Index of the menu item at this position, or {@link #CLOSE}. */
    int menuItemAt(float x, float y) {
        float dx = x - getWidth() / 2f, dy = y - getHeight() / 2f;
        float half = Math.min(getWidth(), getHeight()) / 2f;
        double distance = Math.hypot(dx, dy);
        if (distance < half * MENU_CENTER || distance > half) return CLOSE;
        double fromTop = Math.toDegrees(Math.atan2(dx, -dy)) + 360;
        return (int) Math.round(fromTop / (360.0 / menu.size())) % menu.size();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        cx = w / 2f;
        cy = h / 2f;
        float half = Math.min(w, h) / 2f;
        r = half * 0.9f;
        bg.setShader(new RadialGradient(cx, cy, half,
                new int[]{0xE6021A24, 0xCC010D14, 0x00000000},
                new float[]{0f, 0.85f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = System.currentTimeMillis();
        long uptime = SystemClock.elapsedRealtime();

        c.drawCircle(cx, cy, r / 0.9f, bg);
        if (menu != null) {
            drawMenu(c);
            return;
        }
        if (ringing && uptime % 1000 < 500) c.drawCircle(cx, cy, r, flash);
        if (speaking) {
            // The rim swells and fades like a voice.
            float swell = (float) Math.abs(Math.sin(uptime / 180.0) * Math.sin(uptime / 470.0));
            drawArc(c, 1f, 0, 360, 0.02f + 0.07f * swell, CYAN);
        } else if (listening) {
            float breath = (float) (0.5 + 0.5 * Math.sin(uptime / 250.0));
            drawArc(c, 1f, 0, 360, 0.03f + 0.05f * breath, LISTENING);
        }

        if (collapsed) {
            drawBadge(c, now, uptime);
            if (speaking || listening) {
                postInvalidateOnAnimation();
                return;
            }
            // Redraw only when something changes; this saves battery.
            postInvalidateDelayed(ringing ? 500 - uptime % 500
                    : timer.isActive() ? timer.untilNextSecond(uptime)
                    : 1000 - now % 1000);
        } else {
            drawFace(c, now, uptime);
            postInvalidateOnAnimation();
        }
    }

    private void drawBadge(Canvas c, long now, long uptime) {
        boolean timing = timer.isActive();
        ring.setStrokeWidth(r * 0.04f);
        c.drawCircle(cx, cy, r * 0.92f, ring);
        float share = timing ? timer.ringFraction(uptime) : now % 60000 / 60000f;
        drawArc(c, 0.92f, -90, share * 360, 0.09f, timing ? TIMER : CYAN);
        drawBig(c, timing ? timer.text(uptime) : timeFormat.format(new Date(now)),
                0.16f, 0.46f, timing ? TIMER : CYAN);
    }

    private void drawFace(Canvas c, long now, long uptime) {
        ring.setStrokeWidth(r * 0.012f);
        c.drawCircle(cx, cy, r, ring);
        drawSecondTicks(c, (int) (now / 1000 % 60));

        if (timer.isActive()) {
            drawArc(c, 0.80f, 0, 360, 0.045f, CYAN_FAINT);
            drawArc(c, 0.80f, -90, timer.ringFraction(uptime) * 360, 0.045f, TIMER);
        } else {
            float spin = now % 12000 / 12000f * 360;
            for (int i = 0; i < 3; i++) drawArc(c, 0.80f, spin + i * 120, 70, 0.045f, CYAN);
        }
        drawBattery(c, now);
        drawUpcoming(c, now);
        drawReadout(c, now, uptime);
    }

    /** Ticks up to the current second light up. */
    private void drawSecondTicks(Canvas c, int second) {
        for (int i = 0; i < 60; i++) {
            boolean major = i % 5 == 0;
            tick.setColor(i <= second ? CYAN : CYAN_FAINT);
            tick.setStrokeWidth(r * (major ? 0.022f : 0.010f));
            double a = Math.toRadians(i * 6 - 90);
            float r1 = r * 0.97f, r2 = r * (major ? 0.86f : 0.91f);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
        }
    }

    /** One segment per 5 percent; while charging, a light runs along the ring. */
    private void drawBattery(Canvas c, long now) {
        int lit = (int) Math.ceil(status.battery / 100f * BATTERY_SEGMENTS);
        int color = status.battery <= StatusMonitor.LOW_BATTERY && !status.charging ? LOW : CYAN_DIM;
        int runner = status.charging ? (int) (now / 100 % BATTERY_SEGMENTS) : -1;
        float step = 360f / BATTERY_SEGMENTS;
        for (int i = 0; i < BATTERY_SEGMENTS; i++) {
            drawArc(c, 0.71f, -90 + i * step + 2, step - 4, 0.03f,
                    i == runner ? CYAN : i < lit ? color : CYAN_FAINT);
        }
    }

    /** On a 12-hour dial, arcs from the current time to the next alarm and appointment. */
    private void drawUpcoming(Canvas c, long now) {
        // The nearer one goes on top, so both stay visible.
        if (status.alarmAt > status.eventAt) {
            drawUntil(c, now, status.alarmAt, ALARM);
            drawUntil(c, now, status.eventAt, EVENT);
        } else {
            drawUntil(c, now, status.eventAt, EVENT);
            drawUntil(c, now, status.alarmAt, ALARM);
        }
    }

    private void drawUntil(Canvas c, long now, long at, int color) {
        if (at <= now || at - now > HALF_DAY) return;
        Calendar cal = Calendar.getInstance();
        float hours = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f;
        drawArc(c, 0.64f, hours * 30 - 90, (at - now) * 360f / HALF_DAY, 0.025f, color);
    }

    private void drawReadout(Canvas c, long now, long uptime) {
        String time = timeFormat.format(new Date(now));
        boolean timing = timer.isActive();

        drawSmall(c, "J.A.R.V.I.S.", -0.42f, 0.07f, CYAN);
        if (status.battery >= 0) {
            boolean low = status.battery <= StatusMonitor.LOW_BATTERY && !status.charging;
            drawSmall(c, (status.charging ? "LÄDT " : "AKKU ") + status.battery + "%",
                    -0.29f, 0.085f, low ? LOW : CYAN);
        }
        drawBig(c, timing ? timer.text(uptime) : time, 0.04f, 0.34f, timing ? TIMER : CYAN);

        String date = dateFormat.format(new Date(now)).toUpperCase(Locale.getDefault());
        String second = ringing ? "TIPPEN = AUS"
                : listening ? "ICH HÖRE ZU"
                : timing && !timer.isRunning() ? "PAUSE " + time
                : timing ? time + " UHR"
                : date;
        drawSmall(c, second, 0.19f, 0.09f, timing ? TIMER : CYAN);

        float y = 0.33f;
        if (status.alarmAt > now) {
            drawSmall(c, "WECKER " + timeFormat.format(new Date(status.alarmAt)), y, 0.085f, ALARM);
            y += 0.12f;
        }
        if (status.eventAt > now) {
            String event = timeFormat.format(new Date(status.eventAt)) + " "
                    + status.eventTitle.toUpperCase(Locale.getDefault());
            drawSmall(c, event.trim(), y, 0.085f, EVENT);
        }
    }

    private void drawMenu(Canvas c) {
        ring.setStrokeWidth(r * 0.012f);
        c.drawCircle(cx, cy, r, ring);
        c.drawCircle(cx, cy, r * MENU_CENTER, ring);

        float step = 360f / menu.size();
        for (int i = 0; i < menu.size(); i++) {
            drawArc(c, 0.95f, i * step - 90 - step / 2 + 2, step - 4, 0.045f,
                    menu.get(i).active ? TIMER : CYAN);

            double a = Math.toRadians(i * step - 90);
            float x = cx + (float) Math.cos(a) * r * 0.70f;
            float y = cy + (float) Math.sin(a) * r * 0.70f;
            drawMenuItem(c, menu.get(i), x, y);
        }

        float x = r * 0.09f;
        tick.setColor(CYAN);
        tick.setStrokeWidth(r * 0.03f);
        c.drawLine(cx - x, cy - x, cx + x, cy + x, tick);
        c.drawLine(cx - x, cy + x, cx + x, cy - x, tick);
    }

    private void drawMenuItem(Canvas c, MenuItem item, float x, float y) {
        if (item.icon != null) {
            int half = Math.round(r * 0.15f);
            item.icon.setBounds(Math.round(x) - half, Math.round(y) - half,
                    Math.round(x) + half, Math.round(y) + half);
            item.icon.draw(c);
            return;
        }
        int color = item.active ? TIMER : CYAN;
        String[] lines = item.label.split("\n");
        boolean number = lines[0].length() <= 2;
        Paint first = number ? bigText : smallText;
        int length = lines.length > 1 ? Math.max(lines[0].length(), lines[1].length()) : lines[0].length();
        // People's names may be long, but have to stay between the rim and the next item.
        float size = 0.105f * Math.min(1f, 7.5f / length);
        first.setTextSize(r * (number ? 0.22f : size));
        glow(first, number ? Color.WHITE : color, color);
        c.drawText(lines[0], x, y + r * (lines.length == 1 ? 0.035f : number ? 0.05f : 0f), first);
        if (lines.length > 1) {
            smallText.setTextSize(r * (number ? 0.085f : size));
            glow(smallText, color, color);
            c.drawText(lines[1], x, y + r * (number ? 0.15f : 0.12f), smallText);
        }
    }

    // Positions and sizes below are fractions of the clock radius.

    private void drawArc(Canvas c, float radius, float start, float sweep, float width, int color) {
        float rad = r * radius;
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
        arc.setStrokeWidth(r * width);
        glow(arc, color, color);
        c.drawArc(oval, start, sweep, false, arc);
    }

    /** Big digits; longer text shrinks to the width of "00:00". */
    private void drawBig(Canvas c, String text, float y, float size, int glow) {
        bigText.setTextSize(r * size * Math.min(1f, 5f / text.length()));
        glow(bigText, Color.WHITE, glow);
        c.drawText(text, cx, cy + r * y, bigText);
    }

    /** Small line, cut off where it would run into the inner ring. */
    private void drawSmall(Canvas c, String text, float y, float size, int color) {
        smallText.setTextSize(r * size);
        glow(smallText, color, color);
        float edge = Math.max(Math.abs(y), Math.abs(y - size));
        float width = 2 * r * (float) Math.sqrt(0.61f * 0.61f - edge * edge);
        int fits = smallText.breakText(text, true, width, null);
        if (fits < text.length()) text = text.substring(0, Math.max(0, fits - 1)).trim() + "…";
        c.drawText(text, cx, cy + r * y, smallText);
    }

    private void glow(Paint paint, int color, int glow) {
        paint.setColor(color);
        paint.setShadowLayer(r * 0.05f, 0f, 0f, glow);
    }
}
