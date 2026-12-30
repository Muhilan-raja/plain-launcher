package app.plain.launcher;

import android.animation.AnimatorInflater;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.ContextThemeWrapper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The whole launcher: a home screen, a searchable list of every app, and settings. */
public class HomeActivity extends Activity {

    private static final int MAX_FAVOURITES = 6;
    private static final int GRID_COLUMNS = 3;
    private static final int HOME_MARGIN = 24;

    // Choices offered in settings. The saved value is the position in the list.
    private static final String[] THEMES = {"Black", "Dark grey", "Light", "Wallpaper"};
    private static final int LIGHT_THEME = 2, WALLPAPER_THEME = 3;
    private static final String[] LAYOUTS = {"Icon grid", "Icon row", "Text"};
    private static final int GRID = 0, ROW = 1;
    private static final String[] ICON_STYLES = {"Line tiles", "Colour", "Greyscale"};
    private static final int LINE = 0, GREYSCALE = 2;
    private static final String[] TILE_COLOURS = {"Dark", "White"};
    private static final int[] TILE_SIZES = {80, 94, 108};
    private static final String[] SIZES = {"Small", "Medium", "Large"};
    private static final int[] TEXT_SIZES = {20, 25, 30};
    private static final int[] ICON_SIZES = {44, 54, 64};
    private static final int[] CLOCK_SIZES = {64, 88, 108};
    private static final int[] CLOCK_STROKES = {3, 7, 11};
    private static final String[] CLOCK_STYLES = {"Thin", "Regular", "Bold", "Hidden"};
    private static final int CLOCK_HIDDEN = 3;
    private static final String[] HOURS = {"Same as phone", "12-hour", "24-hour"};
    private static final String[] ALIGNMENTS = {"Left", "Centre"};

    /** Our own line drawings, and the words in an app's package name that select each one. */
    private static final Object[][] LINE_ICONS = {
            {"Phone", R.drawable.line_phone, "dialer|incallui|\\.phone$"},
            {"Messages", R.drawable.line_messages, "messaging|\\.mms|\\.sms"},
            {"Camera", R.drawable.line_camera, "camera"},
            {"Gallery", R.drawable.line_gallery, "gallery|\\.photos"},
            {"Settings", R.drawable.line_settings, "^com\\.android\\.settings$"},
            {"Weather", R.drawable.line_weather, "weather"},
            {"Browser", R.drawable.line_browser, "chrome|chromium|browser|firefox|\\.emmx$|opera"},
            {"Clock", R.drawable.line_clock, "clock"},
            {"Calendar", R.drawable.line_calendar, "calendar"},
            {"Contacts", R.drawable.line_contacts, "contacts"},
            {"Mail", R.drawable.line_mail, "mail|\\.gm$|outlook"},
            {"Maps", R.drawable.line_maps, "\\.maps"},
            {"Music", R.drawable.line_music, "music"},
            {"Video", R.drawable.line_video, "youtube|video"},
            {"Files", R.drawable.line_files, "documentsui|filemanager|fileexplorer|myfiles|\\.files"},
            {"Calculator", R.drawable.line_calculator, "calculator"},
            {"Store", R.drawable.line_store, "^com\\.android\\.vending$|appstore|samsungapps"},
            {"Notes", R.drawable.line_notes, "\\.keep$|\\.notes?\\b|notepad"},
            {"Search", R.drawable.line_search, "searchbox"},
            {"Launcher settings", R.drawable.line_launcher, "^app\\.plain\\.launcher$"},
    };
    private static final String LETTER = "Letter";
    static {
        for (Object[] icon : LINE_ICONS) icon[2] = Pattern.compile((String) icon[2]);
    }

    private static class App {
        final LauncherActivityInfo info;
        final ComponentName component;
        final String key;
        final String originalName;
        String name;
        volatile Bitmap icon;      // home screen size
        volatile Bitmap listIcon;  // app list size

        App(LauncherActivityInfo info, String ownPackage) {
            this.info = info;
            component = info.getComponentName();
            key = component.flattenToString();
            originalName = component.getPackageName().equals(ownPackage)
                    ? "Launcher settings" : String.valueOf(info.getLabel());
            name = originalName;
        }
    }

    private SharedPreferences prefs;
    private LauncherApps launcherApps;
    private UserHandle user;

    /** Every launchable app, sorted by name. Only touched on the main thread. */
    private List<App> apps = new ArrayList<>();
    private final List<App> results = new ArrayList<>();
    private int loadId;
    private volatile int iconLoadId;
    private boolean visible;
    /** Whether this window was created see-through; null until the first build. */
    private Boolean windowHasWallpaper;
    /** Apps were installed, updated or removed while we were in the background. */
    private boolean appsChanged = true;
    private boolean batteryRegistered;
    private int batteryLevel = -1;
    private boolean charging;

    private int textColour, dimColour, homeColour, panelColour;
    /** Tiles and the clock card share these. */
    private int tileColour, onTileColour;

    private FrameLayout root;
    private LinearLayout home;
    private LinearLayout favouritesView;
    private ClockView clockView;    // null when hidden
    private TextView dateView;      // null when hidden
    private TextView batteryText;
    private BatteryView batteryIcon;
    private LinearLayout drawer;
    private EditText search;
    private ListView list;
    private AppAdapter adapter;
    private ScrollView settings;
    private LinearLayout settingsRows;

    private GestureDetector gestures;
    private boolean swallowTouches;
    private boolean listWasAtTop;

    /** Height of the status and navigation bars, not counting the keyboard. */
    private int barsHeight;
    /** How much smaller each home row has to be, in pixels, for everything to fit on a short screen. */
    private int rowShrink;
    /** The settings screen is showing today's usage instead of the settings. */
    private boolean usageOpen;

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("plain", MODE_PRIVATE);
        launcherApps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        user = Process.myUserHandle();

        root = new FrameLayout(this);
        setContentView(root);
        applyInsets();
        rebuild();
        int scroll = getIntent().getIntExtra("settingsScroll", -1);
        if (state == null && scroll >= 0) { // changing theme restarted us from the settings screen
            showSettings();
            settings.post(() -> settings.scrollTo(0, scroll));
        }

