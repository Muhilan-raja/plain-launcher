package app.plain.launcher;

import android.app.DatePickerDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The settings home and all of its pages. Only the page being looked at exists. */
class SettingsScreen {

    private static final String[] PAGES = {"layout", "apps", "gestures", "search", "wellbeing", "focus",
            "notes", "themes", "advanced", "about"};

    private final HomeActivity a;
    LinearLayout view;
    private FrameLayout content;
    private ScrollView scroll;
    private LinearLayout body;
    private LinearLayout group;
    private Preview preview;
    private String page = "";
    private Usage usage;

    /** While set, rows are listed here for "search settings" instead of being shown. */
    private List<String[]> index;
    private String indexPage;

    SettingsScreen(HomeActivity activity) {
        a = activity;
    }

    void build() {
        view = a.ui.column();
        view.setClickable(true);
        content = new FrameLayout(a);
        view.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        if (a.screen == HomeActivity.SETTINGS) {
            int y = scroll == null ? 0 : scroll.getScrollY();
            show(y);
        }
    }

    String page() { return page; }

    void open(String which) {
        page = which;
        show(0);
    }

    /** @return false when there is nothing left to go back to */
    boolean back() {
        if (page.isEmpty()) return false;
        page = page.equals("usage") || page.equals("focus") || page.equals("limits") ? "wellbeing" : "";
        show(0);
        a.ui.enter(content, -a.ui.dp(48), 0);
        return true;
    }

    private void go(String which) {
        page = which;
        show(0);
        a.ui.enter(content, a.ui.dp(48), 0);
    }

    /** Fills the page in again after something on it changed, keeping its place. */
    void refresh() {
        if (a.screen != HomeActivity.SETTINGS || page.equals("find") || page.equals("apps") || page.equals("usage")) return;
        show(scroll == null ? 0 : scroll.getScrollY());
    }

    void homeRedrawn() {
        if (preview != null) preview.invalidate();
    }

    private void show(int y) {
        content.removeAllViews();
        preview = null;
        group = null;
        if (page.equals("apps")) {
            content.addView(appList());
            return;
        }
        scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        body = a.ui.column();
        body.setPadding(a.ui.dp(14), a.ui.dp(8), a.ui.dp(14), a.ui.dp(32));
        scroll.addView(body);
        content.addView(scroll);
        fill(page);
        if (y > 0) scroll.post(() -> scroll.scrollTo(0, y));
    }

    private void fill(String which) {
        switch (which) {
            case "layout": layoutPage(); break;
            case "gestures": gesturesPage(); break;
            case "search": searchPage(); break;
            case "wellbeing": wellbeingPage(); break;
            case "usage": usagePage(); break;
            case "limits": limitsPage(); break;
            case "focus": focusPage(); break;
            case "notes": notesPage(); break;
            case "themes": themesPage(); break;
            case "advanced": advancedPage(); break;
            case "about": aboutPage(); break;
            case "find": findPage(); break;
            case "apps": appsRows(null); break;
            default: homePage();
        }
    }

    // ---------------------------------------------------------------- building blocks

    private ImageView button(int icon, String label, Runnable action) {
        ImageView view = a.ui.icon(icon, a.ui.text);
        view.setPadding(a.ui.dp(12), a.ui.dp(12), a.ui.dp(12), a.ui.dp(12));
        view.setBackground(a.ui.pressable(Color.TRANSPARENT, 24));
        view.setContentDescription(label);
        view.setOnClickListener(v -> action.run());
        view.setLayoutParams(a.ui.size(48, 48));
        return view;
    }

    private void title(String title) {
        if (index == null) body.addView(titleBar(title));
    }

    private View titleBar(String title) {
        LinearLayout column = a.ui.column();
        column.addView(button(R.drawable.line_back, "Back", a::onBackPressed));
        TextView big = a.ui.text(title, 30, a.ui.text);
        big.setPadding(a.ui.dp(8), a.ui.dp(4), 0, a.ui.dp(16));
        column.addView(big);
        return column;
    }

    private void heading(String text) {
        group = null;
        if (index != null) return;
        TextView view = a.ui.text(text.toUpperCase(Locale.getDefault()), 13, a.ui.dim);
        view.setLetterSpacing(0.05f);
        view.setPadding(a.ui.dp(8), a.ui.dp(18), 0, a.ui.dp(10));
        body.addView(view);
    }

    private void paragraph(String text) {
        if (index != null) return;
        TextView view = a.ui.text(text, 15, a.ui.dim);
        view.setSingleLine(false);
        view.setLineSpacing(0, 1.2f);
        view.setPadding(a.ui.dp(8), a.ui.dp(4), a.ui.dp(8), a.ui.dp(12));
        body.addView(view);
    }

    /** Adds to the current card, with a thin line above everything but the first. */
    private void add(View row) {
        if (group == null) {
            group = a.ui.column();
            group.setBackground(a.ui.shape(a.ui.surface, Ui.RADIUS));
            body.addView(group, Ui.wide());
        } else {
            View line = a.ui.divider(false);
            ((LinearLayout.LayoutParams) line.getLayoutParams()).setMargins(a.ui.dp(20), 0, a.ui.dp(20), 0);
            group.addView(line);
        }
        group.addView(row, Ui.wide());
    }

    private boolean indexed(String title, String subtitle) {
        if (index == null) return false;
        index.add(new String[]{title, subtitle == null ? "" : subtitle, indexPage});
        return true;
    }

