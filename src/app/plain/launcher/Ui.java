package app.plain.launcher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** The design system: one place for colours, type, cards, rows, switches and sliders. */
class Ui {

    static final int BLACK_THEME = 0, GREY_THEME = 1, LIGHT_THEME = 2, WALLPAPER_THEME = 3, SYSTEM_THEME = 4;
    static final String[] FONTS = {"Light", "Regular", "Condensed", "Serif", "Monospace"};
    private static final String[] FAMILIES = {"sans-serif-light", "sans-serif", "sans-serif-condensed", "serif", "monospace"};
    static final int RADIUS = 24;

    interface Change { void to(int value); }

    final Activity activity;
    final SharedPreferences prefs;

    int background, surface, text, dim, line;
    /** App tiles can be white in any theme, so they have their own pair. */
    int tile, onTile;

    Ui(Activity activity, SharedPreferences prefs) {
        this.activity = activity;
        this.prefs = prefs;
        load();
    }

    /** Works out every colour from the chosen theme. */
    void load() {
        int theme = theme();
        boolean light = light();
        boolean contrast = prefs.getBoolean("contrast", false);
        background = light ? 0xFFE9E9EB : theme == GREY_THEME ? 0xFF121214 : Color.BLACK;
        surface = light ? Color.WHITE : theme == GREY_THEME ? 0xFF242427 : 0xFF1A1A1D;
        text = light ? 0xFF111111 : Color.WHITE;
        dim = light ? (contrast ? 0xFF333333 : 0xFF666669) : contrast ? 0xFFDDDDDD : 0xFF9C9CA1;
        line = light ? 0x22000000 : contrast ? 0x66FFFFFF : 0x26FFFFFF;
        // Saved as 0 dark, 1 white. Unset means "match the theme".
        int saved = prefs.getInt("tileColour", -1);
        boolean white = saved == 1 || saved != 0 && light;
        tile = white ? Color.WHITE : light ? 0xFF1A1A1D : surface;
        onTile = white ? 0xFF111111 : Color.WHITE;
    }

    int theme() {
        int theme = prefs.getInt("theme", BLACK_THEME);
        if (theme != SYSTEM_THEME) return theme;
        int night = activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES ? BLACK_THEME : LIGHT_THEME;
    }

    boolean light() { return theme() == LIGHT_THEME; }

    // ---------------------------------------------------------------- motion and touch

    /** 0 off, 1 subtle, 2 full. The old on/off setting still counts. */
    int motionLevel() {
        if (!ValueAnimator.areAnimatorsEnabled()) return 0; // off in Android, or battery saver
        return prefs.getInt("motionLevel", prefs.getBoolean("motion", true) ? 2 : 0);
    }

    int duration() { return motionLevel() == 1 ? 140 : 220; }

