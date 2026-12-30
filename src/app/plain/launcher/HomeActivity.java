package app.plain.launcher;

import android.app.Activity;
import android.app.AlertDialog;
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
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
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
import android.view.ContextThemeWrapper;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The whole launcher: a home screen, a searchable list of every app, and settings. */
public class HomeActivity extends Activity {

    private static final int MAX_FAVOURITES = 6;
    private static final int GRID_COLUMNS = 3;

    // Choices offered in settings. The saved value is the position in the list.
    private static final String[] THEMES = {"Black", "Dark grey", "White", "Wallpaper"};
    private static final int WHITE_THEME = 2, WALLPAPER_THEME = 3;
    private static final String[] LAYOUTS = {"Icon grid", "Icon row", "Text"};
    private static final int GRID = 0, ROW = 1;
    private static final String[] ICON_STYLES = {"Colour", "Greyscale"};
    private static final String[] SIZES = {"Small", "Medium", "Large"};
    private static final int[] TEXT_SIZES = {20, 25, 30};
    private static final int[] ICON_SIZES = {44, 54, 64};
    private static final int[] CLOCK_SIZES = {48, 64, 84};
    private static final String[] CLOCK_STYLES = {"Thin", "Regular", "Bold", "Hidden"};
    private static final int CLOCK_HIDDEN = 3;
    private static final String[] HOURS = {"Same as phone", "12-hour", "24-hour"};
    private static final String[] ALIGNMENTS = {"Left", "Centre"};

    private static class App {
        final LauncherActivityInfo info;
        final ComponentName component;
        final String key;
        final String originalName;
        String name;
        volatile Bitmap icon;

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
    private String battery = "";

    private int textColour, dimColour, homeColour, panelColour;

    private FrameLayout root;
    private LinearLayout home;
    private LinearLayout favouritesView;
    private TextView batteryView;
    private LinearLayout drawer;
    private EditText search;
    private ListView list;
    private AppAdapter adapter;
    private ScrollView settings;
    private LinearLayout settingsRows;

    private GestureDetector gestures;
    private boolean swallowTouches;
    private boolean listWasAtTop;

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

        gestures = new GestureDetector(this, new Swipes());
        launcherApps.registerCallback(packageCallback);
        loadApps();
    }

