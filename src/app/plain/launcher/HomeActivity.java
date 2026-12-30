package app.plain.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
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

/** The whole launcher: a home screen of text, and a searchable list of every app. */
public class HomeActivity extends Activity {

    private static final int MAX_FAVOURITES = 7;
    private static final int WHITE = Color.WHITE;
    private static final int GREY = 0xFF8A8A8A;
    private static final int[] TEXT_SIZES = {20, 25, 30};

    private static class App {
        final ComponentName component;
        final String key;
        final String originalName;
        String name;

        App(LauncherActivityInfo info) {
            component = info.getComponentName();
            key = component.flattenToString();
            originalName = String.valueOf(info.getLabel());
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

    private LinearLayout home;
    private LinearLayout favouritesView;
    private LinearLayout drawer;
    private EditText search;
    private ListView list;
    private AppAdapter adapter;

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

        FrameLayout root = new FrameLayout(this);
        buildHome(root);
        buildDrawer(root);
        setContentView(root);
        applyInsets(root);

        gestures = new GestureDetector(this, new Swipes());
        launcherApps.registerCallback(packageCallback);
        loadApps();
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
        closeDrawer();
    }

    @Override
    protected void onStop() {
        super.onStop();
        closeDrawer();
    }

    /** Back closes the app list; on the home screen it does nothing. */
    @Override
    public void onBackPressed() {
        closeDrawer();
    }

    // ---------------------------------------------------------------- layout

    private void buildHome(FrameLayout root) {
        home = new LinearLayout(this);
        home.setOrientation(LinearLayout.VERTICAL);
        home.setPadding(dp(32), dp(48), dp(32), dp(40));
        home.setOnLongClickListener(v -> {
            showOptions();
            return true;
        });

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextSize(64);
        clock.setTextColor(WHITE);
        clock.setTypeface(Typeface.create("sans-serif-thin", Typeface.NORMAL));
        clock.setIncludeFontPadding(false);
        clock.setOnClickListener(v -> open(new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        home.addView(clock, wrap());

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE, d MMMM");
        date.setFormat24Hour("EEEE, d MMMM");
        date.setTextSize(16);
        date.setTextColor(GREY);
        date.setPadding(dp(2), dp(8), 0, dp(8));
        date.setOnClickListener(v -> open(Intent.makeMainSelectorActivity(
                Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR)));
        home.addView(date, wrap());

        View spacer = new View(this);
        home.addView(spacer, new LinearLayout.LayoutParams(0, 0, 1));

        favouritesView = new LinearLayout(this);
        favouritesView.setOrientation(LinearLayout.VERTICAL);
        home.addView(favouritesView, wrap());

        root.addView(home, fill());
    }

    private void buildDrawer(FrameLayout root) {
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setPadding(dp(32), dp(24), dp(32), 0);
        drawer.setBackgroundColor(Color.BLACK);
        drawer.setClickable(true);
        drawer.setVisibility(View.GONE);

        search = new EditText(this);
        search.setHint("Search");
        search.setHintTextColor(GREY);
        search.setTextColor(WHITE);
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
        drawer.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        adapter = new AppAdapter();
        list = new ListView(this);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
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
    private void applyInsets(View root) {
        // Otherwise Android tints the button bar grey.
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
        } else {
            root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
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
                if (!info.getComponentName().getPackageName().equals(getPackageName())) {
                    loaded.add(new App(info));
                }
            }
            runOnUiThread(() -> {
                if (id != loadId || isDestroyed()) return;
                apps = loaded;
                refresh();
            });
        }).start();
    }

    /** Re-applies saved names, then redraws both screens. */
    private void refresh() {
        for (App app : apps) app.name = prefs.getString("name:" + app.key, app.originalName);
        Collator collator = Collator.getInstance();
        Collections.sort(apps, (a, b) -> collator.compare(a.name, b.name));
        showFavourites();
        filter();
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
    }

    /** Favourites that are installed right now. Others stay saved in case they come back. */
    private List<App> visibleFavourites() {
        List<App> out = new ArrayList<>();
        for (String key : favourites()) {
            App app = find(key);
            if (app != null) out.add(app);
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
    }

    // ---------------------------------------------------------------- home screen

    private void showFavourites() {
        favouritesView.removeAllViews();
        List<App> favourites = visibleFavourites();
        for (App app : favourites) {
            TextView row = row(app.name);
            row.setOnClickListener(v -> launch(app));
            row.setOnLongClickListener(v -> {
                showAppMenu(app);
                return true;
            });
            favouritesView.addView(row, wrap());
        }
        if (favourites.isEmpty()) {
            TextView hint = row("Swipe up for your apps.\nHold one to add it here.\nHold empty space for options.");
            hint.setTextSize(16);
            hint.setSingleLine(false);
            hint.setTextColor(GREY);
            favouritesView.addView(hint, wrap());
        }
    }

    private void showOptions() {
        String[] items = {"Set as default launcher", "Text size", "Hidden apps", "Phone settings"};
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            switch (which) {
                case 0: open(new Intent(Settings.ACTION_HOME_SETTINGS)); break;
                case 1: showTextSizes(); break;
                case 2: showHiddenApps(); break;
                default: open(new Intent(Settings.ACTION_SETTINGS)); break;
            }
        }).show();
    }

