package app.plain.launcher;

import android.animation.AnimatorInflater;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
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
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Home, favourite contacts, the app list and settings all live in this one window. */
public class HomeActivity extends Activity {

    static final int MAX_FAVOURITES = 6;
    private static final int GRID_COLUMNS = 3;
    private static final int MARGIN = 23;
    private static final int SHORT_ROW = 64;

    static final int HOME = 0, DRAWER = 2, SETTINGS = 3;
    static final int ASK_NOTIFICATIONS = 0, ASK_CONTACTS = 1, ASK_CALL = 2, PICK_CONTACT = 10;

    // Choices offered in settings. The saved value is the position in the list.
    static final String[] LAYOUTS = {"Icon grid", "Icon row", "Text"};
    static final int GRID = 0, ROW = 1;
    static final String[] ICON_STYLES = {"Line", "Colour", "Greyscale"};
    static final int LINE = 0, GREYSCALE = 2;
    static final String[] TILE_COLOURS = {"Dark", "White"};
    static final String[] SIZES = {"Small", "Medium", "Large"};
    private static final int[] CLOCK_STROKES = {2, 4, 8};
    static final String[] CLOCK_STYLES = {"Thin", "Regular", "Bold", "Hidden"};
    static final int CLOCK_HIDDEN = 3;
    static final String[] HOURS = {"Same as phone", "12-hour", "24-hour"};
    static final String[] ALIGNMENTS = {"Left", "Centre"};
    static final String[] POSITIONS = {"Higher", "Middle", "Lower"};