    private void row(int icon, String title, String subtitle, String value, Runnable action) {
        if (indexed(title, subtitle)) return;
        add(a.ui.row(icon, title, subtitle, value == null ? a.ui.chevron() : a.ui.value(value), action));
    }

    private void toggle(String title, String subtitle, boolean on, Ui.Change change) {
        if (indexed(title, subtitle)) return;
        Ui.Switch knob = new Ui.Switch(a.ui, on);
        boolean[] now = {on};
        LinearLayout row = a.ui.row(0, title, subtitle, knob, null);
        row.setBackground(a.ui.pressable(Color.TRANSPARENT, Ui.RADIUS));
        row.setContentDescription(title + ", " + (on ? "on" : "off"));
        row.setOnClickListener(v -> {
            now[0] = !now[0];
            knob.set(now[0]);
            a.ui.tick(v);
            v.setContentDescription(title + ", " + (now[0] ? "on" : "off"));
            // Let the switch finish sliding before anything heavier happens.
            v.postDelayed(() -> change.to(now[0] ? 1 : 0), a.ui.motionLevel() == 0 ? 0 : 170);
        });
        add(row);
    }

    /** A switch saved under a key. */
    private void toggle(String title, String subtitle, String key, boolean fallback, Runnable then) {
        toggle(title, subtitle, a.prefs.getBoolean(key, fallback), on -> {
            a.prefs.edit().putBoolean(key, on == 1).apply();
            then.run();
        });
    }

    private void choice(String title, String key, int fallback, String[] options, Runnable then) {
        int current = a.choice(key, fallback, options);
        row(0, title, null, options[current], () -> a.dialog(title)
                .setSingleChoiceItems(options, current, (d, which) -> {
                    d.dismiss();
                    a.prefs.edit().putInt(key, which).apply();
                    then.run();
                    refresh();
                }).show());
    }

    private void slider(String title, String key, int min, int max, int value) {
        if (indexed(title, null)) return;
        LinearLayout box = a.ui.column();
        box.setPadding(a.ui.dp(20), a.ui.dp(12), a.ui.dp(20), a.ui.dp(4));
        box.addView(a.ui.text(title, 17, a.ui.text));
        View bar = a.ui.slider(min, max, Math.max(min, Math.min(max, value)), now -> {
            a.prefs.edit().putInt(key, now).apply();
            a.homeChanged();
        });
        bar.setContentDescription(title);
        LinearLayout.LayoutParams params = Ui.wide();
        params.setMargins(-a.ui.dp(8), 0, -a.ui.dp(8), 0);
        box.addView(bar, params);
        add(box);
    }

    private EditText field(String hint) {
        EditText field = new EditText(new ContextThemeWrapper(a, a.ui.light() ? R.style.PlainLight : R.style.Plain));
        field.setHint(hint);
        field.setHintTextColor(a.ui.dim);
        field.setTextColor(a.ui.text);
        field.setTextSize(17);
        field.setTypeface(a.ui.font());
        field.setSingleLine(true);
        field.setBackground(a.ui.shape(a.ui.surface, 28));
        field.setPadding(a.ui.dp(22), 0, a.ui.dp(22), 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, a.ui.dp(54));
        params.bottomMargin = a.ui.dp(12);
        field.setLayoutParams(params);
        return field;
    }

    private interface Typed { void now(String text); }

