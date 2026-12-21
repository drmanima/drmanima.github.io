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
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

/**
 * Animated HUD-style clock: rotating rings, second ticks and digital time.
 * Collapsed, it is a small badge with only the time and a seconds ring.
 */
public class JarvisClockView extends View {

    private static final int CYAN = 0xFF00E5FF;
    private static final int CYAN_DIM = 0x6600E5FF;
    private static final int CYAN_FAINT = 0x2200E5FF;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint timeText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint smallText = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();
    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEE dd MMM", Locale.getDefault());

    private boolean collapsed;

    public JarvisClockView(Context context) {
        super(context);
        // Shadow-layer glow on shapes needs software rendering before Android 9.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            setLayerType(LAYER_TYPE_SOFTWARE, null);
        }
        ring.setStyle(Paint.Style.STROKE);
        ring.setColor(CYAN_DIM);

        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeCap(Paint.Cap.BUTT);
        arc.setColor(CYAN);
        arc.setShadowLayer(12f, 0f, 0f, CYAN);

        tick.setStyle(Paint.Style.STROKE);
        tick.setStrokeCap(Paint.Cap.ROUND);

        timeText.setColor(Color.WHITE);
        timeText.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        timeText.setTextAlign(Paint.Align.CENTER);
        timeText.setShadowLayer(14f, 0f, 0f, CYAN);

        smallText.setColor(CYAN);
        smallText.setTypeface(Typeface.MONOSPACE);
        smallText.setTextAlign(Paint.Align.CENTER);
        smallText.setShadowLayer(8f, 0f, 0f, CYAN);
    }

    public void setCollapsed(boolean collapsed) {
        this.collapsed = collapsed;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        float r = Math.min(w, h) / 2f;
        bg.setShader(new RadialGradient(w / 2f, h / 2f, r,
                new int[]{0xE6021A24, 0xCC010D14, 0x00000000},
                new float[]{0f, 0.85f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float cx = w / 2f, cy = h / 2f;
        float r = Math.min(w, h) / 2f * 0.9f;

        Calendar cal = Calendar.getInstance();
        long now = System.currentTimeMillis();
        float sec = cal.get(Calendar.SECOND) + (now % 1000) / 1000f;
        String hhmm = String.format(Locale.ROOT, "%02d:%02d",
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));

        c.drawCircle(cx, cy, r / 0.9f, bg);

        if (collapsed) {
            drawBadge(c, cx, cy, r, sec, hhmm);
            // One redraw per second is enough here and saves battery.
            postInvalidateDelayed(1000 - now % 1000);
            return;
        }

        float spin = (now % 12000) / 12000f * 360f;

        // Outer thin ring
        ring.setStrokeWidth(r * 0.012f);
        c.drawCircle(cx, cy, r, ring);

        // Tick marks; ticks up to the current second light up
        for (int i = 0; i < 60; i++) {
            boolean major = i % 5 == 0;
            boolean lit = i <= (int) sec;
            tick.setColor(lit ? CYAN : CYAN_FAINT);
            tick.setStrokeWidth(r * (major ? 0.022f : 0.010f));
            double a = Math.toRadians(i * 6 - 90);
            float r1 = r * 0.97f, r2 = r * (major ? 0.86f : 0.91f);
            c.drawLine(cx + (float) Math.cos(a) * r1, cy + (float) Math.sin(a) * r1,
                    cx + (float) Math.cos(a) * r2, cy + (float) Math.sin(a) * r2, tick);
        }

        // Rotating segmented ring (clockwise)
        arc.setColor(CYAN);
        arc.setStrokeWidth(r * 0.045f);
        setOval(cx, cy, r * 0.80f);
        for (int i = 0; i < 3; i++) {
            c.drawArc(oval, spin + i * 120, 70, false, arc);
        }

        // Counter-rotating dashed inner ring
        arc.setColor(CYAN_DIM);
        arc.setStrokeWidth(r * 0.018f);
        setOval(cx, cy, r * 0.71f);
        for (int i = 0; i < 12; i++) {
            c.drawArc(oval, -spin * 1.5f + i * 30, 18, false, arc);
        }

        // Seconds progress arc
        arc.setColor(CYAN);
        arc.setStrokeWidth(r * 0.025f);
        setOval(cx, cy, r * 0.64f);
        c.drawArc(oval, -90, sec / 60f * 360f, false, arc);

        // Center readout
        String ss = String.format(Locale.ROOT, "%02d", cal.get(Calendar.SECOND));

        timeText.setTextSize(r * 0.34f);
        c.drawText(hhmm, cx, cy + r * 0.10f, timeText);

        smallText.setTextSize(r * 0.13f);
        c.drawText(ss, cx, cy + r * 0.33f, smallText);

        smallText.setTextSize(r * 0.085f);
        c.drawText("J.A.R.V.I.S.", cx, cy - r * 0.30f, smallText);
        c.drawText(dateFormat.format(cal.getTime()).toUpperCase(Locale.getDefault()),
                cx, cy + r * 0.48f, smallText);

        postInvalidateOnAnimation();
    }

    private void drawBadge(Canvas c, float cx, float cy, float r, float sec, String hhmm) {
        ring.setStrokeWidth(r * 0.04f);
        c.drawCircle(cx, cy, r * 0.92f, ring);

        arc.setColor(CYAN);
        arc.setStrokeWidth(r * 0.09f);
        setOval(cx, cy, r * 0.92f);
        c.drawArc(oval, -90, sec / 60f * 360f, false, arc);

        timeText.setTextSize(r * 0.52f);
        c.drawText(hhmm, cx, cy + r * 0.18f, timeText);
    }

    private void setOval(float cx, float cy, float rad) {
        oval.set(cx - rad, cy - rad, cx + rad, cy + rad);
    }
}