    /** Our own line drawings, and the words in an app's package name that select each one. */
    static final Object[][] LINE_ICONS = {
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
    static final String LETTER = "Letter";
    static {
        for (Object[] icon : LINE_ICONS) icon[2] = Pattern.compile((String) icon[2]);
    }

    static class App {
        final LauncherActivityInfo info;
        final ComponentName component;
        final String key;
        final String originalName;
        String name;
        /** Prepared once so that searching doesn't do it on every key press. */
        String searchName;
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

        String pack() { return component.getPackageName(); }
    }

    /** Things other than apps that can appear in search. */
    private static class Header {
        final String text;
        Header(String text) { this.text = text; }
    }

    private static class Sum {
        final String answer;
        Sum(String answer) { this.answer = answer; }
    }

    SharedPreferences prefs;
    private SharedPreferences recent;
    Ui ui;
    private LauncherApps launcherApps;
    private UserHandle user;

    /** Every launchable app, sorted by name. Only touched on the main thread. */
    List<App> apps = new ArrayList<>();
    private final List<Object> results = new ArrayList<>();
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
    private boolean focus;
    private String screenTime;
    private long screenTimeRead;

    /** The one copy that should exist. Weak, so it never keeps a closed screen in memory. */
    private static WeakReference<HomeActivity> latest = new WeakReference<>(null);

    private FrameLayout root;
    int screen = HOME;
    LinearLayout home;
    private LinearLayout favouritesView;
    private LinearLayout dots;      // null when there is only one page
    /** The tiles are showing favourite contacts instead of apps. */
    private boolean onContacts;
    /** Where contacts sit: -1 left of the apps, 1 right of them. Always matches the swipe. */
    private int side = -1;
    private ClockView clockView;    // null when hidden
    private TextView dateView;      // null when hidden
    private TextView batteryText;
    private BatteryView batteryIcon;
    private TextView timeTitle, timeSubtitle, focusText; // null when the card is off
    private LinearLayout drawer;
    private EditText search;
    /** The signs that number pads leave out. Shown only while doing sums. */
    private LinearLayout signs;
    private ListView list;
    private AppAdapter adapter;
    private List<ContactsPage.Person> people = new ArrayList<>();
    SettingsScreen settings;
    ContactsPage contacts;

    private GestureDetector gestures;
    private boolean swallowTouches;
    private boolean listWasAtTop;
    private float downX, downY;
    private boolean dragging;

    /** Height of the status and navigation bars, not counting the keyboard. */
    private int barsHeight;
    /** How much smaller each home row has to be, in pixels, for everything to fit on a short screen. */
    int rowShrink;

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Android treats "the home app" and "an app opened from its icon" differently, which could leave
        // two complete copies of this screen in memory. The newest one replaces the other.
        HomeActivity other = latest.get();
        if (other != null && !other.isFinishing() && !other.isDestroyed()) other.finishAndRemoveTask();
        latest = new WeakReference<>(this);
        prefs = getSharedPreferences("plain", MODE_PRIVATE);
        recent = getSharedPreferences("recent", MODE_PRIVATE);
        ui = new Ui(this, prefs);
        launcherApps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        user = Process.myUserHandle();
        settings = new SettingsScreen(this);
        contacts = new ContactsPage(this);
        focus = focusActive();

        root = new FrameLayout(this);
        setContentView(root);
        applyInsets();
        gestures = new GestureDetector(this, new Swipes());
        rebuild();
        String page = getIntent().getStringExtra("settingsPage");
        if (state == null && page != null) showSettings(page); // changing theme restarted us
        launcherApps.registerCallback(packageCallback);
        NoteReminder.schedule(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        IntentFilter time = new IntentFilter(Intent.ACTION_TIME_TICK);
        time.addAction(Intent.ACTION_TIME_CHANGED);
        time.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        registerReceiver(timeReceiver, time);
        checkFocus();
        showTime(ui.motionLevel() > 0);
        watchBattery();
        if (screen == HOME && !onContacts) popIcons();
        if (appsChanged) loadApps();
        else updateScreenTime();
        BreakReminder.homeShown(this);
        settings.refresh(); // a permission may just have been given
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
        if (screen == DRAWER) showHome();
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
        if (intent.hasExtra("settingsPage")) {
            // Android 8 gives the restart in rebuild() back to this screen instead of a new one.
            finish();
            startActivity(intent);
            return;
        }
        showHome();
    }

    @Override
    public void onBackPressed() {
        if (screen == SETTINGS && settings.back()) return;
        showHome();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request >= PICK_CONTACT && result == RESULT_OK && data != null) {
            contacts.picked(request - PICK_CONTACT, data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] granted) {
        if (request == ASK_CONTACTS) contacts.permissionAnswered();
        if (request == ASK_CALL) contacts.callAnswered();
        settings.refresh();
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

    void showBattery() {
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
            checkFocus();
        }
    };

    private void showTime(boolean animate) {
        Date now = new Date();
        if (clockView != null) {
            int hours = choice("hours", 0, HOURS);
            boolean full = hours == 2 || hours == 0 && DateFormat.is24HourFormat(this);
            clockView.setSuffix(full || !prefs.getBoolean("ampm", true) ? ""
                    : new SimpleDateFormat("a", Locale.US).format(now).toUpperCase(Locale.US), ui.font());
            clockView.setTime(new SimpleDateFormat(full ? "HH:mm" : "h:mm", Locale.US).format(now), animate);
        }
        if (dateView != null) {
            String date = new SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now);
            float room = getResources().getDisplayMetrics().widthPixels - ui.dp(2 * MARGIN + 54);
            if (prefs.getBoolean("battery", true)) room -= batteryText.getPaint().measureText("100%") + ui.dp(56);
            if (dateView.getPaint().measureText(date) > room) {
                date = new SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now);
            }
            if (!date.contentEquals(dateView.getText())) dateView.setText(date);
        }
    }

    // ---------------------------------------------------------------- saved settings

    int choice(String key, int fallback, String[] options) {
        return Math.max(0, Math.min(options.length - 1, prefs.getInt(key, fallback)));
    }

    int layout() { return choice("homeLayout", GRID, LAYOUTS); }
    int clockStyle() { return choice("clockStyle", 1, CLOCK_STYLES); }
    boolean centred() { return choice("alignment", 1, ALIGNMENTS) == 1; }
    int iconStyle() { return choice("iconLook", LINE, ICON_STYLES); }

    /** Sizes are in dp. Small, medium and large from older versions are carried over. */
    int clockSize() { return prefs.getInt("clockDp", new int[]{56, 72, 92}[choice("clockSize", 1, SIZES)]); }
    int tileSize() { return prefs.getInt("tileDp", new int[]{86, 100, 112}[choice("iconSize", 1, SIZES)]); }
    int gridGap() { return prefs.getInt("gapDp", 22); }
    int cardGap() { return prefs.getInt("cardGap", 20); }

    /** Small phones get tighter spacing so that nothing is cut off or touching. */
    private boolean narrow() { return getResources().getConfiguration().screenWidthDp < 390; }
    private boolean low() { return getResources().getConfiguration().screenHeightDp < 680; }
    private boolean veryLow() { return getResources().getConfiguration().screenHeightDp < 560; }

    // ---------------------------------------------------------------- screens

    /** Builds every screen from the saved settings. Called again whenever the look changes. */
    @SuppressWarnings("deprecation")
    void rebuild() {
        ui.load();
        boolean wallpaper = ui.theme() == Ui.WALLPAPER_THEME;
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
                    .putExtra("settingsPage", settings.page()));
            return;
        }
        getWindow().setBackgroundDrawable(new ColorDrawable(wallpaper ? Color.TRANSPARENT : ui.background));

        int bars = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        if (ui.light()) bars |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        root.setSystemUiVisibility(bars);

        for (App app : apps) app.icon = app.listIcon = null;
        root.removeAllViews();
        buildHome();
        buildDrawer();
        settings.build();
        root.addView(settings.view, fill());
        show(screen == DRAWER ? HOME : screen);
        refresh();
        watchBattery();
    }

    /** After a change that only affects the home screen, such as dragging a size slider. */
    void homeChanged() {
        for (App app : apps) app.icon = null;
        root.removeView(home);
        buildHome();
        home.setVisibility(screen == HOME ? View.VISIBLE : View.INVISIBLE);
        showFavourites();
        watchBattery();
    }

    void show(int which) {
        screen = which;
        home.setVisibility(which == HOME ? View.VISIBLE : View.INVISIBLE);
        drawer.setVisibility(which == DRAWER ? View.VISIBLE : View.GONE);
        settings.view.setVisibility(which == SETTINGS ? View.VISIBLE : View.GONE);
        // Solid themes already have this colour as the window background; don't paint it twice.
        if (ui.theme() == Ui.WALLPAPER_THEME) {
            root.setBackgroundColor(which == HOME ? 0x55000000 : 0xE6000000);
        } else {
            root.setBackground(null);
        }
    }

    private void hideKeyboard() {
        keyboard().hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    void showHome() {
        if (screen == HOME) {
            if (onContacts) turnPage(false);
            return;
        }
        hideKeyboard();
        show(HOME);
        people = new ArrayList<>();
        if (!visible) return;
        ui.enter(home, 0, -ui.dp(24));
        updateScreenTime();
    }

    boolean contactsOn() { return prefs.getBoolean("contactsPage", true); }

    /** Slides the tiles over to contacts or back. Everything else on the home screen stays put. */
    private void turnPage(boolean toContacts) {
        if (toContacts) contacts.shown();
        onContacts = toContacts;
        fillDots();
        View apps = favouritesView, people = contacts.grid;
        apps.setVisibility(View.VISIBLE);
        people.setVisibility(View.VISIBLE);
        float width = root.getWidth();
        if (ui.motionLevel() == 0 || width == 0) {
            settlePage();
            return;
        }
        DecelerateInterpolator slow = new DecelerateInterpolator(1.6f);
        apps.animate().translationX(toContacts ? -side * width : 0).setDuration(ui.duration()).setInterpolator(slow);
        people.animate().translationX(toContacts ? 0 : side * width).setDuration(ui.duration()).setInterpolator(slow)
                .withEndAction(() -> {
                    if (!dragging && onContacts == toContacts) settlePage();
                });
    }

    private void settlePage() {
        favouritesView.animate().cancel();
        contacts.grid.animate().cancel();
        favouritesView.setTranslationX(0);
        contacts.grid.setTranslationX(0);
        favouritesView.setVisibility(onContacts ? View.INVISIBLE : View.VISIBLE);
        contacts.grid.setVisibility(onContacts ? View.VISIBLE : contactsOn() && layout() == GRID ? View.INVISIBLE : View.GONE);
    }

    /** Puts contacts just off screen on the side they will come from. */
    private void placeContacts(int where) {
        side = where;
        contacts.grid.animate().cancel();
        contacts.grid.setTranslationX(side * root.getWidth());
        fillDots();
    }

    void showContacts() {
        if (!contactsOn() || onContacts) return;
        if (screen != HOME) show(HOME);
        placeContacts(usualSide());
        turnPage(true);
    }

    private int usualSide() { return gesture("right").equals("contacts") ? -1 : 1; }

    /** @param numbers open with a number pad, for sums */
    private void showDrawer(boolean withKeyboard, boolean numbers) {
        search.setInputType(numbers ? InputType.TYPE_CLASS_PHONE
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        signs.setVisibility(numbers ? View.VISIBLE : View.GONE);
        search.setHint(numbers ? "Type a sum" : "Search apps…");
        show(DRAWER);
        if (search.length() > 0) search.setText(""); // also filters
        else filter();
        list.setSelection(0);
        ui.enter(drawer, 0, ui.dp(64));
        loadListIcons();
        if (prefs.getBoolean("searchContacts", false) && contacts.allowed()) {
            new Thread(() -> {
                List<ContactsPage.Person> found = contacts.everyone();
                runOnUiThread(() -> {
                    if (screen != DRAWER) return;
                    people = found;
                    if (search.length() > 0) filter();
                });
            }).start();
        }
        if (withKeyboard) {
            search.requestFocus();
            search.post(() -> keyboard().showSoftInput(search, 0));
        } else {
            list.requestFocus();
        }
    }

    void showSettings(String page) {
        hideKeyboard();
        settings.open(page);
        show(SETTINGS);
        ui.enter(settings.view, 0, ui.dp(64));
    }

    /** Coming back to the home screen: the apps grow into place one after another. */
    private void popIcons() {
        if (ui.motionLevel() < 2) return;
        int order = 0;
        for (int i = 0; i < favouritesView.getChildCount(); i++) {
            View line = favouritesView.getChildAt(i);
            ViewGroup cells = line instanceof ViewGroup ? (ViewGroup) line : null;
            int count = cells == null ? 1 : cells.getChildCount();
            for (int j = 0; j < count; j++) {
                View cell = cells == null ? line : cells.getChildAt(j);
                cell.animate().cancel();
                cell.forceHasOverlappingRendering(false); // fade without an extra drawing layer
                cell.setAlpha(0);
                cell.setScaleX(0.85f);
                cell.setScaleY(0.85f);
                cell.animate().alpha(1).scaleX(1).scaleY(1).setStartDelay(25 * order++).setDuration(220)
                        .setInterpolator(new DecelerateInterpolator(2));
            }
        }
    }

    // ---------------------------------------------------------------- home screen

    private void buildHome() {
        home = ui.column();
        home.setPadding(ui.dp(MARGIN), ui.dp(16), ui.dp(MARGIN), ui.dp(4));
        home.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        home.setOnLongClickListener(v -> {
            showSettings("");
            return true;
        });
        buildClock();
        buildTimeCard();

        String note = prefs.getString("note", "");
        if (!note.isEmpty()) {
            TextView noteView = ui.text(note, 17, ui.text);
            noteView.setSingleLine(false);
            noteView.setMaxLines(3);
            noteView.setPadding(ui.dp(4), ui.dp(16), ui.dp(4), ui.dp(4));
            noteView.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
            noteView.setOnClickListener(v -> showSettings("notes"));
            home.addView(noteView, Ui.wide());
        }

        int position = choice("position", 1, POSITIONS);
        home.addView(new View(this), new LinearLayout.LayoutParams(0, 0, position + 0.5f));
        favouritesView = ui.column();
        favouritesView.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        LinearLayout.LayoutParams apart = Ui.wide();
        apart.topMargin = apart.bottomMargin = ui.dp(low() ? 10 : 14);
        contacts.build();
        FrameLayout pages = new FrameLayout(this);
        pages.addView(favouritesView, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        pages.addView(contacts.grid, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL));
        // Let sliding tiles reach the edge of the screen instead of being cut off at the margin.
        pages.setClipChildren(false);
        home.setClipChildren(false);
        home.setClipToPadding(false);
        if (!contactsOn()) onContacts = false;
        side = usualSide();
        settlePage();
        home.addView(pages, apart);
        home.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 2.5f - position));

        if (prefs.getBoolean("homeSearch", true)) buildSearchBar();
        buildFooter();
        root.addView(home, 0, fill());
    }

    /** Digits, a thin line, then the date and battery. */
    private void buildClock() {
        boolean card = prefs.getBoolean("clockCard", true);
        boolean showDate = prefs.getBoolean("date", true);
        boolean showBattery = prefs.getBoolean("battery", true);
        LinearLayout box = ui.column();
        if (card) box.setBackground(ui.shape(ui.surface, Ui.RADIUS));
        box.setPadding(ui.dp(27), ui.dp(!card ? 12 : low() ? 18 : 26), ui.dp(27), ui.dp(!card ? 0 : low() ? 8 : 14));

        clockView = null;
        if (clockStyle() != CLOCK_HIDDEN) {
            clockView = new ClockView(this, ui.dp(clockSize()), ui.dp(CLOCK_STROKES[clockStyle()]), ui.text, centred());
            clockView.setOnClickListener(v -> open(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
            box.addView(clockView, Ui.wide());
            if (showDate || showBattery) {
                View line = ui.divider(false);
                ((LinearLayout.LayoutParams) line.getLayoutParams()).topMargin = ui.dp(low() ? 12 : 18);
                box.addView(line);
            }
        }

        LinearLayout line = ui.bar();
        line.setPadding(0, ui.dp(9), 0, 0);
        dateView = null;
        if (showDate) {
            dateView = ui.text("", 17, ui.text);
            dateView.setLetterSpacing(0.03f);
            dateView.setMinHeight(ui.dp(38));
            dateView.setGravity(Gravity.CENTER_VERTICAL);
            dateView.setOnClickListener(v -> open(Intent.makeMainSelectorActivity(
                    Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
            line.addView(dateView, Ui.weight(1));
        } else {
            line.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        }
        batteryText = ui.text("", 15, ui.text);
        batteryIcon = new BatteryView(this, ui.text, card ? ui.surface : ui.background);
        if (showBattery) {
            if (showDate) line.addView(ui.divider(true));
            LinearLayout group = ui.bar();
            group.setMinimumHeight(ui.dp(38));
            group.setPadding(ui.dp(18), 0, 0, 0);
            LinearLayout.LayoutParams size = ui.size(14, 27);
            size.setMarginEnd(ui.dp(9));
            group.addView(batteryIcon, size);
            group.addView(batteryText, Ui.wrap());
            group.setOnClickListener(v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
            line.addView(group, Ui.wrap());
        }
        if (showDate || showBattery) box.addView(line, Ui.wide());

        showTime(false);
        showBattery();
        if (clockView != null || showDate || showBattery) home.addView(box, Ui.wide());
    }

    /** Screen time on the left, focus mode on the right. */
    private void buildTimeCard() {
        timeTitle = timeSubtitle = focusText = null;
        if (!prefs.getBoolean("timeCard", true)) return;
        LinearLayout card = ui.bar();
        card.setBackground(ui.shape(ui.surface, 22));

        LinearLayout left = ui.bar();
        left.setPadding(ui.dp(narrow() ? 16 : 26), 0, ui.dp(8), 0);
        left.setBackground(ui.pressable(Color.TRANSPARENT, 22));
        left.setOnClickListener(v -> showSettings("wellbeing"));
        LinearLayout.LayoutParams size = ui.size(28, 28);
        size.setMarginEnd(ui.dp(narrow() ? 12 : 20));
        left.addView(ui.icon(R.drawable.line_clock, ui.text), size);
        LinearLayout words = ui.column();
        timeTitle = ui.text("", 16, ui.text);
        timeSubtitle = ui.text("", 13, ui.dim);
        words.addView(timeTitle);
        words.addView(timeSubtitle);
        left.addView(words, Ui.weight(1));
        card.addView(left, new LinearLayout.LayoutParams(0, ui.dp(low() ? 54 : 61), narrow() ? 1.15f : 1.35f));

        card.addView(ui.divider(true));
        LinearLayout right = ui.bar();
        right.setPadding(ui.dp(narrow() ? 12 : 16), 0, ui.dp(narrow() ? 8 : 16), 0);
        right.setBackground(ui.pressable(Color.TRANSPARENT, 22));
        right.setOnClickListener(v -> {
            ui.tick(v);
            toggleFocus();
        });
        focusText = ui.text("", narrow() ? 14 : 15, ui.text);
        right.addView(focusText, Ui.weight(1));
        right.addView(ui.chevron());
        card.addView(right, new LinearLayout.LayoutParams(0, ui.dp(low() ? 54 : 61), 1));

        LinearLayout.LayoutParams params = Ui.wide();
        params.topMargin = ui.dp(low() ? Math.min(12, cardGap()) : cardGap());
        home.addView(card, params);
        showScreenTime();
    }

    private void showScreenTime() {
        if (timeTitle == null) return;
        boolean on = prefs.getBoolean("usage", false) && Usage.allowed(this);
        setIfNew(timeTitle, !on ? "Screen time" : screenTime == null ? "…" : screenTime);
        String subtitle = on ? "Screen time today" : "Tap to turn on";
        if (!subtitle.equals(timeSubtitle.getTag())) { // a shortened one is left alone
            timeSubtitle.setTag(subtitle);
            timeSubtitle.setText(subtitle);
        }
        timeSubtitle.post(() -> {
            // Some phones have wider letters.
            if (timeSubtitle != null && timeSubtitle.getLayout() != null && timeSubtitle.getLayout().getEllipsisCount(0) > 0) {
                timeSubtitle.setText(on ? "Used today" : "Turn on");
            }
        });
        setIfNew(focusText, focus ? "Focus is on" : "Stay focused");
    }

    /** Setting the same text again would still make Android lay out the whole screen. */
    private static void setIfNew(TextView view, String text) {
        if (!text.contentEquals(view.getText())) view.setText(text);
    }

    /** Reads Android's log at most once a minute, and only when the card is there to show it. */
    private void updateScreenTime() {
        showScreenTime();
        if (timeTitle == null || !prefs.getBoolean("usage", false) || apps.isEmpty() || !Usage.allowed(this)) return;
        long now = SystemClock.elapsedRealtime();
        if (screenTime != null && now - screenTimeRead < 60_000) return;
        screenTimeRead = now;
        Set<String> packages = new HashSet<>();
        for (App app : apps) if (!isLauncher(app)) packages.add(app.pack());
        new Thread(() -> {
            String total = Usage.format(Usage.read(this).total(packages));
            runOnUiThread(() -> {
                screenTime = total;
                if (!isDestroyed()) showScreenTime();
            });
        }).start();
    }

    private void buildSearchBar() {
        LinearLayout bar = ui.bar();
        bar.setBackground(ui.pressable(ui.surface, 28));
        bar.setPadding(ui.dp(22), 0, ui.dp(6), 0);
        bar.setOnClickListener(v -> showDrawer(true, false));
        LinearLayout.LayoutParams size = ui.size(22, 22);
        size.setMarginEnd(ui.dp(18));
        bar.addView(ui.icon(R.drawable.line_search, ui.text), size);
        bar.addView(ui.text("Search apps…", 16, ui.dim), Ui.weight(1));
        if (prefs.getBoolean("calculator", true)) {
            bar.addView(ui.divider(true));
            ImageView sums = ui.icon(R.drawable.line_calculator, ui.text);
            sums.setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16));
            sums.setContentDescription("Calculator");
            sums.setBackground(ui.pressable(Color.TRANSPARENT, 28));
            sums.setOnClickListener(v -> showDrawer(true, true));
            bar.addView(sums, ui.size(56, 54));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(55));
        params.setMargins(ui.dp(4), 0, ui.dp(4), 0);
        home.addView(bar, params);
    }

    /** Page dots and the hint that the app list is a swipe up. */
    private void buildFooter() {
        dots = null;
        if (contactsOn()) {
            dots = ui.bar();
            dots.setGravity(Gravity.CENTER);
            dots.setOnClickListener(v -> {
                if (onContacts) turnPage(false);
                else showContacts();
            });
            fillDots();
        }
        home.addView(dots != null ? dots : new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(low() ? 26 : 36)));
        if (veryLow()) return;
        ImageView up = ui.icon(R.drawable.line_up, ui.dim);
        up.setPadding(ui.dp(24), ui.dp(4), ui.dp(24), ui.dp(4));
        up.setContentDescription("All apps");
        up.setOnClickListener(v -> showDrawer(prefs.getBoolean("keyboard", true), false));
        LinearLayout.LayoutParams params = ui.size(72, 32);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        home.addView(up, params);
    }

    /** The dots sit in the same order as the pages. */
    private void fillDots() {
        if (dots == null) return;
        dots.removeAllViews();
        dots.setContentDescription(onContacts ? "Home apps" : "Favourite contacts");
        for (int i = 0; i < 2; i++) {
            boolean contactsDot = (i == 0) == (side < 0);
            View dot = new View(this);
            dot.setBackground(ui.shape(contactsDot == onContacts ? ui.text : ui.line, 4));
            LinearLayout.LayoutParams size = ui.size(8, 8);
            size.setMargins(ui.dp(6), 0, ui.dp(6), 0);
            dots.addView(dot, size);
        }
    }

    // ---------------------------------------------------------------- home apps

    void showFavourites() {
        rowShrink = 0;
        if (clockView != null) clockView.shrink(0);
        fillFavourites();
        if (root.getHeight() == 0) return; // runs again once the screen size is known

        // Short screens: make the rows smaller first, then the clock.
        int over = homeOverflow();
        if (over > 0) {
            int rows = Math.max(1, favouritesView.getChildCount());
            int most = layout() == GRID ? Math.max(0, tileHeight() - ui.dp(SHORT_ROW)) : layout() == ROW ? 0 : ui.dp(14);
            rowShrink = Math.min(most, (over + rows - 1) / rows);
            fillFavourites();
            over = homeOverflow();
            if (over > 0 && clockView != null) clockView.shrink(over);
        }
        settings.homeRedrawn();
    }

    private int homeOverflow() {
        home.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        home.requestLayout();
        return home.getMeasuredHeight() - (root.getHeight() - barsHeight);
    }

    private void fillFavourites() {
        contacts.fill();
        favouritesView.removeAllViews();
        List<App> favourites = homeApps();
        if (favourites.isEmpty()) {
            TextView hint = ui.text(focus ? "No essential apps chosen."
                    : "Swipe up for your apps.\nHold one to add it here.\nHold empty space for settings.", 16, ui.dim);
            hint.setSingleLine(false);
            favouritesView.addView(hint, Ui.wrap());
        } else if (layout() == GRID || layout() == ROW) {
            int columns = layout() == ROW ? MAX_FAVOURITES : GRID_COLUMNS;
            for (int start = 0; start < favourites.size(); start += columns) {
                LinearLayout line = new LinearLayout(this);
                for (int i = start; i < start + columns; i++) {
                    // Empty cells keep the tiles lined up when there are fewer than six.
                    boolean filled = i < favourites.size();
                    line.addView(filled ? tile(favourites.get(i)) : new View(this),
                            new LinearLayout.LayoutParams(0, filled ? ViewGroup.LayoutParams.WRAP_CONTENT : 0, 1));
                }
                LinearLayout.LayoutParams params = Ui.wide();
                if (start > 0) params.topMargin = rowGap();
                favouritesView.addView(line, params);
            }
        } else {
            for (App app : favourites) {
                TextView view = ui.text(app.name, 24, ui.text);
                view.setPadding(0, ui.dp(9) - rowShrink / 2, 0, ui.dp(9) - rowShrink / 2);
                view.setOnClickListener(v -> launch(app, v));
                view.setOnLongClickListener(v -> {
                    showAppMenu(app);
                    return true;
                });
                favouritesView.addView(view, Ui.wrap());
            }
        }
    }

    int rowGap() { return ui.dp(low() ? Math.min(12, gridGap()) : gridGap() * 1.15f); }

    int tileWidth() {
        boolean row = layout() == ROW;
        int cell = (getResources().getDisplayMetrics().widthPixels - ui.dp(2 * MARGIN)) / (row ? MAX_FAVOURITES : GRID_COLUMNS);
        return Math.min(ui.dp(row ? tileSize() / 2f : tileSize()), cell - ui.dp(row ? 6 : Math.min(gridGap(), 40)));
    }

    private boolean labels() { return layout() == GRID && prefs.getBoolean("names", true); }

    int tileHeight() { return labels() ? Math.round(tileWidth() * 1.07f) : tileWidth(); }

    private View tile(App app) {
        int width = tileWidth(), height = tileHeight() - rowShrink;
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(ui.pressable(ui.tile, layout() == ROW ? 14 : Ui.RADIUS));
        tile.setContentDescription(app.name);
        int size = Math.round(width * 0.5f);
        if (labels()) size = Math.min(size, height - ui.dp(38));

        ImageView image = new ImageView(this);
        if (app.icon == null) app.icon = drawIcon(app, Math.round(width * 0.5f), false);
        image.setImageBitmap(app.icon);
        tile.addView(image, new LinearLayout.LayoutParams(size, size));
        if (labels()) {
            TextView name = ui.text(app.name, 13, ui.onTile);
            name.setPadding(ui.dp(6), ui.dp(7), ui.dp(6), 0);
            tile.addView(name, Ui.wrap());
        }
        if (ui.motionLevel() > 0) {
            tile.setStateListAnimator(AnimatorInflater.loadStateListAnimator(this, R.animator.press));
        }
        tile.setOnClickListener(v -> {
            ui.tick(v);
            launch(app, v);
        });
        tile.setOnLongClickListener(v -> {
            showAppMenu(app);
            return true;
        });
        FrameLayout cell = new FrameLayout(this);
        cell.addView(tile, new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        return cell;
    }

    // ---------------------------------------------------------------- focus mode

    Set<String> essentials() {
        return new HashSet<>(prefs.getStringSet("essential", Collections.emptySet()));
    }

    /** On when switched on by hand, or during the daily schedule unless it was ended early. */
    boolean focusActive() {
        if (prefs.getBoolean("focus", false)) return true;
        if (!prefs.getBoolean("focusSchedule", false)) return false;
        return inSchedule() && System.currentTimeMillis() > prefs.getLong("focusSkip", 0);
    }

    private boolean inSchedule() {
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int from = prefs.getInt("focusFrom", 9 * 60), to = prefs.getInt("focusTo", 17 * 60);
        return from <= to ? minute >= from && minute < to : minute >= from || minute < to;
    }

    void toggleFocus() {
        if (!focus && essentials().isEmpty()) {
            showSettings("focus"); // nothing chosen yet
            return;
        }
        SharedPreferences.Editor edit = prefs.edit().putBoolean("focus", !focus);
        if (focus && inSchedule()) {
            // Ended early: stay off until today's scheduled time is over.
            Calendar now = Calendar.getInstance();
            int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            int left = (prefs.getInt("focusTo", 17 * 60) - minute + 24 * 60) % (24 * 60);
            edit.putLong("focusSkip", System.currentTimeMillis() + left * 60_000L);
        } else if (!focus) {
            edit.remove("focusSkip");
        }
        edit.apply();
        checkFocus();
        toast(focus ? "Focus on: only your essential apps are shown" : "Focus off");
    }

    /** Your own six apps are never changed by focus mode, only covered. */
    void checkFocus() {
        boolean now = focusActive();
        if (now == focus) return;
        focus = now;
        showScreenTime();
        refresh();
    }

    private List<App> homeApps() {
        if (!focus) return visibleFavourites();
        Set<String> essential = essentials();
        List<App> out = new ArrayList<>();
        for (App app : visibleFavourites()) if (essential.contains(app.key)) out.add(app);
        for (App app : apps) {
            if (out.size() < MAX_FAVOURITES && essential.contains(app.key) && !out.contains(app)) out.add(app);
        }
        return out;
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
    void appsChanged() {
        appsChanged = true;
        root.removeCallbacks(reload);
        if (visible) root.postDelayed(reload, 500);
    }

    /** Reading labels is slow on phones with many apps, so do it off the main thread. */
    void loadApps() {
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

    void nameAndSort(List<App> list) {
        for (App app : list) {
            app.name = prefs.getString("name:" + app.key, app.originalName);
            app.searchName = app.name.toLowerCase(Locale.getDefault());
        }
        Collator collator = Collator.getInstance();
        Collections.sort(list, (a, b) -> collator.compare(a.name, b.name));
    }

    /** Redraws whatever is on screen. The other screens are filled in when they open. */
    void refresh() {
        showFavourites();
        updateScreenTime();
        settings.refresh();
        if (screen == DRAWER) {
            filter();
            loadListIcons();
        }
    }

    /** First run: fill the home screen with the usual six, where the phone has them. */
    void addStarterApps() {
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

    App appFor(Intent intent) {
        for (ResolveInfo match : getPackageManager().queryIntentActivities(intent, 0)) {
            for (App app : apps) {
                if (app.component.getPackageName().equals(match.activityInfo.packageName)) return app;
            }
        }
        return null;
    }

    App find(String key) {
        for (App app : apps) if (app.key.equals(key)) return app;
        return null;
    }

    List<String> favourites() {
        String saved = prefs.getString("favourites", "");
        return saved.isEmpty() ? new ArrayList<>()
                : new ArrayList<>(Arrays.asList(saved.split("\n")));
    }

    void saveFavourites(List<String> keys) {
        prefs.edit().putString("favourites", TextUtils.join("\n", keys)).apply();
        showFavourites();
        settings.refresh();
    }

    /** Favourites that are installed right now. Others stay saved in case they come back. */
    List<App> visibleFavourites() {
        List<App> out = new ArrayList<>();
        for (String key : favourites()) {
            App app = find(key);
            if (app != null && out.size() < MAX_FAVOURITES) out.add(app);
        }
        return out;
    }

    Set<String> hidden() {
        return new HashSet<>(prefs.getStringSet("hidden", Collections.emptySet()));
    }

    void setHidden(App app, boolean hide) {
        Set<String> hidden = hidden();
        if (hide) hidden.add(app.key); else hidden.remove(app.key);
        prefs.edit().putStringSet("hidden", hidden).apply();
        if (screen == DRAWER) filter();
        settings.refresh();
    }

    // ---------------------------------------------------------------- icons

    /** Draws an app's icon in the chosen style. Bitmaps use far less memory than icon drawables. */
    private Bitmap drawIcon(App app, int size, boolean withTile) {
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (iconStyle() == LINE) {
            drawLineIcon(app, canvas, size, withTile);
            return bitmap;
        }
        Drawable drawable = originalIcon(app, size);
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

    /** Our line drawing, else the app's own one-colour icon, else a letter. */
    private void drawLineIcon(App app, Canvas canvas, int size, boolean withTile) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (withTile) {
            paint.setColor(ui.tile);
            canvas.drawRoundRect(0, 0, size, size, size * 0.26f, size * 0.26f, paint);
        }
        String picked = prefs.getString("icon:" + app.key, "");
        int line = lineIcon(app, picked);
        if (line != 0) {
            drawGlyph(getDrawable(line), canvas, size, withTile ? 0.64f : 1);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && !picked.equals(LETTER)) {
            Drawable original = originalIcon(app, size);
            Drawable single = original instanceof AdaptiveIconDrawable
                    ? ((AdaptiveIconDrawable) original).getMonochrome() : null;
            if (single != null) {
                // These are drawn with a wide empty margin, so enlarge them past the edge.
                drawGlyph(single, canvas, size, withTile ? 1.2f : 1.75f);
                return;
            }
        }
        paint.setColor(ui.onTile);
        paint.setTextSize(size * (withTile ? 0.5f : 0.86f));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(ui.font());
        String name = app.name.isEmpty() ? "?" : app.name;
        String letter = name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.getDefault());
        canvas.drawText(letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private void drawGlyph(Drawable glyph, Canvas canvas, int size, float scale) {
        glyph = glyph.mutate();
        glyph.setTint(ui.onTile);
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

    private Drawable originalIcon(App app, int size) {
        // Full-size icons can take over a megabyte each. The visible part is two thirds of the picture,
        // drawn on a 72 dp grid, so this asks for the smallest version that is still sharp.
        int wanted = Math.round(size * 1.3f * 160 / 72);
        int density = wanted <= 240 ? 240 : wanted <= 320 ? 320 : wanted <= 480 ? 480 : 640;
        Drawable drawable = app.info.getIcon(density);
        return drawable != null ? drawable : getPackageManager().getDefaultActivityIcon();
    }

    void loadListIcons() {
        final int id = ++iconLoadId;
        if (!prefs.getBoolean("listIcons", false)) return;
        List<App> all = new ArrayList<>(apps);
        new Thread(() -> {
            boolean drawn = false;
            for (App app : all) {
                if (id != iconLoadId) return;
                if (app.listIcon != null) continue;
                Bitmap icon = drawIcon(app, ui.dp(36), true);
                drawn = true;
                if (id == iconLoadId) app.listIcon = icon;
            }
            if (drawn) runOnUiThread(() -> adapter.notifyDataSetChanged());
        }).start();
    }

    void changeIcon(App app) {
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

    // ---------------------------------------------------------------- app menu

    void showAppMenu(App app) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        List<App> visible = visibleFavourites();
        int position = visible.indexOf(app);

        if (position >= 0) {
            labels.add("Replace");
            actions.add(() -> pickApp("Replace " + app.name, other -> {
                List<String> keys = favourites();
                keys.remove(other.key);
                keys.set(keys.indexOf(app.key), other.key);
                saveFavourites(keys);
            }));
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
            if (prefs.getBoolean("usage", false) && Usage.allowed(this)) {
                labels.add("Daily limit");
                actions.add(() -> chooseLimit(app));
            }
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

    interface AppChoice { void picked(App app); }

    void pickApp(String title, AppChoice choice) {
        List<App> shown = new ArrayList<>(apps);
        String[] names = new String[shown.size()];
        for (int i = 0; i < names.length; i++) names[i] = shown.get(i).name;
        dialog(title).setItems(names, (d, which) -> choice.picked(shown.get(which))).show();
    }

    void chooseLimit(App app) {
        int[] minutes = {0, 15, 30, 45, 60, 90, 120, 180};
        String[] names = new String[minutes.length];
        int current = -1;
        for (int i = 0; i < minutes.length; i++) {
            names[i] = i == 0 ? "No limit" : Usage.format(minutes[i] * 60_000L) + " a day";
            if (minutes[i] == prefs.getInt("limit:" + app.pack(), 0)) current = i;
        }
        dialog("Daily limit for " + app.name).setSingleChoiceItems(names, current, (d, which) -> {
            d.dismiss();
            SharedPreferences.Editor edit = prefs.edit();
            if (which == 0) edit.remove("limit:" + app.pack());
            else edit.putInt("limit:" + app.pack(), minutes[which]);
            edit.apply();
            settings.refresh();
        }).show();
    }

    void chooseHomeApps() {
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

    void showHiddenApps() {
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

    // ---------------------------------------------------------------- app list and search

    private void buildDrawer() {
        drawer = ui.column();
        drawer.setPadding(ui.dp(MARGIN), ui.dp(16), ui.dp(MARGIN), 0);
        drawer.setClickable(true);

        LinearLayout bar = ui.bar();
        bar.setBackground(ui.shape(ui.surface, 28));
        bar.setPadding(ui.dp(22), 0, ui.dp(16), 0);
        LinearLayout.LayoutParams size = ui.size(22, 22);
        size.setMarginEnd(ui.dp(14));
        bar.addView(ui.icon(R.drawable.line_search, ui.text), size);
        search = new EditText(new ContextThemeWrapper(this, ui.light() ? R.style.PlainLight : R.style.Plain));
        search.setHintTextColor(ui.dim);
        search.setTextColor(ui.text);
        search.setTextSize(17);
        search.setTypeface(ui.font());
        search.setBackground(null);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setOnEditorActionListener((v, action, event) -> {
            if (search.length() == 0) return true;
            for (int i = 0; i < results.size(); i++) {
                if (results.get(i) instanceof Header) continue;
                openResult(results.get(i), list.getChildAt(i));
                break;
            }
            return true;
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                if (screen != DRAWER) return;
                filter();
                list.setSelection(0);
            }
        });
        bar.addView(search, new LinearLayout.LayoutParams(0, ui.dp(55), 1));
        drawer.addView(bar, Ui.wide());
        signs = ui.bar();
        signs.setPadding(0, ui.dp(10), 0, 0);
        String[] shown = {"+", "−", "×", "÷", "(", ")"}, typed = {"+", "-", "*", "/", "(", ")"};
        for (int i = 0; i < shown.length; i++) {
            String sign = typed[i];
            TextView key = ui.text(shown[i], 22, ui.text);
            key.setGravity(Gravity.CENTER);
            key.setBackground(ui.pressable(ui.surface, 16));
            key.setOnClickListener(v -> {
                ui.tick(v);
                int at = Math.max(0, search.getSelectionEnd());
                search.getText().insert(at, sign);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, ui.dp(46), 1);
            params.setMargins(ui.dp(3), 0, ui.dp(3), 0);
            signs.addView(key, params);
        }
        drawer.addView(signs, Ui.wide());

        adapter = new AppAdapter();
        list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setFocusableInTouchMode(true);
        list.setPadding(ui.dp(8), ui.dp(8), ui.dp(8), 0);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, v, position, id) -> openResult(results.get(position), v));
        list.setOnItemLongClickListener((parent, v, position, id) -> {
            if (!(results.get(position) instanceof App)) return false;
            showAppMenu((App) results.get(position));
            return true;
        });
        drawer.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(drawer, fill());
    }

    private void filter() {
        String query = search.getText().toString().trim().toLowerCase(Locale.getDefault());
        Set<String> hidden = hidden();
        Set<String> essential = focus ? essentials() : null;
        List<App> wordStarts = new ArrayList<>();
        List<App> contains = new ArrayList<>();
        results.clear();
        if (query.isEmpty()) {
            if (signs.getVisibility() == View.VISIBLE) { // just sums, no list of apps behind them
                adapter.notifyDataSetChanged();
                return;
            }
            addRecent(hidden, essential);
        } else if (prefs.getBoolean("calculator", true)) {
            String answer = Calculator.solve(query);
            if (answer != null) results.add(new Sum(answer));
        }
        for (App app : apps) {
            if (hidden.contains(app.key)) continue;
            if (essential != null && !essential.contains(app.key) && !isLauncher(app)) continue;
            if (app.searchName.startsWith(query)) results.add(app);
            else if (app.searchName.contains(" " + query)) wordStarts.add(app);
            else if (app.searchName.contains(query)) contains.add(app);
        }
        results.addAll(wordStarts);
        results.addAll(contains);
        if (!query.isEmpty()) {
            int found = 0;
            for (ContactsPage.Person person : people) {
                String name = person.name.toLowerCase(Locale.getDefault());
                if (!name.startsWith(query) && !name.contains(" " + query)) continue;
                if (found == 0) results.add(new Header("Contacts"));
                results.add(person);
                if (++found == 6) break;
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void addRecent(Set<String> hidden, Set<String> essential) {
        if (!prefs.getBoolean("showRecent", true)) return;
        List<App> shown = new ArrayList<>();
        for (String key : recent.getString("apps", "").split("\n")) {
            App app = find(key);
            if (app != null && !hidden.contains(key) && (essential == null || essential.contains(key))) shown.add(app);
        }
        if (shown.isEmpty()) return;
        results.add(new Header("Recent"));
        results.addAll(shown.subList(0, Math.min(4, shown.size())));
        results.add(new Header("All apps"));
    }

    private void remember(App app) {
        if (!prefs.getBoolean("showRecent", true)) return;
        List<String> keys = new ArrayList<>(Arrays.asList(recent.getString("apps", "").split("\n")));
        keys.remove(app.key);
        keys.remove("");
        keys.add(0, app.key);
        recent.edit().putString("apps", TextUtils.join("\n", keys.subList(0, Math.min(8, keys.size())))).apply();
    }

    void forgetRecent() {
        recent.edit().clear().apply();
    }

    private void openResult(Object result, View from) {
        if (result instanceof App) {
            launch((App) result, from);
        } else if (result instanceof ContactsPage.Person) {
            contacts.showActions((ContactsPage.Person) result);
        } else if (result instanceof Sum) {
            ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("Answer", ((Sum) result).answer));
            if (Build.VERSION.SDK_INT < 33) toast("Copied"); // newer versions say so themselves
        }
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return results.get(i) instanceof Header ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return !(results.get(i) instanceof Header); }

        @Override
        public View getView(int i, View recycled, ViewGroup parent) {
            Object item = results.get(i);
            if (item instanceof Header) {
                TextView header = (TextView) recycled;
                if (header == null) {
                    header = ui.text("", 14, ui.dim);
                    header.setPadding(0, ui.dp(16), 0, ui.dp(4));
                }
                header.setText(((Header) item).text);
                return header;
            }
            LinearLayout line = (LinearLayout) recycled;
            if (line == null) {
                line = ui.bar();
                line.setMinimumHeight(ui.dp(52));
                LinearLayout.LayoutParams size = ui.size(36, 36);
                size.setMarginEnd(ui.dp(16));
                line.addView(new ImageView(HomeActivity.this), size);
                line.addView(ui.text("", 21, ui.text), Ui.weight(1));
            }
            ImageView image = (ImageView) line.getChildAt(0);
            String name;
            if (item instanceof App) {
                name = ((App) item).name;
                image.setImageTintList(null);
                image.setPadding(0, 0, 0, 0);
                image.setImageBitmap(((App) item).listIcon);
                image.setVisibility(prefs.getBoolean("listIcons", false) ? View.VISIBLE : View.GONE);
            } else {
                boolean person = item instanceof ContactsPage.Person;
                name = person ? ((ContactsPage.Person) item).name : "= " + ((Sum) item).answer;
                image.setImageResource(person ? R.drawable.line_contacts : R.drawable.line_calculator);
                image.setImageTintList(ColorStateList.valueOf(ui.text));
                image.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
                image.setVisibility(View.VISIBLE);
            }
            ((TextView) line.getChildAt(1)).setText(name);
            return line;
        }
    }

    // ---------------------------------------------------------------- gestures

    static final String[] GESTURES = {"up", "down", "left", "right", "double"};
    static final String[] ACTIONS = {"none", "apps", "search", "notifications", "contacts", "focus", "settings"};
    static final String[] ACTION_NAMES = {"Nothing", "All apps", "Search", "Notifications", "Favourite contacts",
            "Focus mode", "Launcher settings"};

    /** One of ACTIONS, or "app:" and an app's key. */
    String gesture(String which) {
        String fallback = which.equals("up") ? "apps" : which.equals("down") ? "notifications" : "none";
        if (which.equals("left") || which.equals("right")) {
            // Shortcuts chosen in older versions.
            String app = prefs.getString(which.equals("left") ? "swipeLeft" : "swipeRight", "");
            fallback = !app.isEmpty() ? "app:" + app : which.equals("right") ? "contacts" : "none";
        }
        String action = prefs.getString("gesture:" + which, fallback);
        return action.equals("contacts") && !contactsOn() ? "none" : action;
    }

    private void act(String action) {
        switch (action) {
            case "none": break;
            case "apps": showDrawer(prefs.getBoolean("keyboard", true), false); break;
            case "search": showDrawer(true, false); break;
            case "notifications": openNotifications(); break;
            case "contacts": showContacts(); break;
            case "focus": toggleFocus(); break;
            case "settings": showSettings(""); break;
            default:
                App app = find(action.substring(4));
                if (app != null) launch(app, null);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        int type = event.getActionMasked();
        if (type == MotionEvent.ACTION_DOWN) {
            swallowTouches = dragging = false;
            downX = event.getX();
            downY = event.getY();
            listWasAtTop = !list.canScrollVertically(-1);
        }
        if (dragging) {
            drag(event, type);
            return true;
        }
        if (swallowTouches) return true;
        if (type == MotionEvent.ACTION_MOVE && startsDrag(event)) {
            dragging = true;
            contacts.shown();
            favouritesView.animate().cancel();
            contacts.grid.animate().cancel();
            favouritesView.setVisibility(View.VISIBLE);
            contacts.grid.setVisibility(View.VISIBLE);
            cancelTouch(event);
            drag(event, type);
            return true;
        }
        gestures.onTouchEvent(event);
        if (swallowTouches) {
            cancelTouch(event);
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    /** This became a swipe: whatever was under the finger must not also be tapped or held. */
    private void cancelTouch(MotionEvent event) {
        MotionEvent cancel = MotionEvent.obtain(event);
        cancel.setAction(MotionEvent.ACTION_CANCEL);
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    /** Swiping between the two pages follows the finger, whichever way it goes. */
    private boolean startsDrag(MotionEvent event) {
        float x = event.getX() - downX, y = event.getY() - downY;
        if (screen != HOME || !contactsOn()) return false;
        if (Math.abs(x) < ui.dp(16) || Math.abs(x) < 1.5f * Math.abs(y)) return false;
        if (onContacts) return x * side > 0; // back towards the apps
        if (!gesture(x > 0 ? "right" : "left").equals("contacts")) return false;
        placeContacts(x > 0 ? -1 : 1);
        return true;
    }

    private void drag(MotionEvent event, int type) {
        float width = root.getWidth();
        int way = onContacts ? side : -side; // the direction that turns the page
        float moved = Math.max(0, Math.min(width, (event.getX() - downX) * way));
        boolean ended = type == MotionEvent.ACTION_UP || type == MotionEvent.ACTION_CANCEL;
        if (!ended) {
            float shown = onContacts ? 1 - moved / width : moved / width;
            favouritesView.setTranslationX(-side * shown * width);
            contacts.grid.setTranslationX(side * (1 - shown) * width);
            return;
        }
        dragging = false;
        long time = Math.max(1, event.getEventTime() - event.getDownTime());
        boolean quick = moved / time * 1000 > ui.dp(500);
        boolean turn = type == MotionEvent.ACTION_UP && (moved > width * 0.35f || quick && moved > ui.dp(32));
        turnPage(turn != onContacts);
    }

    private class Swipes extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onScroll(MotionEvent start, MotionEvent now, float stepX, float stepY) {
            if (start == null || swallowTouches || screen == SETTINGS) return false;
            float x = now.getX() - start.getX();
            float y = now.getY() - start.getY();
            boolean sideways = Math.abs(x) > Math.abs(y);
            if (screen == DRAWER) {
                if (!sideways && listWasAtTop && y > ui.dp(80)) {
                    swallowTouches = true;
                    showHome();
                }
                return swallowTouches;
            }
            if (Math.abs(sideways ? x : y) < ui.dp(sideways ? 64 : 32)) return false;
            String action = gesture(sideways ? (x < 0 ? "left" : "right") : y < 0 ? "up" : "down");
            if (action.equals("none") || sideways && (onContacts || action.equals("contacts"))) return false;
            swallowTouches = true;
            act(action);
            return true;
        }

        @Override
        public boolean onDoubleTap(MotionEvent event) {
            if (screen == HOME) act(gesture("double"));
            return false;
        }
    }

    /** Android has no public call for this; if a phone blocks it, the swipe does nothing. */
    void openNotifications() {
        try {
            Object statusBar = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager")
                    .getMethod("expandNotificationsPanel").invoke(statusBar);
        } catch (Exception ignored) {
        }
    }

    // ---------------------------------------------------------------- opening apps

    boolean isLauncher(App app) {
        return app.component.getPackageName().equals(getPackageName());
    }

    void launch(App app, View from) {
        if (isLauncher(app)) {
            showSettings("");
            return;
        }
        int limit = prefs.getInt("limit:" + app.pack(), 0);
        if (limit == 0 || !prefs.getBoolean("usage", false) || !Usage.allowed(this)) {
            start(app, from);
            return;
        }
        new Thread(() -> {
            Usage.AppTime used = Usage.read(this).today.get(app.pack());
            runOnUiThread(() -> {
                if (used == null || used.millis < limit * 60_000L) {
                    start(app, from);
                    return;
                }
                dialog("Daily limit reached")
                        .setMessage("You've used " + app.name + " for " + Usage.format(used.millis)
                                + " today. Your limit is " + Usage.format(limit * 60_000L) + ".")
                        .setPositiveButton("Not now", null)
                        .setNegativeButton("Open anyway", (d, w) -> start(app, from))
                        .show();
            });
        }).start();
    }

    /** Opens an app, growing out of whatever was touched when there is something. */
    private void start(App app, View from) {
        try {
            Bundle options = from == null || ui.motionLevel() == 0 ? null : ActivityOptions.makeClipRevealAnimation(
                    from, 0, 0, from.getWidth(), from.getHeight()).toBundle();
            launcherApps.startMainActivity(app.component, user, null, options);
            remember(app);
        } catch (RuntimeException e) {
            toast("Can't open " + app.name);
        }
    }

    void open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            toast("No app can do that");
        }
    }

    Uri packageUri(App app) {
        return Uri.fromParts("package", app.component.getPackageName(), null);
    }

    // ---------------------------------------------------------------- helpers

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

    AlertDialog.Builder dialog(String title) {
        return new AlertDialog.Builder(this, ui.light() ? R.style.DialogLight : R.style.DialogDark)
                .setTitle(title);
    }

    interface TextResult { void accept(String text); }

    void askForText(String title, String current, String hint, TextResult result) {
        AlertDialog.Builder builder = dialog(title);
        EditText input = new EditText(builder.getContext());
        input.setText(current);
        input.setHint(hint);
        input.setSingleLine(true);
        input.selectAll();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        box.addView(input);
        builder.setView(box)
                .setPositiveButton("Save", (d, w) -> result.accept(input.getText().toString().trim()))
                .setNegativeButton("Cancel", null)
                .show();
    }

    InputMethodManager keyboard() {
        return (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