    void tick(View view) {
        if (prefs.getBoolean("haptics", true)) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    /** Moves a screen into place. Text and tiles never overlap, so no extra drawing layer is needed. */
    void enter(View view, float fromX, float fromY) {
        view.animate().cancel();
        view.setAlpha(1);
        view.setTranslationX(0);
        view.setTranslationY(0);
        if (motionLevel() == 0) return;
        view.setTranslationX(fromX);
        view.setTranslationY(fromY);
        view.animate().translationX(0).translationY(0).setStartDelay(0).setDuration(duration())
                .setInterpolator(new DecelerateInterpolator(2)).withEndAction(null);
    }

    // ---------------------------------------------------------------- pieces

    int dp(float value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    Typeface font() {
        int font = prefs.getInt("font", 0);
        return Typeface.create(FAMILIES[Math.max(0, Math.min(FAMILIES.length - 1, font))], Typeface.NORMAL);
    }

    TextView text(CharSequence value, float sp, int colour) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(sp * new float[]{0.9f, 1, 1.15f}[Math.max(0, Math.min(2, prefs.getInt("size", 1)))]);
        view.setTextColor(colour);
        view.setTypeface(font());
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    LinearLayout column() {
        LinearLayout view = new LinearLayout(activity);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    LinearLayout bar() {
        LinearLayout view = new LinearLayout(activity);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    GradientDrawable shape(int colour, float radiusDp) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(dp(radiusDp));
        return shape;
    }

    /** A rounded surface that lights up slightly under a finger. */
    Drawable pressable(int colour, float radiusDp) {
        int glow = colour == Color.WHITE ? 0x22000000 : light() && colour == Color.TRANSPARENT ? 0x18000000 : 0x24FFFFFF;
        return new RippleDrawable(ColorStateList.valueOf(glow),
                colour == Color.TRANSPARENT ? null : shape(colour, radiusDp), shape(Color.WHITE, radiusDp));
    }

    ImageView icon(int drawable, int colour) {
        ImageView view = new ImageView(activity);
        view.setImageResource(drawable);
        view.setImageTintList(ColorStateList.valueOf(colour));
        return view;
    }

    View divider(boolean vertical) {
        View view = new View(activity);
        view.setBackgroundColor(line);
        view.setLayoutParams(vertical ? new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(30))
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return view;
    }

    /** Icon, title and subtitle, then whatever belongs on the right. */
    LinearLayout row(int icon, String title, String subtitle, View right, Runnable action) {
        LinearLayout row = bar();
        row.setPadding(dp(20), dp(12), dp(20), dp(12));
        row.setMinimumHeight(dp(60));
        if (icon != 0) {
            LinearLayout.LayoutParams size = size(26, 26);
            size.setMarginEnd(dp(20));
            row.addView(icon(icon, text), size);
        }
        LinearLayout words = column();
        TextView name = text(title, 17, text);
        name.setSingleLine(false);
        words.addView(name);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView small = text(subtitle, 14, dim);
            small.setSingleLine(false);
            small.setMaxLines(3);
            words.addView(small);
        }
        row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (right != null) {
            LinearLayout.LayoutParams params = right.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) right.getLayoutParams() : wrap();
            params.setMarginStart(dp(12));
            row.addView(right, params);
        }
        if (action != null) {
            row.setBackground(pressable(Color.TRANSPARENT, RADIUS));
            row.setOnClickListener(v -> action.run());
        }
        return row;
    }

    View chevron() {
        ImageView view = icon(R.drawable.line_chevron, dim);
        view.setLayoutParams(size(18, 18));
        return view;
    }

    TextView value(String value) {
        TextView view = text(value, 15, dim);
        view.setMaxWidth(dp(150));
        if (value.isEmpty()) view.setVisibility(View.GONE);
        return view;
    }

    SeekBar slider(int min, int max, int value, Change change) {
        SeekBar bar = new SeekBar(activity);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        bar.setProgressTintList(ColorStateList.valueOf(text));
        bar.setThumbTintList(ColorStateList.valueOf(text));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(dim));
        bar.setMinimumHeight(dp(44));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int progress, boolean byUser) {
                if (byUser) change.to(min + progress);
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        return bar;
    }

    LinearLayout.LayoutParams size(float width, float height) {
        return new LinearLayout.LayoutParams(dp(width), dp(height));
    }

    static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    static LinearLayout.LayoutParams weight(float weight) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight);
    }

    /** A switch that slides when its value changes. */
    static class Switch extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Ui ui;
        private float position;
        private boolean on;

        Switch(Ui ui, boolean on) {
            super(ui.activity);
            this.ui = ui;
            this.on = on;
            position = on ? 1 : 0;
            setLayoutParams(ui.size(46, 26));
        }

        void set(boolean value) {
            on = value;
            float target = on ? 1 : 0;
            if (ui.motionLevel() == 0) {
                position = target;
                invalidate();
                return;
            }
            ValueAnimator slide = ValueAnimator.ofFloat(position, target).setDuration(160);
            slide.addUpdateListener(a -> {
                position = (float) a.getAnimatedValue();
                invalidate();
            });
            slide.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float height = getHeight(), radius = height / 2, inset = ui.dp(3);
            paint.setColor(on ? ui.text : ui.dim);
            paint.setAlpha(on ? 255 : 110);
            canvas.drawRoundRect(0, 0, getWidth(), height, radius, radius, paint);
            paint.setColor(on ? ui.surface : ui.light() ? Color.WHITE : ui.text);
            canvas.drawCircle(radius + position * (getWidth() - height), radius, radius - inset, paint);
        }
    }
}