    private void showTextSizes() {
        new AlertDialog.Builder(this)
                .setTitle("Text size")
                .setSingleChoiceItems(new String[]{"Small", "Medium", "Large"}, sizeIndex(), (d, which) -> {
                    prefs.edit().putInt("size", which).apply();
                    search.setTextSize(textSize());
                    refresh();
                    d.dismiss();
                }).show();
    }

    private void showHiddenApps() {
        Set<String> keys = hidden();
        List<App> hiddenApps = new ArrayList<>();
        for (App app : apps) if (keys.contains(app.key)) hiddenApps.add(app);
        if (hiddenApps.isEmpty()) {
            toast("No hidden apps");
            return;
        }
        String[] names = new String[hiddenApps.size()];
        for (int i = 0; i < names.length; i++) names[i] = hiddenApps.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Tap to unhide")
                .setItems(names, (d, which) -> setHidden(hiddenApps.get(which), false))
                .show();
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
                labels.add("Move up");
                actions.add(() -> swap(app, visible.get(position - 1)));
            }
            if (position < visible.size() - 1) {
                labels.add("Move down");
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
                keys.add(app.key);
                saveFavourites(keys);
                toast("Added to home");
            });
        }
        labels.add("Rename");
        actions.add(() -> rename(app));
        boolean isHidden = hidden().contains(app.key);
        labels.add(isHidden ? "Unhide" : "Hide from list");
        actions.add(() -> setHidden(app, !isHidden));
        labels.add("App info");
        actions.add(() -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(app))));
        labels.add("Uninstall");
        actions.add(() -> open(new Intent(Intent.ACTION_DELETE, packageUri(app))));

        new AlertDialog.Builder(this)
                .setTitle(app.name)
                .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .show();
    }

    private void swap(App a, App b) {
        List<String> keys = favourites();
        Collections.swap(keys, keys.indexOf(a.key), keys.indexOf(b.key));
        saveFavourites(keys);
    }

    private void rename(App app) {
        EditText input = new EditText(this);
        input.setText(app.name);
        input.setHint(app.originalName);
        input.setSingleLine(true);
        input.selectAll();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        new AlertDialog.Builder(this)
                .setTitle("Rename")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    SharedPreferences.Editor edit = prefs.edit();
                    // An empty name restores the original one.
                    if (name.isEmpty()) edit.remove("name:" + app.key);
                    else edit.putString("name:" + app.key, name);
                    edit.apply();
                    refresh();
                })
                .setNegativeButton("Cancel", null)
                .show();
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

    private boolean drawerOpen() {
        return drawer.getVisibility() == View.VISIBLE;
    }

    private void openDrawer() {
        search.setText("");
        home.setVisibility(View.INVISIBLE);
        drawer.setVisibility(View.VISIBLE);
        search.requestFocus();
        search.post(() -> keyboard().showSoftInput(search, 0));
    }

    private void closeDrawer() {
        if (!drawerOpen()) return;
        keyboard().hideSoftInputFromWindow(search.getWindowToken(), 0);
        drawer.setVisibility(View.GONE);
        home.setVisibility(View.VISIBLE);
    }

    private class AppAdapter extends BaseAdapter {
        @Override public int getCount() { return results.size(); }
        @Override public Object getItem(int i) { return results.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View recycled, ViewGroup parent) {
            TextView view = recycled != null ? (TextView) recycled : row("");
            view.setText(results.get(i).name);
            view.setTextSize(textSize());
            return view;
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
            if (start == null || swallowTouches) return false;
            float x = now.getX() - start.getX();
            float y = now.getY() - start.getY();
            if (Math.abs(y) < Math.abs(x)) return false;

            if (drawerOpen()) {
                if (listWasAtTop && y > dp(80)) {
                    swallowTouches = true;
                    closeDrawer();
                }
            } else if (y < -dp(32)) {
                swallowTouches = true;
                openDrawer();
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

    private void launch(App app) {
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

    private TextView row(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(textSize());
        view.setTextColor(WHITE);
        view.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(0, dp(10), 0, dp(10));
        return view;
    }

    private int sizeIndex() {
        return Math.max(0, Math.min(TEXT_SIZES.length - 1, prefs.getInt("size", 1)));
    }

    private int textSize() {
        return TEXT_SIZES[sizeIndex()];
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

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
