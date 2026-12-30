package app.plain.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** Digits drawn as single rounded strokes, to match the line icons. A new digit is traced in. */
class ClockView extends View {

    /** All shapes are drawn on a grid where digits are 96 tall and up to 52 wide. */
    private static final float HEIGHT = 96, WIDTH = 52, ONE_WIDTH = 22;
    private static final Path[] DIGITS = new Path[10];
    static {
        for (int i = 0; i < 10; i++) DIGITS[i] = digit(i);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PathMeasure measure = new PathMeasure();
    private final Path partial = new Path();
    private final float fullHeight, stroke;
    private float digitHeight;
    private final boolean centred;
    private String time = "", previous = "";
    /** AM or PM, or empty. */
    private String suffix = "";
    private float progress = 1;
    private ValueAnimator animator;

    ClockView(Context context, float digitHeight, float stroke, int colour, boolean centred) {
        super(context);
        this.fullHeight = this.digitHeight = digitHeight;
        this.stroke = stroke;
        this.centred = centred;
        paint.setColor(colour);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setSuffix(String text, Typeface font) {
        if (text.equals(suffix)) return;
        suffix = text;
        letters.setTypeface(font);
        letters.setColor(paint.getColor());
        letters.setTextSize(24);
        invalidate();
    }

    void setTime(String text, boolean animate) {
        if (text.equals(time)) return;
        previous = time;
        time = text;
        setContentDescription(text);
        if (animator != null) animator.cancel();
        progress = 1;
        if (animate) {
            animator = ValueAnimator.ofFloat(0, 1);
            animator.setDuration(500);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(a -> {
                progress = (float) a.getAnimatedValue();
                invalidate();
            });
            animator.start();
        }
        invalidate();
    }

    /** Takes this many pixels off the height, down to half size. */
    void shrink(int pixels) {
        float height = Math.max(fullHeight / 2, fullHeight - pixels);
        if (height == digitHeight) return;
        digitHeight = height;
        requestLayout();
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (animator != null) animator.end();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), Math.round(digitHeight + stroke));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float scale = digitHeight / HEIGHT;
        float line = stroke / scale;
        float gap = line + 13;
        float total = -gap;
        for (int i = 0; i < time.length(); i++) total += width(time.charAt(i), line) + gap;

        if (!suffix.isEmpty()) total += 14 + letters.measureText(suffix);

        // Shrink to fit narrow screens.
        float fit = Math.min(1, getWidth() / ((total + line) * scale));
        canvas.save();
        canvas.translate(centred ? getWidth() / 2f : 0, getHeight() / 2f);
        canvas.scale(scale * fit, scale * fit);
        canvas.translate(centred ? -total / 2 : line / 2, -HEIGHT / 2);
        paint.setStrokeWidth(line);

        for (int i = 0; i < time.length(); i++) {
            char c = time.charAt(i);
            if (c == ':') {
                paint.setStyle(Paint.Style.FILL);
                float radius = line * 0.62f;
                canvas.drawCircle(radius, 30, radius, paint);
                canvas.drawCircle(radius, 68, radius, paint);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                Path path = DIGITS[c - '0'];
                if (progress < 1 && changed(i)) {
                    measure.setPath(path, false);
                    partial.rewind();
                    measure.getSegment(0, measure.getLength() * progress, partial, true);
                    path = partial;
                }
                canvas.drawPath(path, paint);
            }
            canvas.translate(width(c, line) + gap, 0);
        }
        if (!suffix.isEmpty()) canvas.drawText(suffix, 14 - gap, HEIGHT + line / 2, letters);
        canvas.restore();
    }

    /** Compared from the right, so 9:59 to 10:00 lines up. */
    private boolean changed(int i) {
        int old = previous.length() - time.length() + i;
        return old < 0 || previous.charAt(old) != time.charAt(i);
    }

    private static float width(char c, float line) {
        return c == ':' ? line * 1.24f : c == '1' ? ONE_WIDTH : WIDTH;
    }

    private static Path digit(int digit) {
        Path p = new Path();
        switch (digit) {
            case 0:
                p.moveTo(26, 0);
                p.arcTo(new RectF(0, 0, 52, 52), 270, 90);
                p.arcTo(new RectF(0, 44, 52, 96), 0, 180);
                p.arcTo(new RectF(0, 0, 52, 52), 180, 90);
                p.close();
                break;
            case 1:
                p.moveTo(0, 15);
                p.lineTo(22, 0);
                p.lineTo(22, 96);
                break;
            case 2:
                p.arcTo(new RectF(0, 0, 52, 52), 180, 180);
                p.cubicTo(52, 46, 30, 62, 0, 96);
                p.lineTo(52, 96);
                break;
            case 3:
                p.arcTo(new RectF(3, 0, 49, 46), 205, 245);
                p.arcTo(new RectF(0, 46, 52, 96), 270, 245);
                break;
            case 4:
                p.moveTo(39, 96);
                p.lineTo(39, 0);
                p.lineTo(0, 68);
                p.lineTo(52, 68);
                break;
            case 5:
                p.moveTo(47, 0);
                p.lineTo(8, 0);
                p.lineTo(4, 45);
                p.arcTo(new RectF(-4, 36, 52, 96), 238, 270);
                break;
            case 6:
                p.moveTo(38, 0);
                p.cubicTo(18, 20, 0, 46, 0, 70);
                p.arcTo(new RectF(0, 44, 52, 96), 180, -359);
                break;
            case 7:
                p.moveTo(0, 0);
                p.lineTo(52, 0);
                p.lineTo(18, 96);
                break;
            case 8:
                p.moveTo(26, 44);
                p.arcTo(new RectF(4, 0, 48, 44), 90, 359);
                p.arcTo(new RectF(0, 44, 52, 96), 270, 359);
                p.close();
                break;
            default:
                p.moveTo(14, 96);
                p.cubicTo(34, 76, 52, 50, 52, 26);
                p.arcTo(new RectF(0, 0, 52, 52), 0, -359);
                break;
        }
        return p;
    }
}
