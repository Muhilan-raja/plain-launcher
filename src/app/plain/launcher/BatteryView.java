package app.plain.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** A small battery outline filled to the current level, with a bolt while charging. */
class BatteryView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bolt = new Path();
    private final int colour, background;
    private int level;
    private boolean charging;

    BatteryView(Context context, int colour, int background) {
        super(context);
        this.colour = colour;
        this.background = background;
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        bolt.moveTo(13, 2.2f);
        bolt.lineTo(8.4f, 7.8f);
        bolt.lineTo(11.6f, 7.8f);
        bolt.lineTo(10.4f, 11.8f);
        bolt.lineTo(15, 6.2f);
        bolt.lineTo(11.8f, 6.2f);
        bolt.close();
    }

    void set(int level, boolean charging) {
        this.level = level;
        this.charging = charging;
        invalidate();
    }

    /** Drawn on a 27 by 14 grid. */
    @Override
    protected void onDraw(Canvas canvas) {
        canvas.scale(getWidth() / 27f, getHeight() / 14f);
        paint.setColor(colour);
        paint.setStrokeWidth(1.6f);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(1, 1, 22.5f, 13, 4, 4, paint);
        canvas.drawLine(25.6f, 5.5f, 25.6f, 8.5f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(3.2f, 3.2f, 3.2f + Math.max(2, 17.1f * level / 100), 10.8f, 2, 2, paint);
        if (charging) {
            // Outlined in the background colour so it reads on both the full and empty parts.
            paint.setColor(background);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            canvas.drawPath(bolt, paint);
            paint.setColor(colour);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(bolt, paint);
        }
    }
}
