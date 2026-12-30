package app.plain.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** An upright battery filled to the current level, with a bolt while charging. */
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
        bolt.moveTo(8, 9.6f);
        bolt.lineTo(4.4f, 15.6f);
        bolt.lineTo(6.8f, 15.6f);
        bolt.lineTo(6, 20.2f);
        bolt.lineTo(9.6f, 14.2f);
        bolt.lineTo(7.2f, 14.2f);
        bolt.close();
    }

    void set(int level, boolean charging) {
        this.level = level;
        this.charging = charging;
        invalidate();
    }

    /** Drawn on a 14 by 27 grid. */
    @Override
    protected void onDraw(Canvas canvas) {
        canvas.scale(getWidth() / 14f, getHeight() / 27f);
        paint.setColor(colour);
        paint.setStrokeWidth(1.6f);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRoundRect(1, 3.6f, 13, 26, 3, 3, paint);
        canvas.drawLine(5, 1.2f, 9, 1.2f, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(3.3f, 23.7f - Math.max(2, 17.8f * level / 100), 10.7f, 23.7f, 1.2f, 1.2f, paint);
        if (charging) {
            // Outlined in the background colour so it reads on both the full and empty parts.
            paint.setColor(background);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.6f);
            canvas.drawPath(bolt, paint);
            paint.setColor(colour);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawPath(bolt, paint);
        }
    }
}
