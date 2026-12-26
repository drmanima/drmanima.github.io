package de.drmanima.jarvisclock;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Lies over the whole screen and shows a number in the corner of everything that can be tapped. */
@SuppressLint("ViewConstructor")
final class NumbersView extends View {

    private static final int CYAN = 0xFF00E5FF;
    private static final int DARK = 0xF002111A;
    /** How far a number may move away from its corner to be readable, in halves of its height. */
    private static final int MAX_STEPS = 40;

    private final List<Rect> targets;
    private final int size;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] origin = new int[2];

    /** @param targets in screen coordinates */
    NumbersView(Context context, List<Rect> targets) {
        super(context);
        this.targets = targets;
        size = Math.round(22 * context.getResources().getDisplayMetrics().density);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size * 0.68f);
        paint.setStrokeWidth(size * 0.07f);
    }

    int count() {
        return targets.size();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        getLocationOnScreen(origin);
        canvas.translate(-origin[0], -origin[1]);
        List<Rect> places = places(targets, size,
                new Rect(origin[0], origin[1], origin[0] + getWidth(), origin[1] + getHeight()));
        for (int i = 0; i < places.size(); i++) {
            Rect p = places.get(i);
            float edge = paint.getStrokeWidth() / 2, round = size * 0.25f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(DARK);
            canvas.drawRoundRect(p.left, p.top, p.right, p.bottom, round, round, paint);
            paint.setColor(CYAN);
            canvas.drawText(String.valueOf(i + 1), p.exactCenterX(), p.top + size * 0.75f, paint);
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawRoundRect(p.left + edge, p.top + edge, p.right - edge, p.bottom - edge,
                    round, round, paint);
        }
    }

    /** As close as possible to the top left corner of each target, without covering each other. */
    static List<Rect> places(List<Rect> targets, int size, Rect screen) {
        List<Rect> places = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            int width = size + (String.valueOf(i + 1).length() - 1) * size / 2;
            int left = Math.max(screen.left, Math.min(targets.get(i).left, screen.right - width));
            int top = Math.max(screen.top, Math.min(targets.get(i).top, screen.bottom - size));
            places.add(freePlace(new Rect(left, top, left + width, top + size), places, screen));
        }
        return places;
    }

    private static Rect freePlace(Rect wanted, List<Rect> taken, Rect screen) {
        int step = Math.max(1, wanted.height() / 2);
        for (int steps = 0; steps <= MAX_STEPS; steps++) {
            for (int y = -steps; y <= steps; y++) {
                // Only the edge of the square; what is inside has already been tried.
                int stride = Math.abs(y) == steps ? 1 : 2 * steps;
                for (int x = steps; x >= -steps; x -= stride) {
                    Rect place = new Rect(wanted);
                    place.offset(x * step, y * step);
                    if (screen.contains(place) && isFree(place, taken)) return place;
                }
            }
        }
        return wanted;
    }

    private static boolean isFree(Rect place, List<Rect> taken) {
        for (Rect other : taken) {
            if (Rect.intersects(place, other)) return false;
        }
        return true;
    }
}