    @Override
    protected void onStart() {
        super.onStart();
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    @Override
    protected void onStop() {
        super.onStop();
        unregisterReceiver(batteryReceiver);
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
        showHome();
    }

    /** Back returns to the home screen; on the home screen it does nothing. */
    @Override
    public void onBackPressed() {
        showHome();
    }

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0);
            int scale = Math.max(1, intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            boolean charging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            battery = level * 100 / scale + "%" + (charging ? " charging" : "");
            batteryView.setText(battery);
        }
    };

    // ---------------------------------------------------------------- saved settings

    private int choice(String key, int fallback, String[] options) {
        return Math.max(0, Math.min(options.length - 1, prefs.getInt(key, fallback)));
    }

    private int theme() { return choice("theme", 0, THEMES); }
    private int layout() { return choice("layout", GRID, LAYOUTS); }
    private int clockStyle() { return choice("clockStyle", 0, CLOCK_STYLES); }
    private int textSize() { return TEXT_SIZES[choice("size", 1, SIZES)]; }
    private boolean light() { return theme() == WHITE_THEME; }
    private boolean centred() { return choice("align", 0, ALIGNMENTS) == 1; }

    // ---------------------------------------------------------------- screens

    /** Builds every screen from the saved settings. Called again whenever one changes. */
    @SuppressWarnings("deprecation")
    private void rebuild() {
        boolean settingsOpen = settings != null && settings.getVisibility() == View.VISIBLE;
        int scroll = settingsOpen ? settings.getScrollY() : 0;

        boolean wallpaper = theme() == WALLPAPER_THEME;
        textColour = light() ? Color.BLACK : Color.WHITE;
        dimColour = light() ? 0xFF666666 : wallpaper ? 0xFFDDDDDD : 0xFF9A9A9A;
        int solid = light() ? Color.WHITE : theme() == 1 ? 0xFF1C1C1E : Color.BLACK;
        homeColour = wallpaper ? 0x55000000 : solid;
        panelColour = wallpaper ? 0xE6000000 : solid;

        if (wallpaper) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
        // An opaque window is never cleared between frames, so old screens would show through.
        getWindow().setFormat(wallpaper ? PixelFormat.TRANSLUCENT : PixelFormat.OPAQUE);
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
        refresh();
        show(settingsOpen ? settings : home);
        if (settingsOpen) settings.post(() -> settings.scrollTo(0, scroll));
    }

    private void show(View screen) {
        home.setVisibility(screen == home ? View.VISIBLE : View.INVISIBLE);
        drawer.setVisibility(screen == drawer ? View.VISIBLE : View.GONE);
        settings.setVisibility(screen == settings ? View.VISIBLE : View.GONE);
        root.setBackgroundColor(screen == home ? homeColour : panelColour);
    }

    private void showHome() {
        if (drawerOpen()) keyboard().hideSoftInputFromWindow(search.getWindowToken(), 0);
        show(home);
    }

    private void showDrawer() {
        search.setText("");
        show(drawer);
        if (prefs.getBoolean("keyboard", true)) {
            search.requestFocus();
            search.post(() -> keyboard().showSoftInput(search, 0));
        } else {
            list.requestFocus();
        }
    }

    private void showSettings() {
        if (drawerOpen()) keyboard().hideSoftInputFromWindow(search.getWindowToken(), 0);
        fillSettings();
        settings.scrollTo(0, 0);
        show(settings);
    }

    private boolean drawerOpen() {
        return drawer.getVisibility() == View.VISIBLE;
    }

    private void buildHome() {
        home = column();
        home.setPadding(dp(32), dp(48), dp(32), dp(40));
        home.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        home.setOnLongClickListener(v -> {
            showSettings();
            return true;
        });

        if (clockStyle() != CLOCK_HIDDEN) {
            int hours = choice("hours", 0, HOURS);
            String[] fonts = {"sans-serif-thin", "sans-serif", "sans-serif"};
            TextClock clock = new TextClock(this);
            clock.setFormat12Hour(hours == 2 ? "HH:mm" : "h:mm");
            clock.setFormat24Hour(hours == 1 ? "h:mm" : "HH:mm");
            clock.setTextSize(CLOCK_SIZES[choice("clockSize", 1, SIZES)]);
            clock.setTextColor(textColour);
            clock.setTypeface(Typeface.create(fonts[clockStyle()],
                    clockStyle() == 2 ? Typeface.BOLD : Typeface.NORMAL));
            clock.setIncludeFontPadding(false);
            clock.setOnClickListener(v -> open(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
            home.addView(clock, wrap());
        }
        if (prefs.getBoolean("date", true)) {
            TextClock date = new TextClock(this);
            date.setFormat12Hour("EEEE, d MMMM");
            date.setFormat24Hour("EEEE, d MMMM");
            styleSmall(date);
            date.setOnClickListener(v -> open(Intent.makeMainSelectorActivity(
                    Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
            home.addView(date, wrap());
        }
        batteryView = new TextView(this);
        styleSmall(batteryView);
        batteryView.setText(battery);
        batteryView.setVisibility(prefs.getBoolean("battery", true) ? View.VISIBLE : View.GONE);
        batteryView.setOnClickListener(v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
        home.addView(batteryView, wrap());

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

        home.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
        favouritesView = column();
        favouritesView.setGravity(centred() ? Gravity.CENTER_HORIZONTAL : Gravity.START);
        home.addView(favouritesView, matchWidth());
        root.addView(home, fill());
    }

    private void styleSmall(TextView view) {
        view.setTextSize(16);
        view.setTextColor(dimColour);
        view.setPadding(dp(2), dp(8), dp(2), 0);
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
            if (!results.isEmpty()) launch(results.get(0));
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
        list.setOnItemClickListener((parent, v, position, id) -> launch(results.get(position)));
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
        root.setOnApplyWindowInsetsListener((v, insets) -> {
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
        settingsRows.removeAllViews();
        TextView title = row("Launcher settings");
        title.setTextSize(30);
        settingsRows.addView(title, matchWidth());

        heading("Home screen");
        setting("Home apps", visibleFavourites().size() + " of " + MAX_FAVOURITES, this::chooseHomeApps);
        choiceSetting("Show apps as", "layout", GRID, LAYOUTS);
        if (layout() == GRID) switchSetting("App names under icons", "names", false);
        if (layout() == GRID || layout() == ROW) {
            choiceSetting("Icon style", "iconStyle", 0, ICON_STYLES);
            choiceSetting("Icon size", "iconSize", 1, SIZES);
        }
        choiceSetting("Alignment", "align", 0, ALIGNMENTS);
        String note = prefs.getString("note", "");
        setting("Note", note.isEmpty() ? "None" : note, this::editNote);

        heading("Clock");
        choiceSetting("Clock style", "clockStyle", 0, CLOCK_STYLES);
        if (clockStyle() != CLOCK_HIDDEN) {
            choiceSetting("Clock size", "clockSize", 1, SIZES);
            choiceSetting("Time format", "hours", 0, HOURS);
        }
        switchSetting("Date", "date", true);
        switchSetting("Battery level", "battery", true);

        heading("Look");
        choiceSetting("Theme", "theme", 0, THEMES);
        choiceSetting("Text size", "size", 1, SIZES);

        heading("App list");
        switchSetting("Icons in the list", "listIcons", false);
        switchSetting("Open keyboard straight away", "keyboard", true);
        setting("Hidden apps", String.valueOf(hidden().size()), this::showHiddenApps);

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

    // ---------------------------------------------------------------- app data

    private final LauncherApps.Callback packageCallback = new LauncherApps.Callback() {
        @Override public void onPackageAdded(String p, UserHandle u) { loadApps(); }
        @Override public void onPackageRemoved(String p, UserHandle u) { loadApps(); }
        @Override public void onPackageChanged(String p, UserHandle u) { loadApps(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean r) { loadApps(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean r) { loadApps(); }
    };

    /** Reading labels is slow on phones with many apps, so do it off the main thread. */
    private void loadApps() {
        final int id = ++loadId;
        new Thread(() -> {
            List<App> loaded = new ArrayList<>();
            for (LauncherActivityInfo info : launcherApps.getActivityList(null, user)) {
                loaded.add(new App(info, getPackageName()));
            }
            runOnUiThread(() -> {
                if (id != loadId || isDestroyed()) return;
                apps = loaded;
                if (!prefs.contains("favourites")) addStarterApps();
                refresh();
            });
        }).start();
    }

    /** Re-applies saved names, then redraws every screen's contents. */
    private void refresh() {
        for (App app : apps) app.name = prefs.getString("name:" + app.key, app.originalName);
        Collator collator = Collator.getInstance();
        Collections.sort(apps, (a, b) -> collator.compare(a.name, b.name));
        showFavourites();
        filter();
        fillSettings();
        loadListIcons();
    }

    /** First run: fill the home screen with the usual six, where the phone has them. */
    private void addStarterApps() {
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
        fillSettings();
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
        fillSettings();
    }

    // ---------------------------------------------------------------- icons

    /** Kept as small bitmaps: the original icon drawables use several times the memory. */
    private Bitmap icon(App app) {
        Bitmap icon = app.icon;
        if (icon == null) {
            int size = dp(ICON_SIZES[ICON_SIZES.length - 1]);
            icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Drawable drawable = app.info.getIcon(0);
            if (drawable == null) drawable = getPackageManager().getDefaultActivityIcon();
            drawable.setBounds(0, 0, size, size);
            drawable.draw(new Canvas(icon));
            app.icon = icon;
        }
        return icon;
    }

    private void loadListIcons() {
        if (!prefs.getBoolean("listIcons", false)) return;
        List<App> all = new ArrayList<>(apps);
        new Thread(() -> {
            for (App app : all) icon(app);
            runOnUiThread(() -> adapter.notifyDataSetChanged());
        }).start();
    }

    private void styleIcon(ImageView view) {
        if (choice("iconStyle", 0, ICON_STYLES) == 1) {
            ColorMatrix grey = new ColorMatrix();
            grey.setSaturation(0);
            view.setColorFilter(new ColorMatrixColorFilter(grey));
        }
    }

    // ---------------------------------------------------------------- home apps

    private void showFavourites() {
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
                makeAppButton(view, app);
                favouritesView.addView(view, wrap());
            }
        }
    }

    private View iconCell(App app) {
        LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(0, dp(12), 0, dp(12));
        cell.setContentDescription(app.name);

        ImageView image = new ImageView(this);
        image.setImageBitmap(icon(app));
        styleIcon(image);
        int size = ICON_SIZES[choice("iconSize", 1, SIZES)];
        if (layout() == ROW) size = size * 3 / 4; // six have to fit across the screen
        cell.addView(image, new LinearLayout.LayoutParams(dp(size), dp(size)));

        if (layout() == GRID && prefs.getBoolean("names", false)) {
            TextView name = row(app.name);
            name.setTextSize(13);
            name.setPadding(dp(4), dp(8), dp(4), 0);
            cell.addView(name, wrap());
        }
        makeAppButton(cell, app);
        return cell;
    }

    private void makeAppButton(View view, App app) {
        view.setOnClickListener(v -> launch(app));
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
            refresh();
        }));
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
                styleIcon(image);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(36), dp(36));
                params.setMarginEnd(dp(16));
                line.addView(image, params);
                line.addView(row(""), wrap());
                image.setVisibility(prefs.getBoolean("listIcons", false) ? View.VISIBLE : View.GONE);
            }
            App app = results.get(i);
            ((ImageView) line.getChildAt(0)).setImageBitmap(app.icon);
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
                    launch(app);
                }
            } else if (y < -dp(32)) {
                swallowTouches = true;
                showDrawer();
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

    private void launch(App app) {
        if (isLauncher(app)) {
            showSettings();
            return;
        }
        try {
            launcherApps.startMainActivity(app.component, user, null, null);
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