        gestures = new GestureDetector(this, new Swipes());
        launcherApps.registerCallback(packageCallback);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, time);
        showTime(motion());
        watchBattery();
        if (home.getVisibility() == View.VISIBLE) popIcons();
        if (appsChanged) loadApps();
        BreakReminder.homeShown(this);
        refreshSettings(); // a permission may just have been given
    }

    /** Only listens while the level is actually on screen. */
    private void watchBattery() {
        boolean wanted = visible && prefs.getBoolean("battery", true);
        if (wanted == batteryRegistered) return;
        batteryRegistered = wanted;
        if (wanted) registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        else unregisterReceiver(batteryReceiver);
    }

    /** Give memory back when Android runs short. Redrawing on every visit would cost more power. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND) {
            iconLoadId++;
            for (App app : apps) app.listIcon = null;
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        unregisterReceiver(timeReceiver);
        watchBattery();
        root.removeCallbacks(reload);
        BreakReminder.homeLeft(this);
        if (drawerOpen()) showHome();
    }

    @Override
    protected void onDestroy() {
        launcherApps.unregisterCallback(packageCallback);
        super.onDestroy();
    }

    /** Pressing the Home button while already here. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (intent.hasExtra("settingsScroll")) {
            // Android 8 gives the restart in rebuild() back to this screen instead of a new one.
            finish();
            startActivity(intent);
            return;
        }
        showHome();
    }

    /** Back returns to the home screen; on the home screen it does nothing. */
    @Override
    public void onBackPressed() {
        if (usageOpen && settings.getVisibility() == View.VISIBLE) {
            showSettings();
            return;
        }
        showHome();
    }

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int scale = Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale;
            boolean plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            // Android sends this often, mostly for voltage or temperature. Redraw only on real changes.
            if (level == batteryLevel && plugged == charging) return;
            batteryLevel = level;
            charging = plugged;
            showBattery();
        }
    };

    private void showBattery() {
        if (batteryLevel < 0) return;
        batteryText.setText(batteryLevel + "%");
        batteryText.setContentDescription("Battery " + batteryLevel + "%" + (charging ? ", charging" : ""));
        batteryIcon.set(batteryLevel, charging);
    }

    /** Android sends this once a minute, and only while we're listening. */
    private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            // Not animated: tracing digits every minute costs about 20 times a plain redraw.
            showTime(false);
        }
    };

    private void showTime(boolean animate) {
        Date now = new Date();
        if (clockView != null) {
            int hours = choice("hours", 0, HOURS);
            boolean full = hours == 2 || hours == 0 && DateFormat.is24HourFormat(this);
            clockView.setTime(new SimpleDateFormat(full ? "HH:mm" : "h:mm", Locale.US).format(now), animate);
        }
        if (dateView != null) {
            String date = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
            float room = getResources().getDisplayMetrics().widthPixels - dp(4 * HOME_MARGIN);
            if (prefs.getBoolean("battery", true)) room -= batteryText.getPaint().measureText("100%") + dp(41);
            if (dateView.getPaint().measureText(date) > room) {
                date = new SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now);
            }
            if (!date.contentEquals(dateView.getText())) dateView.setText(date);
        }
    }

    // ---------------------------------------------------------------- saved settings

    private int choice(String key, int fallback, String[] options) {
        return Math.max(0, Math.min(options.length - 1, prefs.getInt(key, fallback)));
    }

    private int theme() { return choice("theme", 0, THEMES); }
    private int layout() { return choice("homeLayout", GRID, LAYOUTS); }
    private int clockStyle() { return choice("clockStyle", 1, CLOCK_STYLES); }
    private int textSize() { return TEXT_SIZES[choice("size", 1, SIZES)]; }
    private boolean light() { return theme() == LIGHT_THEME; }
    private boolean centred() { return choice("alignment", 1, ALIGNMENTS) == 1; }
    private int iconStyle() { return choice("iconLook", LINE, ICON_STYLES); }

    // ---------------------------------------------------------------- screens

    /** Builds every screen from the saved settings. Called again whenever one changes. */
    @SuppressWarnings("deprecation")
    private void rebuild() {
        boolean wallpaper = theme() == WALLPAPER_THEME;
        if (windowHasWallpaper == null) {
            windowHasWallpaper = wallpaper;
            if (wallpaper) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
                getWindow().setFormat(PixelFormat.TRANSLUCENT);
            }
        } else if (windowHasWallpaper != wallpaper) {
            // A window can't change between solid and see-through while showing: old screens would
            // stay visible behind new ones. recreate() reuses the window, so start afresh instead.
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setClass(this, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra("settingsScroll", settings.getScrollY()));
            return;
        }

        boolean settingsOpen = settings != null && settings.getVisibility() == View.VISIBLE;
        int scroll = settingsOpen ? settings.getScrollY() : 0;

        textColour = light() ? Color.BLACK : Color.WHITE;
        dimColour = light() ? 0xFF666666 : wallpaper ? 0xFFDDDDDD : 0xFF9A9A9A;
        int solid = light() ? 0xFFE6E6E6 : theme() == 1 ? 0xFF1C1C1E : Color.BLACK;
        boolean darkTiles = choice("tileColour", 0, TILE_COLOURS) == 0;
        tileColour = darkTiles ? 0xFF2C2C2E : Color.WHITE;
        onTileColour = darkTiles ? Color.WHITE : Color.BLACK;
        for (App app : apps) app.icon = app.listIcon = null;
        homeColour = wallpaper ? 0x55000000 : solid;
        panelColour = wallpaper ? 0xE6000000 : solid;

        getWindow().setBackgroundDrawable(new ColorDrawable(wallpaper ? Color.TRANSPARENT : solid));

        int bars = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (light()) bars |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        root.setSystemUiVisibility(bars);

        root.removeAllViews();
        buildHome();
        buildDrawer();
        buildSettings();
        show(settingsOpen ? settings : home);
        refresh();
        watchBattery();
        if (settingsOpen) settings.post(() -> settings.scrollTo(0, scroll));
    }

    private void show(View screen) {
        home.setVisibility(screen == home ? View.VISIBLE : View.INVISIBLE);
        drawer.setVisibility(screen == drawer ? View.VISIBLE : View.GONE);
        settings.setVisibility(screen == settings ? View.VISIBLE : View.GONE);
        // Solid themes already have this colour as the window background; don't paint it twice.
        if (theme() == WALLPAPER_THEME) root.setBackgroundColor(screen == home ? homeColour : panelColour);
        else root.setBackground(null);
    }

    private void showHome() {
        if (home.getVisibility() == View.VISIBLE) return;
        if (drawerOpen()) keyboard().hideSoftInputFromWindow(search.getWindowToken(), 0);
        show(home);
        if (visible) slideIn(home, -24);
    }

    private void showDrawer(boolean withKeyboard) {
        search.setText("");
        show(drawer);
        slideIn(drawer, 64);
        loadListIcons();
        if (withKeyboard) {
            search.requestFocus();
            search.post(() -> keyboard().showSoftInput(search, 0));
        } else {
            list.requestFocus();
        }
    }

    private void showSettings() {
        if (drawerOpen()) keyboard().hideSoftInputFromWindow(search.getWindowToken(), 0);
        usageOpen = false;
        fillSettings();
        settings.scrollTo(0, 0);
        show(settings);
        slideIn(settings, 64);
    }

    /**
     * Animations are short, and only ever run in response to something happening. They also stop
     * when animations are off in Android itself, which includes battery saver.
     */
    private boolean motion() {
        return prefs.getBoolean("motion", true) && ValueAnimator.areAnimatorsEnabled();
    }

    private void slideIn(View screen, int fromDp) {
        screen.animate().cancel();
        screen.setAlpha(1);
        screen.setTranslationY(0);
        if (!motion()) return;
        screen.setAlpha(0);
        screen.setTranslationY(dp(fromDp));
        screen.animate().alpha(1).translationY(0).setStartDelay(0).setDuration(220)
                .setInterpolator(new DecelerateInterpolator(2)).withLayer();
    }

    /** Coming back to the home screen: the apps grow into place one after another. */
    private void popIcons() {
        if (!motion()) return;
        int order = 0;
        for (int i = 0; i < favouritesView.getChildCount(); i++) {
            View line = favouritesView.getChildAt(i);
            ViewGroup cells = line instanceof ViewGroup ? (ViewGroup) line : null;
            int count = cells == null ? 1 : cells.getChildCount();
            for (int j = 0; j < count; j++) {
                View cell = cells == null ? line : cells.getChildAt(j);
                cell.animate().cancel();
                cell.setAlpha(0);
                cell.setScaleX(0.8f);
                cell.setScaleY(0.8f);
                cell.animate().alpha(1).scaleX(1).scaleY(1).setStartDelay(25 * order++).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(2));
            }
        }
    }

    private boolean drawerOpen() {
        return drawer.getVisibility() == View.VISIBLE;
    }

    private void buildHome() {
        home = column();
        home.setPadding(dp(HOME_MARGIN), dp(24), dp(HOME_MARGIN), dp(12));
        home.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        home.setOnLongClickListener(v -> {
            showSettings();
            return true;
        });
        buildClock();

        String note = prefs.getString("note", "");
        if (!note.isEmpty()) {
            TextView noteView = row(note);
            noteView.setTextSize(18);
            noteView.setSingleLine(false);
            noteView.setMaxLines(4);
            noteView.setPadding(dp(2), dp(24), 0, dp(8));
            noteView.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            noteView.setOnClickListener(v -> editNote());
            home.addView(noteView, wrap());
        }

        // As in the sketch: the apps sit below the middle, with search near the bottom edge.
        home.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 2));
        favouritesView = column();
        favouritesView.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        home.addView(favouritesView, matchWidth());
        home.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));

        if (prefs.getBoolean("homeSearch", true)) {
            TextView searchButton = row("Search");
            searchButton.setTextSize(18);
            searchButton.setGravity(Gravity.CENTER);
            searchButton.setMinHeight(dp(56));
            searchButton.setOnClickListener(v -> showDrawer(true));
            home.addView(searchButton, matchWidth());
        }
        root.addView(home, fill());
    }

    /** Clock, date and battery, in one card across the top unless the card is turned off. */
    private void buildClock() {
        boolean card = prefs.getBoolean("clockCard", true);
        boolean showDate = prefs.getBoolean("date", true);
        boolean showBattery = prefs.getBoolean("battery", true);
        int strong = card ? onTileColour : textColour;
        int soft = !card ? dimColour : onTileColour == Color.BLACK ? 0xFF666666 : 0xFFB0B0B0;

        LinearLayout box = column();
        if (card) {
            GradientDrawable background = new GradientDrawable();
            background.setColor(tileColour);
            background.setCornerRadius(dp(28));
            box.setBackground(background);
            box.setPadding(dp(24), dp(26), dp(24), dp(20));
        } else {
            box.setPadding(dp(8), dp(24), dp(8), 0);
        }

        clockView = null;
        if (clockStyle() != CLOCK_HIDDEN) {
            clockView = new ClockView(this, dp(CLOCK_SIZES[choice("clockSize", 1, SIZES)]),
                    dp(CLOCK_STROKES[clockStyle()]), strong, centred());
            clockView.setOnClickListener(v -> open(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
            box.addView(clockView, matchWidth());
        }

        // Date on the left and battery on the right, under the digits.
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, clockView == null ? 0 : dp(16), 0, 0);
        dateView = null;
        if (showDate) {
            dateView = new TextView(this);
            styleSmall(dateView, soft);
            dateView.setOnClickListener(v -> open(Intent.makeMainSelectorActivity(
                    Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
            line.addView(dateView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        } else {
            line.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        }
        batteryText = new TextView(this);
        batteryIcon = new BatteryView(this, soft, card ? tileColour
                : theme() == WALLPAPER_THEME ? Color.BLACK : homeColour);
        if (showBattery) {
            styleSmall(batteryText, soft);
            LinearLayout group = new LinearLayout(this);
            group.setGravity(Gravity.CENTER_VERTICAL);
            group.addView(batteryText, wrap());
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(27), dp(14));
            size.setMarginStart(dp(6));
            group.addView(batteryIcon, size);
            group.setOnClickListener(v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
            line.addView(group, wrap());
        }
        if (showDate || showBattery) box.addView(line, matchWidth());

        showTime(false);
        showBattery();
        if (clockView != null || showDate || showBattery) home.addView(box, matchWidth());
    }

    private void styleSmall(TextView view, int colour) {
        view.setTextSize(15);
        view.setTextColor(colour);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setPadding(0, dp(4), 0, dp(4));
    }

    private void buildDrawer() {
        drawer = column();
        drawer.setPadding(dp(32), dp(24), dp(32), 0);
        drawer.setClickable(true);

        search = new EditText(new ContextThemeWrapper(this, light() ? R.style.PlainLight : R.style.Plain));
        search.setHint("Search");
        search.setHintTextColor(dimColour);
        search.setTextColor(textColour);
        search.setTextSize(textSize());
        search.setBackground(null);
        search.setPadding(0, dp(12), 0, dp(12));
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v, action, event) -> {
            if (!results.isEmpty()) launch(results.get(0), list.getChildAt(0));
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                filter();
                list.setSelection(0);
            }
        });
        drawer.addView(search, matchWidth());

        adapter = new AppAdapter();
        list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setFocusableInTouchMode(true);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, position, id) -> launch(results.get(position), v));
        list.setOnItemLongClickListener((parent, v, position, id) -> {
            showAppMenu(results.get(position));
            return true;
        });
        drawer.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(drawer, fill());
    }

    /** Draw behind the system bars, but keep content clear of them and the keyboard. */
    @SuppressWarnings("deprecation")
    private void applyInsets() {
        // Otherwise Android tints the button bar grey.
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        root.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL || b - t != oldB - oldT) root.post(this::showFavourites);
        });
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int bars = insets.getStableInsetTop() + insets.getStableInsetBottom();
            if (bars != barsHeight) {
                barsHeight = bars;
                root.post(this::showFavourites);
            }
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
    }

    // ---------------------------------------------------------------- settings screen

    private void buildSettings() {
        settings = new ScrollView(this);
        settings.setVerticalScrollBarEnabled(false);
        settingsRows = column();
        settingsRows.setPadding(dp(32), dp(32), dp(32), dp(32));
        settings.addView(settingsRows);
        root.addView(settings, fill());
    }

    private void fillSettings() {
        if (usageOpen) return;
        settingsRows.removeAllViews();
        TextView title = row("Launcher settings");
        title.setTextSize(30);
        settingsRows.addView(title, matchWidth());

        heading("Home screen");
        setting("Home apps", visibleFavourites().size() + " of " + MAX_FAVOURITES, this::chooseHomeApps);
        choiceSetting("Show apps as", "homeLayout", GRID, LAYOUTS);
        if (layout() == GRID) switchSetting("App names under icons", "names", false);
        if (layout() == GRID || layout() == ROW) {
            choiceSetting("Icon style", "iconLook", LINE, ICON_STYLES);
            choiceSetting("Icon size", "iconSize", 1, SIZES);
        }
        choiceSetting("Tile colour", "tileColour", 0, TILE_COLOURS);
        switchSetting("Search button", "homeSearch", true);
        choiceSetting("Alignment", "alignment", 1, ALIGNMENTS);
        String note = prefs.getString("note", "");
        setting("Note", note.isEmpty() ? "None" : note, this::editNote);

        heading("Clock");
        choiceSetting("Clock style", "clockStyle", 1, CLOCK_STYLES);
        if (clockStyle() != CLOCK_HIDDEN) {
            choiceSetting("Clock size", "clockSize", 1, SIZES);
            choiceSetting("Time format", "hours", 0, HOURS);
        }
        switchSetting("Clock card", "clockCard", true);
        switchSetting("Date", "date", true);
        switchSetting("Battery level", "battery", true);

        heading("Look");
        choiceSetting("Theme", "theme", 0, THEMES);
        choiceSetting("Text size", "size", 1, SIZES);

        switchSetting("Animations", "motion", true);

        heading("App list");
        switchSetting("Icons in the list", "listIcons", false);
        switchSetting("Open keyboard straight away", "keyboard", true);
        setting("Hidden apps", String.valueOf(hidden().size()), this::showHiddenApps);

        heading("Wellbeing");
        boolean tracking = prefs.getBoolean("usage", false);
        boolean allowed = tracking && Usage.allowed(this);
        setting("Track app usage", !tracking ? "Off" : allowed ? "On" : "Needs access", () -> {
            if (tracking && !allowed) {
                askForUsageAccess();
                return;
            }
            prefs.edit().putBoolean("usage", !tracking).apply();
            fillSettings();
            if (!tracking && !Usage.allowed(this)) askForUsageAccess();
        });
        if (allowed) {
            setting("Today's usage", null, this::showUsage);
            int minutes = BreakReminder.minutes(this);
            boolean muted = minutes > 0 && !notifications().areNotificationsEnabled();
            setting("Remind me to take a break", minutes == 0 ? "Off" : muted ? "Notifications off"
                    : "After " + minutes + " min", muted ? this::askForNotifications : this::chooseBreak);
            if (minutes > 0) {
                setting("Apps without reminders", String.valueOf(breakSkip().size()), this::chooseBreakSkip);
            }
        }

        heading("Gestures");
        swipeSetting("Swipe left opens", "swipeLeft");
        swipeSetting("Swipe right opens", "swipeRight");

        heading("More");
        setting("Set as default launcher", null, () -> open(new Intent(Settings.ACTION_HOME_SETTINGS)));
        setting("Change wallpaper", null, () -> open(new Intent(Intent.ACTION_SET_WALLPAPER)));
        setting("Phone settings", null, () -> open(new Intent(Settings.ACTION_SETTINGS)));
        setting("Reset launcher", null, () -> dialog("Reset all launcher settings?")
                .setMessage("This clears your home apps, names, hidden apps and look.")
                .setPositiveButton("Reset", (d, w) -> {
                    prefs.edit().clear().apply();
                    addStarterApps();
                    nameAndSort(apps);
                    rebuild();
                })
                .setNegativeButton("Cancel", null).show());
    }

    private void heading(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(14);
        view.setTextColor(dimColour);
        view.setPadding(0, dp(28), 0, dp(4));
        settingsRows.addView(view, matchWidth());
    }

    private void setting(String title, String value, Runnable action) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setMinimumHeight(dp(52));
        line.setOnClickListener(v -> action.run());
        TextView name = row(title);
        name.setTextSize(18);
        name.setSingleLine(false);
        line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (value != null) {
            TextView detail = row(value);
            detail.setTextSize(16);
            detail.setTextColor(dimColour);
            detail.setMaxWidth(dp(150));
            detail.setPadding(dp(16), 0, 0, 0);
            line.addView(detail, wrap());
        }
        settingsRows.addView(line, matchWidth());
    }

    private void choiceSetting(String title, String key, int fallback, String[] options) {
        int current = choice(key, fallback, options);
        setting(title, options[current], () -> dialog(title)
                .setSingleChoiceItems(options, current, (d, which) -> {
                    d.dismiss();
                    prefs.edit().putInt(key, which).apply();
                    rebuild();
                }).show());
    }

    private void switchSetting(String title, String key, boolean fallback) {
        boolean on = prefs.getBoolean(key, fallback);
        setting(title, on ? "On" : "Off", () -> {
            prefs.edit().putBoolean(key, !on).apply();
            rebuild();
        });
    }

    private void swipeSetting(String title, String key) {
        App current = find(prefs.getString(key, ""));
        setting(title, current == null ? "Nothing" : current.name, () -> {
            String[] names = new String[apps.size() + 1];
            names[0] = "Nothing";
            for (int i = 0; i < apps.size(); i++) names[i + 1] = apps.get(i).name;
            List<App> shown = new ArrayList<>(apps);
            dialog(title).setSingleChoiceItems(names, shown.indexOf(current) + 1, (d, which) -> {
                d.dismiss();
                prefs.edit().putString(key, which == 0 ? "" : shown.get(which - 1).key).apply();
                rebuild();
            }).show();
        });
    }

    private void chooseHomeApps() {
        List<App> shown = new ArrayList<>(apps);
        List<App> chosen = visibleFavourites();
        String[] names = new String[shown.size()];
        boolean[] ticked = new boolean[shown.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = shown.get(i).name;
            ticked[i] = chosen.contains(shown.get(i));
        }
        dialog("Pick up to " + MAX_FAVOURITES + " apps")
                .setMultiChoiceItems(names, ticked, (d, which, on) -> {
                    if (on && chosen.size() >= MAX_FAVOURITES) {
                        ticked[which] = false;
                        ((AlertDialog) d).getListView().setItemChecked(which, false);
                        toast("That's " + MAX_FAVOURITES + ". Untick one first.");
                    } else if (on) {
                        chosen.add(shown.get(which));
                    } else {
                        chosen.remove(shown.get(which));
                    }
                })
                .setPositiveButton("Save", (d, w) -> {
                    List<String> keys = new ArrayList<>();
                    for (App app : chosen) keys.add(app.key);
                    saveFavourites(keys);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showHiddenApps() {
        Set<String> keys = hidden();
        List<App> hiddenApps = new ArrayList<>();
        for (App app : apps) if (keys.contains(app.key)) hiddenApps.add(app);
        if (hiddenApps.isEmpty()) {
            toast("Hold an app in the list to hide it");
            return;
        }
        String[] names = new String[hiddenApps.size()];
        for (int i = 0; i < names.length; i++) names[i] = hiddenApps.get(i).name;
        dialog("Tap to unhide")
                .setItems(names, (d, which) -> setHidden(hiddenApps.get(which), false))
                .show();
    }

    private void editNote() {
        askForText("Note", prefs.getString("note", ""), "Shown on your home screen", text -> {
            prefs.edit().putString("note", text).apply();
            rebuild();
        });
    }

    // ---------------------------------------------------------------- wellbeing

    private void askForUsageAccess() {
        dialog("Allow usage access")
                .setMessage("Android keeps a log of which apps are open. To show your usage, Plain needs "
                        + "permission to read it.\n\nChoose Plain on the next screen and allow it. "
                        + "The information stays on this phone.")
                .setPositiveButton("Open settings", (d, w) -> open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
                .setNegativeButton("Not now", null)
                .show();
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33
                && !prefs.getBoolean("askedNotifications", false)) {
            prefs.edit().putBoolean("askedNotifications", true).apply();
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 0);
        } else {
            open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        refreshSettings();
    }

    private void chooseBreak() {
        int[] minutes = {0, 15, 30, 45, 60, 90};
        String[] names = new String[minutes.length];
        int current = -1;
        for (int i = 0; i < minutes.length; i++) {
            names[i] = i == 0 ? "Off" : "After " + minutes[i] + " minutes in one app";
            if (minutes[i] == BreakReminder.minutes(this)) current = i;
        }
        dialog("Remind me to take a break").setSingleChoiceItems(names, current, (d, which) -> {
            d.dismiss();
            prefs.edit().putInt("breakMinutes", minutes[which]).apply();
            fillSettings();
            if (which > 0 && !notifications().areNotificationsEnabled()) askForNotifications();
        }).show();
    }

    private Set<String> breakSkip() {
        return new HashSet<>(prefs.getStringSet("breakSkip", Collections.emptySet()));
    }

    private void chooseBreakSkip() {
        List<App> shown = new ArrayList<>(apps);
        Set<String> skip = breakSkip();
        String[] names = new String[shown.size()];
        boolean[] ticked = new boolean[shown.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = shown.get(i).name;
            ticked[i] = skip.contains(shown.get(i).component.getPackageName());
        }
        dialog("Never remind me in")
                .setMultiChoiceItems(names, ticked, (d, which, on) -> {
                    String app = shown.get(which).component.getPackageName();
                    if (on) skip.add(app); else skip.remove(app);
                })
                .setPositiveButton("Save", (d, w) -> {
                    prefs.edit().putStringSet("breakSkip", skip).apply();
                    fillSettings();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showUsage() {
        usageOpen = true;
        new Thread(() -> {
            Usage usage = Usage.read(this);
            runOnUiThread(() -> {
                if (usageOpen && !isDestroyed()) fillUsage(usage);
            });
        }).start();
    }

    private void fillUsage(Usage usage) {
        List<String> used = new ArrayList<>();
        Map<String, String> names = new HashMap<>();
        for (App app : apps) {
            String key = app.component.getPackageName();
            // Some packages have several icons; count each package once.
            if (!isLauncher(app) && usage.today.containsKey(key) && names.put(key, app.name) == null) used.add(key);
        }
        Collections.sort(used, (a, b) -> Long.compare(usage.today.get(b).millis, usage.today.get(a).millis));
        long total = 0;
        for (String key : used) total += usage.today.get(key).millis;

        settingsRows.removeAllViews();
        TextView title = row(Usage.format(total));
        title.setTextSize(44);
        settingsRows.addView(title, matchWidth());
        heading(used.isEmpty() ? "No apps used today" : "In apps today");
        long most = used.isEmpty() ? 1 : Math.max(1, usage.today.get(used.get(0)).millis);
        for (String key : used) {
            Usage.AppTime time = usage.today.get(key);
            setting(names.get(key), Usage.format(time.millis), () -> open(new Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", key, null))));
            TextView opens = new TextView(this);
            opens.setText(time.opens == 1 ? "Opened once" : "Opened " + time.opens + " times");
            opens.setTextSize(14);
            opens.setTextColor(dimColour);
            settingsRows.addView(opens, matchWidth());
            LinearLayout bar = new LinearLayout(this);
            View filled = new View(this);
            filled.setBackgroundColor(textColour);
            bar.addView(filled, new LinearLayout.LayoutParams(0, dp(2), time.millis));
            bar.addView(new View(this), new LinearLayout.LayoutParams(0, dp(2), most - time.millis));
            LinearLayout.LayoutParams params = matchWidth();
            params.topMargin = dp(8);
            params.bottomMargin = dp(8);
            settingsRows.addView(bar, params);
        }
        settings.scrollTo(0, 0);
        slideIn(settings, 64);
    }

    private NotificationManager notifications() {
        return (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
    }

    // ---------------------------------------------------------------- app data

    private final LauncherApps.Callback packageCallback = new LauncherApps.Callback() {
        @Override public void onPackageAdded(String p, UserHandle u) { appsChanged(); }
        @Override public void onPackageRemoved(String p, UserHandle u) { appsChanged(); }
        @Override public void onPackageChanged(String p, UserHandle u) { appsChanged(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { appsChanged(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { appsChanged(); }
    };

    private final Runnable reload = this::loadApps;

    /** Updates arrive in bursts, so wait for a pause, and do nothing at all until we're visible. */
    private void appsChanged() {
        appsChanged = true;
        root.removeCallbacks(reload);
        if (visible) root.postDelayed(reload, 500);
    }

    /** Reading labels is slow on phones with many apps, so do it off the main thread. */
    private void loadApps() {
        appsChanged = false;
        final int id = ++loadId;
        new Thread(() -> {
            List<App> loaded = new ArrayList<>();
            for (LauncherActivityInfo info : launcherApps.getActivityList(null, user)) {
                loaded.add(new App(info, getPackageName()));
            }
            nameAndSort(loaded);
            runOnUiThread(() -> {
                if (id != loadId || isDestroyed()) return;
                apps = loaded;
                if (!prefs.contains("favourites")) addStarterApps();
                refresh();
            });
        }).start();
    }

    private void nameAndSort(List<App> list) {
        for (App app : list) app.name = prefs.getString("name:" + app.key, app.originalName);
        Collator collator = Collator.getInstance();
        Collections.sort(list, (a, b) -> collator.compare(a.name, b.name));
    }

    /** Redraws whatever is on screen. The other screens are filled in when they open. */
    private void refresh() {
        showFavourites();
        filter();
        refreshSettings();
        if (drawerOpen()) loadListIcons();
    }

    private void refreshSettings() {
        if (settings.getVisibility() == View.VISIBLE) fillSettings();
    }

    /** First run: fill the home screen with the usual six, where the phone has them. */
    private void addStarterApps() {
        if (apps.isEmpty()) return; // not loaded yet: saving now would leave the home screen empty for good
        Intent[] wanted = {
                new Intent(Intent.ACTION_DIAL),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING).getSelector(),
                new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).getSelector(),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY).getSelector(),
                Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR).getSelector(),
                new Intent(AlarmClock.ACTION_SHOW_ALARMS),
                new Intent(Settings.ACTION_SETTINGS)};
        List<String> keys = new ArrayList<>();
        for (Intent intent : wanted) {
            App app = appFor(intent);
            if (app != null && !keys.contains(app.key) && keys.size() < MAX_FAVOURITES) keys.add(app.key);
        }
        prefs.edit().putString("favourites", TextUtils.join("\n", keys)).apply();
    }

    private App appFor(Intent intent) {
        for (ResolveInfo match : getPackageManager().queryIntentActivities(intent, 0)) {
            for (App app : apps) {
                if (app.component.getPackageName().equals(match.activityInfo.packageName)) return app;
            }
        }
        return null;
    }

    private App find(String key) {
        for (App app : apps) if (app.key.equals(key)) return app;
        return null;
    }

    private List<String> favourites() {
        String saved = prefs.getString("favourites", "");
        return saved.isEmpty() ? new ArrayList<>()
                : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    private void saveFavourites(List<String> keys) {
        prefs.edit().putString("favourites", TextUtils.join("\n", keys)).apply();
        showFavourites();
        refreshSettings();
    }

    /** Favourites that are installed right now. Others stay saved in case they come back. */
    private List<App> visibleFavourites() {
        List<App> out = new ArrayList<>();
        for (String key : favourites()) {
            App app = find(key);
            if (app != null && out.size() < MAX_FAVOURITES) out.add(app);
        }
        return out;
    }

    private Set<String> hidden() {
        return new HashSet<>(prefs.getStringSet("hidden", Collections.emptySet()));
    }

    private void setHidden(App app, boolean hide) {
        Set<String> hidden = hidden();
        if (hide) hidden.add(app.key); else hidden.remove(app.key);
        prefs.edit().putStringSet("hidden", hidden).apply();
        filter();
        refreshSettings();
    }

    // ---------------------------------------------------------------- icons

    /** Draws an app's icon in the chosen style. Bitmaps use far less memory than icon drawables. */
    private Bitmap drawIcon(App app, int size) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (iconStyle() == LINE) {
            drawTile(app, canvas, size);
            return bitmap;
        }
        Drawable drawable = originalIcon(app);
        if (iconStyle() == GREYSCALE) {
            ColorMatrix grey = new ColorMatrix();
            grey.setSaturation(0);
            Paint paint = new Paint();
            paint.setColorFilter(new ColorMatrixColorFilter(grey));
            canvas.saveLayer(0, 0, size, size, paint);
        }
        drawable.setBounds(0, 0, size, size);
        drawable.draw(canvas);
        if (iconStyle() == GREYSCALE) canvas.restore();
        return bitmap;
    }

    /** A rounded tile holding our line drawing, else the app's own one-colour icon, else a letter. */
    private void drawTile(App app, Canvas canvas, int size) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(tileColour);
        Path tile = new Path();
        tile.addRoundRect(0, 0, size, size, size * 0.23f, size * 0.23f, Path.Direction.CW);
        canvas.drawPath(tile, paint);

        String picked = prefs.getString("icon:" + app.key, "");
        int line = lineIcon(app, picked);
        if (line != 0) {
            drawGlyph(getDrawable(line), canvas, size, 0.7f);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !picked.equals(LETTER)) {
            Drawable original = originalIcon(app);
            Drawable single = original instanceof AdaptiveIconDrawable
                    ? ((AdaptiveIconDrawable) original).getMonochrome() : null;
            if (single != null) {
                canvas.clipPath(tile);
                // These are drawn with a wide empty margin, so enlarge them past the tile.
                drawGlyph(single, canvas, size, 1.35f);
                return;
            }
        }
        paint.setColor(onTileColour);
        paint.setTextSize(size * 0.5f);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        String name = app.name.isEmpty() ? "?" : app.name;
        String letter = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
        canvas.drawText(letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private void drawGlyph(Drawable glyph, Canvas canvas, int size, float scale) {
        glyph = glyph.mutate();
        glyph.setTint(onTileColour);
        int inset = Math.round(size * (1 - scale) / 2);
        glyph.setBounds(inset, inset, size - inset, size - inset);
        glyph.draw(canvas);
    }

    private int lineIcon(App app, String picked) {
        if (picked.equals(LETTER)) return 0;
        String className = app.component.getClassName().toLowerCase(Locale.ROOT);
        // On some phones the dialler is a second icon inside the contacts app.
        String name = app.component.getPackageName().endsWith("contacts") && className.contains("dial")
                ? "dialer" : app.component.getPackageName();
        for (Object[] icon : LINE_ICONS) {
            boolean match = picked.isEmpty()
                    ? ((Pattern) icon[2]).matcher(name).find() : icon[0].equals(picked);
            if (match) return (Integer) icon[1];
        }
        return 0;
    }

    private Drawable originalIcon(App app) {
        Drawable drawable = app.info.getIcon(0);
        return drawable != null ? drawable : getPackageManager().getDefaultActivityIcon();
    }

    private void loadListIcons() {
        final int id = ++iconLoadId;
        if (!prefs.getBoolean("listIcons", false)) return;
        List<App> all = new ArrayList<>(apps);
        new Thread(() -> {
            boolean drawn = false;
            for (App app : all) {
                if (id != iconLoadId) return;
                if (app.listIcon != null) continue;
                Bitmap icon = drawIcon(app, dp(36));
                drawn = true;
                if (id == iconLoadId) app.listIcon = icon;
            }
            if (drawn) runOnUiThread(() -> adapter.notifyDataSetChanged());
        }).start();
    }

    private void changeIcon(App app) {
        String[] names = new String[LINE_ICONS.length + 2];
        names[0] = "Automatic";
        names[1] = LETTER;
        for (int i = 0; i < LINE_ICONS.length; i++) names[i + 2] = (String) LINE_ICONS[i][0];
        String picked = prefs.getString("icon:" + app.key, "");
        int current = Math.max(0, Arrays.asList(names).indexOf(picked));
        dialog("Icon for " + app.name).setSingleChoiceItems(names, current, (d, which) -> {
            d.dismiss();
            prefs.edit().putString("icon:" + app.key, which == 0 ? "" : names[which]).apply();
            app.icon = app.listIcon = null;
            refresh();
        }).show();
    }

    // ---------------------------------------------------------------- home apps

    private void showFavourites() {
        rowShrink = 0;
        if (clockView != null) clockView.shrink(0);
        fillFavourites();
        if (root.getHeight() == 0) return; // runs again once the screen size is known

        // Short screens: make the rows smaller first, then the clock.
        int over = homeOverflow();
        if (over <= 0) return;
        int rows = Math.max(1, favouritesView.getChildCount());
        int most = layout() == GRID || layout() == ROW ? Math.max(0, homeIconSize() - dp(44)) : dp(14);
        rowShrink = Math.min(most, (over + rows - 1) / rows);
        fillFavourites();
        over = homeOverflow();
        if (over > 0 && clockView != null) clockView.shrink(over);
    }

    private int homeOverflow() {
        home.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        home.requestLayout();
        return home.getMeasuredHeight() - (root.getHeight() - barsHeight);
    }

    private void fillFavourites() {
        favouritesView.removeAllViews();
        List<App> favourites = visibleFavourites();
        if (favourites.isEmpty()) {
            TextView hint = row("Swipe up for your apps.\nHold one to add it here.\nHold empty space for settings.");
            hint.setTextSize(16);
            hint.setSingleLine(false);
            hint.setTextColor(dimColour);
            favouritesView.addView(hint, wrap());
        } else if (layout() == GRID || layout() == ROW) {
            int columns = layout() == ROW ? MAX_FAVOURITES : GRID_COLUMNS;
            for (int start = 0; start < favourites.size(); start += columns) {
                LinearLayout line = new LinearLayout(this);
                for (int i = start; i < start + columns; i++) {
                    // Empty cells keep the icons lined up when there are fewer than six.
                    boolean filled = i < favourites.size();
                    line.addView(filled ? iconCell(favourites.get(i)) : new View(this),
                            new LinearLayout.LayoutParams(0, filled ? ViewGroup.LayoutParams.WRAP_CONTENT : 0, 1));
                }
                favouritesView.addView(line, matchWidth());
            }
        } else {
            for (App app : favourites) {
                TextView view = row(app.name);
                view.setPadding(0, dp(10) - rowShrink / 2, 0, dp(10) - rowShrink / 2);
                makeAppButton(view, app);
                favouritesView.addView(view, wrap());
            }
        }
    }

    private View iconCell(App app) {
        LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(10), 0, dp(10));
        cell.setContentDescription(app.name);

        ImageView image = new ImageView(this);
        int size = homeIconSize();
        if (app.icon == null) app.icon = drawIcon(app, size);
        image.setImageBitmap(app.icon);
        if (motion()) {
            image.setDuplicateParentStateEnabled(true);
            image.setStateListAnimator(AnimatorInflater.loadStateListAnimator(this, R.animator.press));
        }
        cell.addView(image, new LinearLayout.LayoutParams(size - rowShrink, size - rowShrink));

        if (layout() == GRID && prefs.getBoolean("names", false)) {
            TextView name = row(app.name);
            name.setTextSize(13);
            name.setPadding(dp(4), dp(8), dp(4), 0);
            cell.addView(name, wrap());
        }
        makeAppButton(cell, app);
        return cell;
    }

    /** In pixels, kept small enough that the icons never touch on narrow screens. */
    private int homeIconSize() {
        int choice = choice("iconSize", 1, SIZES);
        int size = iconStyle() == LINE ? TILE_SIZES[choice] : ICON_SIZES[choice];
        int columns = layout() == ROW ? MAX_FAVOURITES : GRID_COLUMNS;
        int cell = (getResources().getDisplayMetrics().widthPixels - dp(2 * HOME_MARGIN)) / columns;
        return Math.min(dp(size), cell - dp(8));
    }

    private void makeAppButton(View view, App app) {
        view.setOnClickListener(v -> launch(app, v instanceof ViewGroup ? ((ViewGroup) v).getChildAt(0) : v));
        view.setOnLongClickListener(v -> {
            showAppMenu(app);
            return true;
        });
    }

    // ---------------------------------------------------------------- app menu

    private void showAppMenu(App app) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        List<App> visible = visibleFavourites();
        int position = visible.indexOf(app);

        if (position >= 0) {
            labels.add("Remove from home");
            actions.add(() -> {
                List<String> keys = favourites();
                keys.remove(app.key);
                saveFavourites(keys);
            });
            if (position > 0) {
                labels.add("Move earlier");
                actions.add(() -> swap(app, visible.get(position - 1)));
            }
            if (position < visible.size() - 1) {
                labels.add("Move later");
                actions.add(() -> swap(app, visible.get(position + 1)));
            }
        } else {
            labels.add("Add to home");
            actions.add(() -> {
                if (visible.size() >= MAX_FAVOURITES) {
                    toast("Home is full (" + MAX_FAVOURITES + " apps)");
                    return;
                }
                List<String> keys = favourites();
                keys.remove(app.key);
                keys.add(visible.size(), app.key);
                saveFavourites(keys);
                toast("Added to home");
            });
        }
        labels.add("Rename");
        actions.add(() -> askForText("Rename", app.name, app.originalName, name -> {
            SharedPreferences.Editor edit = prefs.edit();
            // An empty name restores the original one.
            if (name.isEmpty()) edit.remove("name:" + app.key);
            else edit.putString("name:" + app.key, name);
            edit.apply();
            app.icon = app.listIcon = null; // it may show the first letter
            nameAndSort(apps);
            refresh();
        }));
        if (iconStyle() == LINE) {
            labels.add("Change icon");
            actions.add(() -> changeIcon(app));
        }
        if (!isLauncher(app)) {
            boolean isHidden = hidden().contains(app.key);
            labels.add(isHidden ? "Unhide" : "Hide from list");
            actions.add(() -> setHidden(app, !isHidden));
        }
        labels.add("App info");
        actions.add(() -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(app))));
        labels.add("Uninstall");
        actions.add(() -> open(new Intent(Intent.ACTION_DELETE, packageUri(app))));

        dialog(app.name)
                .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void swap(App a, App b) {
        List<String> keys = favourites();
        Collections.swap(keys, keys.indexOf(a.key), keys.indexOf(b.key));
        saveFavourites(keys);
    }

    // ---------------------------------------------------------------- app list

    private void filter() {
        String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        Set<String> hidden = hidden();
        List<App> starts = new ArrayList<>();
        List<App> wordStarts = new ArrayList<>();
        List<App> contains = new ArrayList<>();
        for (App app : apps) {
            if (hidden.contains(app.key)) continue;
            String name = app.name.toLowerCase(Locale.getDefault());
            if (name.startsWith(query)) starts.add(app);
            else if (name.contains(" " + query)) wordStarts.add(app);
            else if (name.contains(query)) contains.add(app);
        }
        results.clear();
        results.addAll(starts);
        results.addAll(wordStarts);
        results.addAll(contains);
        adapter.notifyDataSetChanged();
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View recycled, ViewGroup parent) {
            LinearLayout line = (LinearLayout) recycled;
            if (line == null) {
                line = new LinearLayout(HomeActivity.this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                ImageView image = new ImageView(HomeActivity.this);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
                params.setMarginEnd(dp(16));
                line.addView(image, params);
                line.addView(row(""), wrap());
                image.setVisibility(prefs.getBoolean("listIcons", false) ? View.VISIBLE : View.GONE);
            }
            App app = results.get(i);
            ((ImageView) line.getChildAt(0)).setImageBitmap(app.listIcon);
            ((TextView) line.getChildAt(1)).setText(app.name);
            return line;
        }
    }

    // ---------------------------------------------------------------- gestures

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swallowTouches = false;
            listWasAtTop = !list.canScrollVertically(-1);
        }
        if (swallowTouches) return true;
        gestures.onTouchEvent(event);
        if (swallowTouches) {
            // This became a swipe: whatever was under the finger must not also be tapped or held.
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    private class Swipes extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onScroll(MotionEvent start, MotionEvent now, float stepX, float stepY) {
            if (start == null || swallowTouches || settings.getVisibility() == View.VISIBLE) return false;
            float x = now.getX() - start.getX();
            float y = now.getY() - start.getY();
            boolean sideways = Math.abs(x) > Math.abs(y);

            if (drawerOpen()) {
                if (!sideways && listWasAtTop && y > dp(80)) {
                    swallowTouches = true;
                    showHome();
                }
            } else if (sideways) {
                App app = find(prefs.getString(x < 0 ? "swipeLeft" : "swipeRight", ""));
                if (app != null && Math.abs(x) > dp(64)) {
                    swallowTouches = true;
                    launch(app, null);
                }
            } else if (y < -dp(32)) {
                swallowTouches = true;
                showDrawer(prefs.getBoolean("keyboard", true));
            } else if (y > dp(32)) {
                swallowTouches = true;
                openNotifications();
            }
            return swallowTouches;
        }
    }

    /** Android has no public call for this; if a phone blocks it, the swipe does nothing. */
    private void openNotifications() {
        try {
            Object statusBar = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                    .getMethod("expandNotificationsPanel").invoke(statusBar);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- helpers

    private boolean isLauncher(App app) {
        return app.component.getPackageName().equals(getPackageName());
    }

    /** Opens an app, growing out of the icon or name that was touched when there is one. */
    private void launch(App app, View from) {
        if (isLauncher(app)) {
            showSettings();
            return;
        }
        try {
            Bundle options = from == null || !motion() ? null : ActivityOptions.makeClipRevealAnimation(
                    from, 0, 0, from.getWidth(), from.getHeight()).toBundle();
            launcherApps.startMainActivity(app.component, user, null, options);
        } catch (RuntimeException e) {
            toast("Can't open " + app.name);
        }
    }

    private void open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            toast("No app can do that");
        }
    }

    private Uri packageUri(App app) {
        return Uri.fromParts("package", app.component.getPackageName(), null);
    }

    private AlertDialog.Builder dialog(String title) {
        return new AlertDialog.Builder(this, light() ? R.style.DialogLight : R.style.DialogDark)
                .setTitle(title);
    }

    private interface TextResult { void accept(String text); }

    private void askForText(String title, String current, String hint, TextResult result) {
        AlertDialog.Builder builder = dialog(title);
        EditText input = new EditText(builder.getContext());
        input.setText(current);
        input.setHint(hint);
        input.setSingleLine(true);
        input.selectAll();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        builder.setView(box)
                .setPositiveButton("Save", (d, w) -> result.accept(input.getText().toString().trim()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private LinearLayout column() {
        LinearLayout view = new LinearLayout(this);
        view.setOrientation(LinearLayout.VERTICAL);
        return view;
    }

    private TextView row(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(textSize());
        view.setTextColor(textColour);
        view.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(0, dp(10), 0, dp(10));
        return view;
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