    private static void onTyped(EditText field, Typed typed) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                typed.now(s.toString().trim().toLowerCase(Locale.getDefault()));
            }
        });
    }

    // ---------------------------------------------------------------- settings home

    private boolean isDefault() {
        ResolveInfo home = a.getPackageManager().resolveActivity(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return home != null && home.activityInfo.packageName.equals(a.getPackageName());
    }

    private void homePage() {
        Ui ui = a.ui;
        LinearLayout top = ui.bar();
        top.addView(button(R.drawable.line_back, "Back", a::onBackPressed));
        top.addView(new View(a), new LinearLayout.LayoutParams(0, 0, 1));
        top.addView(button(R.drawable.line_search, "Search settings", () -> go("find")));
        body.addView(top, Ui.wide());

        LinearLayout header = ui.bar();
        header.setPadding(ui.dp(24), ui.dp(4), ui.dp(8), ui.dp(24));
        LinearLayout.LayoutParams size = ui.size(76, 76);
        size.setMarginEnd(ui.dp(24));
        header.addView(ui.icon(R.drawable.line_house, ui.text), size);
        LinearLayout words = ui.column();
        words.addView(ui.text("Plain Launcher", 27, ui.text));
        words.addView(ui.text("Settings", 17, ui.text));
        TextView tagline = ui.text("Simple. Focused. Yours.", 14, ui.dim);
        tagline.setPadding(0, ui.dp(8), 0, 0);
        words.addView(tagline);
        header.addView(words, Ui.weight(1));
        body.addView(header, Ui.wide());

        boolean chosen = isDefault();
        row(R.drawable.line_sparkle, chosen ? "Default launcher" : "Set as default launcher",
                chosen ? "Plain opens when you go home" : "Go home with Plain", chosen ? "On" : "Off",
                () -> a.open(new Intent(Settings.ACTION_HOME_SETTINGS)));

        heading("Home screen");
        link(R.drawable.line_layout, "Layout & Appearance", "Clock, icons, spacing", "layout");
        link(R.drawable.line_apps, "App Management", "Add, hide, reorder apps", "apps");
        link(R.drawable.line_hand, "Gestures", "Swipe actions and shortcuts", "gestures");
        heading("Productivity");
        link(R.drawable.line_search, "Search", "Apps, contacts, calculator", "search");
        link(R.drawable.line_clock, "Digital Wellbeing", "Screen time, focus mode, limits", "wellbeing");
        link(R.drawable.line_notes, "Notes & Reminders", "Quick note, to-dos, reminders", "notes");
        heading("Customization");
        link(R.drawable.line_palette, "Themes", "AMOLED, dark grey, light", "themes");
        link(R.drawable.line_contrast, "Advanced Customization", "Fonts, animations, accessibility", "advanced");
        heading("About");
        link(R.drawable.line_info, "About Plain Launcher", "Version " + version(), "about");
    }

    private void link(int icon, String title, String subtitle, String to) {
        row(icon, title, subtitle, null, () -> go(to));
    }

    private void findPage() {
        title("Search settings");
        EditText field = field("Type a setting");
        body.addView(field);
        LinearLayout found = a.ui.column();
        body.addView(found, Ui.wide());

        List<String[]> all = new ArrayList<>();
        index = all;
        for (String each : PAGES) {
            indexPage = each;
            fill(each);
        }
        index = null;
        onTyped(field, query -> {
            found.removeAllViews();
            if (query.isEmpty()) return;
            LinearLayout before = body;
            body = found;
            group = null;
            for (String[] one : all) {
                if (!one[0].toLowerCase(Locale.getDefault()).contains(query)) continue;
                row(0, one[0], one[1], null, () -> {
                    a.keyboard().hideSoftInputFromWindow(field.getWindowToken(), 0);
                    go(one[2]);
                });
            }
            if (group == null) paragraph("Nothing found");
            body = before;
        });
        field.requestFocus();
        field.post(() -> a.keyboard().showSoftInput(field, 0));
    }

    // ---------------------------------------------------------------- layout

    /** The real home screen, drawn small. */
    private class Preview extends View {
        Preview() { super(a); }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int height = a.ui.dp(330);
            int width = a.home.getHeight() == 0 ? height / 2 : height * a.home.getWidth() / a.home.getHeight();
            setMeasuredDimension(width, height);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (a.home.getHeight() == 0 || a.home.isLayoutRequested()) {
                postInvalidateDelayed(30); // not measured again yet
                return;
            }
            Path edge = new Path();
            edge.addRoundRect(0, 0, getWidth(), getHeight(), a.ui.dp(18), a.ui.dp(18), Path.Direction.CW);
            canvas.clipPath(edge);
            canvas.drawColor(a.ui.background);
            float scale = getWidth() / (float) a.home.getWidth();
            canvas.scale(scale, scale);
            a.home.draw(canvas);
        }
    }

    private void layoutPage() {
        title("Layout & Appearance");
        if (index == null) {
            preview = new Preview();
            FrameLayout frame = new FrameLayout(a);
            frame.setBackground(a.ui.shape(a.ui.surface, Ui.RADIUS));
            frame.setPadding(0, a.ui.dp(16), 0, a.ui.dp(16));
            frame.addView(preview, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            body.addView(frame, Ui.wide());
        }
        heading("Size and spacing");
        slider("Clock size", "clockDp", 44, 110, a.clockSize());
        slider("Icon size", "tileDp", 68, 120, a.tileSize());
        slider("Grid spacing", "gapDp", 8, 40, a.gridGap());
        slider("Card spacing", "cardGap", 8, 40, a.cardGap());
        choice("Position of apps", "position", 1, HomeActivity.POSITIONS, a::homeChanged);

        heading("Clock card");
        choice("Clock style", "clockStyle", 1, HomeActivity.CLOCK_STYLES, a::homeChanged);
        choice("Time format", "hours", 0, HomeActivity.HOURS, a::homeChanged);
        toggle("AM and PM", "For the 12-hour clock", "ampm", true, a::homeChanged);
        toggle("Date", null, "date", true, a::homeChanged);
        toggle("Battery", null, "battery", true, a::homeChanged);
        toggle("Card behind the clock", null, "clockCard", true, a::homeChanged);

        heading("Shown on home");
        toggle("Screen time card", null, "timeCard", true, a::homeChanged);
        toggle("Search bar", null, "homeSearch", true, a::homeChanged);
        toggle("Favourite contacts", "A second page of tiles, one swipe away", "contactsPage", true, a::homeChanged);
        toggle("App names", null, "names", true, a::homeChanged);
        choice("Home layout", "homeLayout", HomeActivity.GRID, HomeActivity.LAYOUTS, a::homeChanged);
        choice("Alignment", "alignment", 1, HomeActivity.ALIGNMENTS, a::homeChanged);
    }

    // ---------------------------------------------------------------- apps

    private void appsRows(LinearLayout into) {
        LinearLayout before = body;
        if (into != null) body = into;
        row(R.drawable.line_apps, "Favourite apps", "Choose up to six for home",
                a.visibleFavourites().size() + " of " + HomeActivity.MAX_FAVOURITES, a::chooseHomeApps);
        row(R.drawable.line_close, "Hidden apps", "Tap to bring one back",
                String.valueOf(a.hidden().size()), a::showHiddenApps);
        body = before;
        group = null;
    }

    private View appList() {
        LinearLayout header = a.ui.column();
        header.addView(titleBar("App Management"));
        appsRows(header);
        TextView hint = a.ui.text("Tap an app to rename, hide, move or remove it", 14, a.ui.dim);
        hint.setPadding(a.ui.dp(8), a.ui.dp(20), 0, a.ui.dp(12));
        header.addView(hint);
        EditText field = field("Search installed apps");
        header.addView(field);

        List<HomeActivity.App> shown = new ArrayList<>(a.apps);
        BaseAdapter rows = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View recycled, ViewGroup parent) {
                LinearLayout line = (LinearLayout) recycled;
                if (line == null) {
                    line = a.ui.bar();
                    line.setMinimumHeight(a.ui.dp(54));
                    line.setPadding(a.ui.dp(12), 0, a.ui.dp(12), 0);
                    line.addView(a.ui.text("", 18, a.ui.text), Ui.weight(1));
                    line.addView(a.ui.text("", 14, a.ui.dim), Ui.wrap());
                }
                HomeActivity.App app = shown.get(i);
                ((TextView) line.getChildAt(0)).setText(app.name);
                ((TextView) line.getChildAt(1)).setText(a.hidden().contains(app.key) ? "Hidden"
                        : a.visibleFavourites().contains(app) ? "On home" : "");
                return line;
            }
        };
        ListView list = new ListView(a);
        list.setPadding(a.ui.dp(14), a.ui.dp(8), a.ui.dp(14), 0);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.addHeaderView(header, null, false);
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, v, position, id) -> {
            if (position > 0) a.showAppMenu(shown.get(position - 1));
        });
        onTyped(field, query -> {
            shown.clear();
            for (HomeActivity.App app : a.apps) if (app.searchName.contains(query)) shown.add(app);
            rows.notifyDataSetChanged();
        });
        // Changes made in the menu show as soon as it closes.
        list.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (focused) rows.notifyDataSetChanged();
        });
        return list;
    }

    // ---------------------------------------------------------------- gestures

    private static final String[] GESTURE_NAMES = {"Swipe up", "Swipe down", "Swipe left", "Swipe right", "Double tap"};
    private static final int[] TURNS = {0, 180, -90, 90, 0};

    private void gesturesPage() {
        title("Gestures");
        paragraph("What happens when you swipe or tap an empty part of the home screen.");
        for (int i = 0; i < GESTURE_NAMES.length; i++) {
            String gesture = HomeActivity.GESTURES[i], name = GESTURE_NAMES[i];
            if (indexed(name, null)) continue;
            LinearLayout row = a.ui.row(i == 4 ? R.drawable.line_hand : R.drawable.line_up, name,
                    actionName(a.gesture(gesture)), a.ui.chevron(), () -> chooseAction(gesture, name));
            row.getChildAt(0).setRotation(TURNS[i]);
            add(row);
        }
        group = null;
        paragraph("Swipe the other way to come back from contacts. Hold an empty part of the home screen to open settings.");
    }

    private String actionName(String action) {
        int known = Arrays.asList(HomeActivity.ACTIONS).indexOf(action);
        if (known >= 0) return HomeActivity.ACTION_NAMES[known];
        HomeActivity.App app = a.find(action.substring(4));
        return app == null ? "Nothing" : "Open " + app.name;
    }

    private void chooseAction(String gesture, String name) {
        String[] names = Arrays.copyOf(HomeActivity.ACTION_NAMES, HomeActivity.ACTION_NAMES.length + 1);
        names[names.length - 1] = "Open an app…";
        String now = a.gesture(gesture);
        int current = now.startsWith("app:") ? names.length - 1 : Arrays.asList(HomeActivity.ACTIONS).indexOf(now);
        a.dialog(name).setSingleChoiceItems(names, current, (d, which) -> {
            d.dismiss();
            if (which < HomeActivity.ACTIONS.length) setGesture(gesture, HomeActivity.ACTIONS[which]);
            else a.pickApp(name + " opens", app -> setGesture(gesture, "app:" + app.key));
        }).show();
    }

    private void setGesture(String gesture, String action) {
        a.prefs.edit().putString("gesture:" + gesture, action).apply();
        refresh();
    }

    // ---------------------------------------------------------------- search

    private void searchPage() {
        title("Search");
        toggle("Open keyboard straight away", "When you swipe up for all apps", "keyboard", true, () -> { });
        toggle("Icons in the list", null, "listIcons", false, () -> { });
        toggle("Recent apps", "The last few apps opened from Plain", "showRecent", true, () -> {
            if (!a.prefs.getBoolean("showRecent", true)) a.forgetRecent();
        });
        toggle("Calculator", "Type a sum, tap the answer to copy it", "calculator", true, a::homeChanged);
        toggle("Contacts", "Find people by name", a.prefs.getBoolean("searchContacts", false) && a.contacts.allowed(), on -> {
            if (on == 0) {
                a.prefs.edit().putBoolean("searchContacts", false).apply();
                return;
            }
            a.contacts.withPermission("Plain needs contacts access to find people by name.", () ->
                    a.prefs.edit().putBoolean("searchContacts", true).apply());
            refresh();
        });
        row(0, "Clear recent apps", null, "", () -> {
            a.forgetRecent();
            a.toast("Cleared");
        });
    }

    // ---------------------------------------------------------------- wellbeing

    private void wellbeingPage() {
        title("Digital Wellbeing");
        boolean tracking = a.prefs.getBoolean("usage", false);
        boolean allowed = Usage.allowed(a);
        toggle("Track app usage", "Read from the log Android keeps. It stays on this phone.", tracking && allowed, on -> {
            a.prefs.edit().putBoolean("usage", on == 1).apply();
            if (on == 1 && !allowed) askForUsageAccess();
            a.refresh();
        });
        if (index != null || tracking && allowed) {
            row(0, "Today's usage", "Time and opens for each app", null, () -> {
                usage = null;
                go("usage");
            });
            row(0, "App limits", "A question before opening an app past its limit", null, () -> go("limits"));
            int minutes = BreakReminder.minutes(a);
            boolean muted = minutes > 0 && !notifications().areNotificationsEnabled();
            row(0, "Remind me to take a break", "After a long time in one app",
                    minutes == 0 ? "Off" : muted ? "Notifications off" : minutes + " min",
                    muted ? this::askForNotifications : this::chooseBreak);
            if (minutes > 0) row(0, "Apps without reminders", null, String.valueOf(breakSkip().size()), this::chooseBreakSkip);
        }
        heading("Focus");
        row(R.drawable.line_sparkle, "Focus mode", "Show only your essential apps", a.focusActive() ? "On" : "Off", () -> go("focus"));
    }

    private void askForUsageAccess() {
        a.dialog("Allow usage access")
                .setMessage("Android keeps a log of which apps are open. To show your usage, Plain needs "
                        + "permission to read it.\n\nChoose Plain on the next screen and allow it. "
                        + "The information stays on this phone.")
                .setPositiveButton("Open settings", (d, w) -> a.open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)))
                .setNegativeButton("Not now", null)
                .show();
    }

    private NotificationManager notifications() {
        return (NotificationManager) a.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private void askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !a.prefs.getBoolean("askedNotifications", false)) {
            a.prefs.edit().putBoolean("askedNotifications", true).apply();
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, HomeActivity.ASK_NOTIFICATIONS);
        } else {
            a.open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, a.getPackageName()));
        }
    }

    private void chooseBreak() {
        int[] minutes = {0, 15, 30, 45, 60, 90};
        String[] names = new String[minutes.length];
        int current = -1;
        for (int i = 0; i < minutes.length; i++) {
            names[i] = i == 0 ? "Off" : "After " + minutes[i] + " minutes in one app";
            if (minutes[i] == BreakReminder.minutes(a)) current = i;
        }
        a.dialog("Remind me to take a break").setSingleChoiceItems(names, current, (d, which) -> {
            d.dismiss();
            a.prefs.edit().putInt("breakMinutes", minutes[which]).apply();
            refresh();
            if (which > 0 && !notifications().areNotificationsEnabled()) askForNotifications();
        }).show();
    }

    private Set<String> breakSkip() {
        return new HashSet<>(a.prefs.getStringSet("breakSkip", Collections.emptySet()));
    }

    private void chooseBreakSkip() {
        tick("Never remind me in", breakSkip(), false, skip ->
                a.prefs.edit().putStringSet("breakSkip", skip).apply());
    }

    private interface Ticked { void save(Set<String> chosen); }

    /** A list of apps with ticks, saved by key or by package. */
    private void tick(String title, Set<String> chosen, boolean byKey, Ticked ticked) {
        List<HomeActivity.App> shown = new ArrayList<>();
        for (HomeActivity.App app : a.apps) if (!a.isLauncher(app)) shown.add(app);
        String[] names = new String[shown.size()];
        boolean[] on = new boolean[shown.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = shown.get(i).name;
            on[i] = chosen.contains(byKey ? shown.get(i).key : shown.get(i).pack());
        }
        a.dialog(title).setMultiChoiceItems(names, on, (d, which, now) -> {
            String id = byKey ? shown.get(which).key : shown.get(which).pack();
            if (now) chosen.add(id); else chosen.remove(id);
        }).setPositiveButton("Save", (d, w) -> {
            ticked.save(chosen);
            refresh();
        }).setNegativeButton("Cancel", null).show();
    }

    private void usagePage() {
        title("Today's usage");
        if (usage == null) {
            new Thread(() -> {
                Usage read = Usage.read(a);
                a.runOnUiThread(() -> {
                    usage = read;
                    if (page.equals("usage") && a.screen == HomeActivity.SETTINGS) show(0);
                });
            }).start();
            return;
        }
        List<String> used = new ArrayList<>();
        Map<String, String> names = new HashMap<>();
        for (HomeActivity.App app : a.apps) {
            // Some packages have several icons; count each package once.
            if (!a.isLauncher(app) && usage.today.containsKey(app.pack()) && names.put(app.pack(), app.name) == null) {
                used.add(app.pack());
            }
        }
        Collections.sort(used, (x, y) -> Long.compare(usage.today.get(y).millis, usage.today.get(x).millis));
        TextView total = a.ui.text(Usage.format(usage.total(names.keySet())), 44, a.ui.text);
        total.setPadding(a.ui.dp(8), 0, 0, a.ui.dp(16));
        body.addView(total);
        if (used.isEmpty()) paragraph("No apps used today");
        long most = used.isEmpty() ? 1 : Math.max(1, usage.today.get(used.get(0)).millis);
        for (String app : used) {
            Usage.AppTime time = usage.today.get(app);
            LinearLayout box = a.ui.column();
            box.addView(a.ui.row(0, names.get(app), time.opens == 1 ? "Opened once" : "Opened " + time.opens + " times",
                    a.ui.value(Usage.format(time.millis)), () -> a.open(new Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app, null)))));
            LinearLayout bar = new LinearLayout(a);
            bar.setPadding(a.ui.dp(20), 0, a.ui.dp(20), a.ui.dp(12));
            View filled = new View(a);
            filled.setBackgroundColor(a.ui.text);
            bar.addView(filled, new LinearLayout.LayoutParams(0, a.ui.dp(2), time.millis));
            bar.addView(new View(a), new LinearLayout.LayoutParams(0, a.ui.dp(2), most - time.millis));
            box.addView(bar, Ui.wide());
            add(box);
        }
    }

    private void limitsPage() {
        title("App limits");
        paragraph("Past its limit, Plain asks before opening the app. It can't stop an app opened from a notification or recent apps.");
        for (HomeActivity.App app : a.apps) {
            int limit = a.prefs.getInt("limit:" + app.pack(), 0);
            if (limit > 0) row(0, app.name, null, Usage.format(limit * 60_000L) + " a day", () -> a.chooseLimit(app));
        }
        row(R.drawable.line_plus, "Add a limit", null, "", () -> a.pickApp("Limit which app?", a::chooseLimit));
    }

    // ---------------------------------------------------------------- focus

    private void focusPage() {
        title("Focus mode");
        paragraph("Home, all apps and search show only the apps you choose. Your own home screen comes back exactly as it was.");
        int chosen = a.essentials().size();
        toggle("Focus mode", chosen == 0 ? "Choose essential apps first" : null, a.focusActive(), on -> {
            if (a.focusActive() != (on == 1) && !a.essentials().isEmpty()) a.toggleFocus();
            refresh();
        });
        row(0, "Essential apps", null, String.valueOf(chosen), () ->
                tick("Essential apps", a.essentials(), true, keys -> {
                    a.prefs.edit().putStringSet("essential", keys).apply();
                    if (keys.isEmpty()) a.prefs.edit().putBoolean("focus", false).putBoolean("focusSchedule", false).apply();
                    a.checkFocus();
                    a.refresh();
                }));
        heading("Schedule");
        toggle("Every day", "Turns on and off while you use the home screen", a.prefs.getBoolean("focusSchedule", false), on -> {
            if (on == 1 && a.essentials().isEmpty()) a.toast("Choose essential apps first");
            else a.prefs.edit().putBoolean("focusSchedule", on == 1).remove("focusSkip").apply();
            a.checkFocus();
            refresh();
        });
        time("From", "focusFrom", 9 * 60);
        time("Until", "focusTo", 17 * 60);
    }

    private void time(String title, String key, int fallback) {
        int now = a.prefs.getInt(key, fallback);
        Calendar when = Calendar.getInstance();
        when.set(Calendar.HOUR_OF_DAY, now / 60);
        when.set(Calendar.MINUTE, now % 60);
        row(0, title, null, DateFormat.getTimeFormat(a).format(when.getTime()), () ->
                new TimePickerDialog(a, dialogTheme(), (picker, hour, minute) -> {
                    a.prefs.edit().putInt(key, hour * 60 + minute).apply();
                    a.checkFocus();
                    refresh();
                }, now / 60, now % 60, DateFormat.is24HourFormat(a)).show());
    }

    private int dialogTheme() {
        return a.ui.light() ? android.R.style.Theme_Material_Light_Dialog_Alert : android.R.style.Theme_Material_Dialog_Alert;
    }

    // ---------------------------------------------------------------- notes

    private void notesPage() {
        title("Notes & Reminders");
        heading("Quick note");
        String note = a.prefs.getString("note", "");
        row(R.drawable.line_notes, note.isEmpty() ? "Write a note" : note, "Shown on your home screen", null, () ->
                a.askForText("Quick note", note, "Shown on your home screen", text -> {
                    a.prefs.edit().putString("note", text).apply();
                    a.homeChanged();
                    refresh();
                }));

        heading("To-do list");
        JSONArray todos = array("todos");
        for (int i = 0; i < todos.length() && index == null; i++) {
            int at = i;
            JSONObject todo = todos.optJSONObject(i);
            boolean done = todo.optBoolean("done");
            LinearLayout row = a.ui.row(done ? R.drawable.line_check : R.drawable.line_circle, todo.optString("text"), null,
                    button(R.drawable.line_close, "Delete", () -> {
                        todos.remove(at);
                        saveTodos(todos);
                    }), () -> {
                        put(todo, "done", !done);
                        saveTodos(todos);
                    });
            if (done) row.setAlpha(0.5f);
            add(row);
        }
        row(R.drawable.line_plus, "Add a to-do", null, "", () -> a.askForText("New to-do", "", "What needs doing?", text -> {
            if (text.isEmpty()) return;
            JSONObject todo = new JSONObject();
            put(todo, "text", text);
            todos.put(todo);
            saveTodos(todos);
        }));

        heading("Reminders");
        JSONArray reminders = NoteReminder.all(a);
        for (int i = 0; i < reminders.length() && index == null; i++) {
            int at = i;
            JSONObject reminder = reminders.optJSONObject(i);
            Date when = new Date(reminder.optLong("time"));
            LinearLayout row = a.ui.row(R.drawable.line_clock, reminder.optString("text"),
                    DateFormat.getMediumDateFormat(a).format(when) + ", " + DateFormat.getTimeFormat(a).format(when),
                    button(R.drawable.line_close, "Delete", () -> {
                        reminders.remove(at);
                        NoteReminder.save(a, reminders);
                        refresh();
                    }), null);
            if (reminder.optBoolean("shown")) row.setAlpha(0.5f);
            add(row);
        }
        row(R.drawable.line_plus, "Add a reminder", null, "", () -> a.askForText("New reminder", "", "Remind me to…", text -> {
            if (!text.isEmpty()) chooseWhen(text);
        }));
        if (!notifications().areNotificationsEnabled()) {
            row(R.drawable.line_info, "Notifications are off", "Reminders can't be shown until they're allowed", "", this::askForNotifications);
        }
    }

    private void chooseWhen(String text) {
        Calendar when = Calendar.getInstance();
        when.add(Calendar.HOUR_OF_DAY, 1);
        new DatePickerDialog(a, dialogTheme(), (d, year, month, day) -> new TimePickerDialog(a, dialogTheme(), (t, hour, minute) -> {
            when.set(year, month, day, hour, minute, 0);
            if (when.getTimeInMillis() <= System.currentTimeMillis()) {
                a.toast("That time has already passed");
                return;
            }
            JSONArray reminders = NoteReminder.all(a);
            JSONObject reminder = new JSONObject();
            put(reminder, "text", text);
            put(reminder, "time", when.getTimeInMillis());
            reminders.put(reminder);
            NoteReminder.save(a, reminders);
            refresh();
            if (!notifications().areNotificationsEnabled()) askForNotifications();
        }, when.get(Calendar.HOUR_OF_DAY), when.get(Calendar.MINUTE), DateFormat.is24HourFormat(a)).show(),
                when.get(Calendar.YEAR), when.get(Calendar.MONTH), when.get(Calendar.DAY_OF_MONTH)).show();
    }

    private JSONArray array(String key) {
        try {
            return new JSONArray(a.prefs.getString(key, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static void put(JSONObject object, String key, Object value) {
        try {
            object.put(key, value);
        } catch (JSONException ignored) {
        }
    }

    private void saveTodos(JSONArray todos) {
        a.prefs.edit().putString("todos", todos.toString()).apply();
        refresh();
    }

    // ---------------------------------------------------------------- themes

    private static final String[] THEME_NAMES = {"AMOLED black", "Dark grey", "Light", "Wallpaper", "Same as phone"};
    private static final int[] THEME_ORDER = {0, 1, 2, 4, 3};
    /** Background, card and text, for the small pictures. */
    private static final int[][] THEME_COLOURS = {{0xFF000000, 0xFF1A1A1D, 0xFFFFFFFF}, {0xFF121214, 0xFF242427, 0xFFFFFFFF},
            {0xFFE9E9EB, 0xFFFFFFFF, 0xFF111111}, {0xFF46536B, 0xFF1A1A1D, 0xFFFFFFFF}, {0xFF000000, 0xFFFFFFFF, 0xFF8A8A8E}};

    private void themesPage() {
        title("Themes");
        int current = a.prefs.getInt("theme", 0);
        for (int theme : THEME_ORDER) {
            if (indexed(THEME_NAMES[theme], null)) continue;
            LinearLayout row = a.ui.bar();
            row.setPadding(a.ui.dp(16), a.ui.dp(14), a.ui.dp(20), a.ui.dp(14));
            row.setBackground(a.ui.pressable(Color.TRANSPARENT, Ui.RADIUS));
            LinearLayout.LayoutParams size = a.ui.size(54, 84);
            size.setMarginEnd(a.ui.dp(20));
            row.addView(miniature(THEME_COLOURS[theme]), size);
            row.addView(a.ui.text(THEME_NAMES[theme], 18, a.ui.text), Ui.weight(1));
            if (theme == current) row.addView(a.ui.icon(R.drawable.line_check, a.ui.text), a.ui.size(24, 24));
            row.setContentDescription(THEME_NAMES[theme] + (theme == current ? ", chosen" : ""));
            row.setOnClickListener(v -> {
                a.prefs.edit().putInt("theme", theme).apply();
                a.rebuild();
            });
            add(row);
        }
        group = null;
        heading("Tiles");
        String[] tiles = {"Match theme", "Dark", "White"};
        int tile = a.prefs.getInt("tileColour", -1) + 1;
        row(0, "Tile colour", null, tiles[tile], () -> a.dialog("Tile colour").setSingleChoiceItems(tiles, tile, (d, which) -> {
            d.dismiss();
            a.prefs.edit().putInt("tileColour", which - 1).apply();
            a.rebuild();
        }).show());
        row(0, "Change wallpaper", "Seen with the Wallpaper theme", null, () -> a.open(new Intent(Intent.ACTION_SET_WALLPAPER)));
    }

    /** A tiny home screen in a theme's colours. */
    private View miniature(int[] colours) {
        LinearLayout phone = a.ui.column();
        android.graphics.drawable.GradientDrawable edge = a.ui.shape(colours[0], 8);
        edge.setStroke(Math.max(1, a.ui.dp(1)), a.ui.dim);
        phone.setBackground(edge);
        phone.setPadding(a.ui.dp(6), a.ui.dp(8), a.ui.dp(6), a.ui.dp(6));
        TextView clock = new TextView(a);
        clock.setText("9:41");
        clock.setTextSize(11);
        clock.setTextColor(colours[2]);
        clock.setGravity(Gravity.CENTER);
        clock.setBackground(a.ui.shape(colours[1], 4));
        phone.addView(clock, new LinearLayout.LayoutParams(-1, a.ui.dp(24)));
        for (int i = 0; i < 2; i++) {
            LinearLayout line = new LinearLayout(a);
            for (int j = 0; j < 3; j++) {
                View tile = new View(a);
                tile.setBackground(a.ui.shape(colours[1], 3));
                LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(0, a.ui.dp(12), 1);
                size.setMargins(a.ui.dp(1), a.ui.dp(6), a.ui.dp(1), 0);
                line.addView(tile, size);
            }
            phone.addView(line, Ui.wide());
        }
        return phone;
    }

    // ---------------------------------------------------------------- advanced

    private void advancedPage() {
        title("Advanced");
        heading("Text");
        choice("Font", "font", 0, Ui.FONTS, a::rebuild);
        choice("Text size", "size", 1, HomeActivity.SIZES, a::rebuild);
        heading("Icons");
        choice("Icon style", "iconLook", HomeActivity.LINE, HomeActivity.ICON_STYLES, a::rebuild);
        row(0, "Icon size and spacing", null, null, () -> go("layout"));
        heading("Motion and touch");
        String[] levels = {"Off", "Subtle", "Full"};
        int level = a.prefs.getInt("motionLevel", a.prefs.getBoolean("motion", true) ? 2 : 0);
        row(0, "Animations", null, levels[level], () -> a.dialog("Animations").setSingleChoiceItems(levels, level, (d, which) -> {
            d.dismiss();
            a.prefs.edit().putInt("motionLevel", which).apply();
            a.rebuild();
        }).show());
        toggle("Vibrate on touch", null, "haptics", true, () -> { });
        heading("Accessibility");
        toggle("Higher contrast", "Brighter small text and lines", "contrast", false, a::rebuild);
        row(0, "Phone settings", null, null, () -> a.open(new Intent(Settings.ACTION_SETTINGS)));
        heading("Start again");
        row(0, "Reset launcher", "Clears every setting, note and favourite", "", () -> a.dialog("Reset Plain?")
                .setMessage("This clears your home apps, contacts, notes, reminders, names, hidden apps and look. It can't be undone.")
                .setPositiveButton("Reset", (d, w) -> {
                    a.prefs.edit().clear().apply();
                    a.forgetRecent();
                    NoteReminder.schedule(a);
                    a.addStarterApps();
                    a.nameAndSort(a.apps);
                    a.checkFocus();
                    page = "";
                    a.rebuild();
                })
                .setNegativeButton("Cancel", null).show());
    }

    // ---------------------------------------------------------------- about

    private String version() {
        try {
            return a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private void aboutPage() {
        title("About");
        row(R.drawable.line_house, "Plain Launcher", "Version " + version(), "", null);
        heading("Developer");
        row(R.drawable.line_contacts, "Muhilan R", "Developer", "", null);
        row(R.drawable.line_browser, "GitHub", "Muhilan-raja", null, () -> a.open(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/Muhilan-raja"))));
        row(R.drawable.line_sparkle, "Vibe coded", "Designed by describing it, and coded with Claude", "", null);
        heading("Privacy");
        paragraph("Plain has no internet access, so nothing it knows can leave your phone through it. There are no "
                + "advertisements, no analytics and no tracking.\n\n"
                + "Your settings, favourites, notes and reminders are kept on this phone. If Android's own backup is on, "
                + "they are included in it, except for recently opened apps.\n\n"
                + "Your contacts and app usage are only read on the phone, for the things listed below.");
        permissionRows();
        heading("Open-source licences");
        paragraph("Plain contains no third-party libraries. It uses only what is built into Android, which is "
                + "published by the Android Open Source Project under the Apache License 2.0.");
        heading("Credits");
        paragraph("The clock and line icons were drawn for Plain.");
    }

    private boolean granted(String permission) {
        return a.checkSelfPermission("android.permission." + permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void permission(String title, String why, boolean on) {
        row(0, title, why, on ? "Allowed" : "Off", null);
    }

    private void permissionRows() {
        heading("Permissions you choose");
        permission("Usage access", "Shows screen time, and makes app limits and break reminders work", Usage.allowed(a));
        permission("Contacts", "Finds people in search and shows their photos", granted("READ_CONTACTS"));
        permission("Phone", "Lets Call ring someone. Without it, your phone app opens with the number ready", granted("CALL_PHONE"));
        permission("Notifications", "Shows your reminders and break reminders", notifications().areNotificationsEnabled());
        row(0, "Change these", "Contacts, phone and notifications", null, () -> a.open(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.getPackageName(), null))));
        row(0, "Change usage access", "Android keeps this one on its own screen", null, () ->
                a.open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        heading("Permissions Android allows without asking");
        permission("Open the notification panel", "For swiping down on the home screen", true);
        permission("Open alarms", "Tapping the clock opens your alarms", true);
        permission("Exact timing", "Makes the reminders you write arrive on time", true);
        permission("Ask to uninstall", "For Uninstall in the app menu. Android always asks you first", true);
    }
}
