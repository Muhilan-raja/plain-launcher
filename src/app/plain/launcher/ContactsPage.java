package app.plain.launcher;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.net.Uri;
import android.provider.ContactsContract;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Six favourite people, one swipe from home. They are chosen in Android's own picker, which needs
 * no permission. Contacts access is only for photos and contact search.
 */
class ContactsPage {

    private static final int SLOTS = 6;
    private static final String WHATSAPP = "com.whatsapp";

    static class Person {
        String name, number, lookup;
        long id;
    }

    private final HomeActivity a;
    private final Map<String, Bitmap> photos = new HashMap<>();
    LinearLayout grid;
    /** What to do once contacts access has been given. */
    private Runnable afterPermission;

    ContactsPage(HomeActivity activity) {
        a = activity;
    }

    void build() {
        grid = a.ui.column();
    }

    /** About to be seen. Photos are read the first time only. */
    void shown() {
        if (!allowed() || !photos.isEmpty()) return;
        List<Person> people = people();
        new Thread(() -> {
            Map<String, Bitmap> found = new HashMap<>();
            for (Person person : people) {
                Bitmap photo = photo(person);
                if (photo != null) found.put(person.lookup, photo);
            }
            a.runOnUiThread(() -> {
                photos.putAll(found);
                if (!found.isEmpty()) fill();
            });
        }).start();
    }

    /** Same tiles, sizes and spacing as the apps, so that swiping only changes what is in them. */
    void fill() {
        grid.removeAllViews();
        if (!a.contactsOn()) return;
        List<Person> people = people();
        boolean apps = a.layout() == HomeActivity.GRID;
        int width = apps ? a.tileWidth() : a.ui.dp(92);
        int height = apps ? a.tileHeight() - a.rowShrink : width;
        for (int start = 0; start < SLOTS; start += 3) {
            LinearLayout line = new LinearLayout(a);
            for (int i = start; i < start + 3; i++) {
                FrameLayout holder = new FrameLayout(a);
                holder.addView(tile(i < people.size() ? people.get(i) : null, i, width, height),
                        new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
                line.addView(holder, Ui.weight(1));
            }
            LinearLayout.LayoutParams params = Ui.wide();
            if (start > 0) params.topMargin = a.rowGap();
            grid.addView(line, params);
        }
    }

    private View tile(Person person, int slot, int width, int height) {
        Ui ui = a.ui;
        LinearLayout tile = ui.column();
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(ui.pressable(ui.tile, Ui.RADIUS));
        int size = Math.min(width / 2, height - ui.dp(38));
        if (person == null) {
            tile.addView(ui.icon(R.drawable.line_plus, ui.onTile), new LinearLayout.LayoutParams(size / 2, size / 2));
            tile.setContentDescription("Add a contact");
            tile.setOnClickListener(v -> pick(slot));
            return tile;
        }
        Bitmap photo = photos.get(person.lookup);
        if (photo != null) {
            ImageView image = new ImageView(a);
            image.setImageBitmap(photo);
            tile.addView(image, new LinearLayout.LayoutParams(size, size));
        } else {
            TextView letters = ui.text(initials(person.name), 18, ui.onTile);
            letters.setGravity(Gravity.CENTER);
            letters.setBackground(ui.shape((ui.onTile & 0xFFFFFF) | 0x26000000, 60));
            tile.addView(letters, new LinearLayout.LayoutParams(size, size));
        }
        TextView name = ui.text(person.name, 13, ui.onTile);
        name.setPadding(ui.dp(6), ui.dp(7), ui.dp(6), 0);
        tile.addView(name, Ui.wrap());
        tile.setContentDescription(person.name);
        tile.setOnClickListener(v -> {
            ui.tick(v);
            showActions(person);
        });
        tile.setOnLongClickListener(v -> {
            showMenu(person, slot);
            return true;
        });
        return tile;
    }

    static String initials(String name) {
        StringBuilder letters = new StringBuilder();
        for (String word : name.trim().split("\\s+")) {
            if (!word.isEmpty() && letters.codePointCount(0, letters.length()) < 2) letters.appendCodePoint(word.codePointAt(0));
        }
        return letters.toString().toUpperCase();
    }

    // ---------------------------------------------------------------- choosing people

    private void pick(int slot) {
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_PICK, Phone.CONTENT_URI), HomeActivity.PICK_CONTACT + slot);
        } catch (RuntimeException e) {
            a.toast("No contacts app found");
        }
    }

    /** The picker lets us read just the one number that was chosen. */
    void picked(int slot, Uri uri) {
        Person person = null;
        try (Cursor row = a.getContentResolver().query(uri, new String[]{
                Phone.DISPLAY_NAME, Phone.NUMBER, Phone.LOOKUP_KEY, Phone.CONTACT_ID}, null, null, null)) {
            if (row != null && row.moveToFirst()) {
                person = new Person();
                person.name = row.getString(0);
                person.number = row.getString(1);
                person.lookup = row.getString(2);
                person.id = row.getLong(3);
            }
        } catch (RuntimeException ignored) {
        }
        if (person == null || person.name == null || person.number == null) {
            a.toast("Couldn't read that contact");
            return;
        }
        List<Person> people = people();
        if (slot < people.size()) people.set(slot, person);
        else people.add(person);
        save(people);
        photos.clear();
        shown();
    }

    private void showMenu(Person person, int slot) {
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("Change contact");
        actions.add(() -> pick(slot));
        labels.add("Remove");
        actions.add(() -> {
            List<Person> people = people();
            people.remove(slot);
            save(people);
        });
        if (slot > 0) {
            labels.add("Move earlier");
            actions.add(() -> move(slot, slot - 1));
        }
        if (slot < people().size() - 1) {
            labels.add("Move later");
            actions.add(() -> move(slot, slot + 1));
        }
        a.dialog(person.name).setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run()).show();
    }

    private void move(int from, int to) {
        List<Person> people = people();
        Collections.swap(people, from, to);
        save(people);
    }

    private List<Person> people() {
        List<Person> people = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(a.prefs.getString("contacts", "[]"));
            for (int i = 0; i < saved.length() && i < SLOTS; i++) {
                JSONObject one = saved.getJSONObject(i);
                Person person = new Person();
                person.name = one.getString("name");
                person.number = one.getString("number");
                person.lookup = one.optString("lookup");
                person.id = one.optLong("id");
                people.add(person);
            }
        } catch (JSONException ignored) {
        }
        return people;
    }

    private void save(List<Person> people) {
        JSONArray saved = new JSONArray();
        try {
            for (Person person : people) {
                saved.put(new JSONObject().put("name", person.name).put("number", person.number)
                        .put("lookup", person.lookup).put("id", person.id));
            }
        } catch (JSONException ignored) {
        }
        a.prefs.edit().putString("contacts", saved.toString()).apply();
        fill();
    }

    // ---------------------------------------------------------------- reaching people

    /** Also used for people found in search, whose number is looked up here. */
    void showActions(Person person) {
        if (person.number == null) person.number = number(person);
        Ui ui = a.ui;
        LinearLayout rows = ui.column();
        rows.setPadding(ui.dp(4), ui.dp(8), ui.dp(4), ui.dp(12));
        AlertDialog sheet = a.dialog(person.name).setView(rows).create();
        if (person.number != null) {
            action(rows, sheet, R.drawable.line_phone, "Call", person.number, () -> call(person.number));
            action(rows, sheet, R.drawable.line_messages, "Send SMS", null, () ->
                    a.open(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", person.number, null))));
        }
        if (person.number != null && installed(WHATSAPP)) {
            action(rows, sheet, R.drawable.line_messages, "WhatsApp", null, () -> openWhatsApp(person));
        }
        action(rows, sheet, R.drawable.line_contacts, "View contact", null, () ->
                a.open(new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.getLookupUri(person.id, person.lookup))));
        sheet.show();
    }

    private String calling;

    /** Calls straight away. Android asks for permission the first time. */
    private void call(String number) {
        calling = number;
        if (a.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) callAnswered();
        else a.requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, HomeActivity.ASK_CALL);
    }

    /** Without the permission, the phone app opens with the number ready instead. */
    void callAnswered() {
        if (calling == null) return;
        boolean allowed = a.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        a.open(new Intent(allowed ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.fromParts("tel", calling, null)));
        calling = null;
    }

    private void action(LinearLayout rows, AlertDialog sheet, int icon, String title, String subtitle, Runnable run) {
        rows.addView(a.ui.row(icon, title, subtitle, null, () -> {
            sheet.dismiss();
            run.run();
        }), Ui.wide());
    }

    private boolean installed(String app) {
        try {
            a.getPackageManager().getPackageInfo(app, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * Opens the chat with WhatsApp's own link, which needs the number with its country code.
     * WhatsApp's entry in the phone's contacts would be simpler, but it closes itself on some phones.
     */
    private void openWhatsApp(Person person) {
        String number = whatsAppNumber(person);
        if (number == null) {
            TelephonyManager phone = (TelephonyManager) a.getSystemService(Context.TELEPHONY_SERVICE);
            String country = phone.getSimCountryIso();
            if (country == null || country.isEmpty()) country = Locale.getDefault().getCountry();
            number = PhoneNumberUtils.formatNumberToE164(person.number, country.toUpperCase(Locale.ROOT));
        }
        if (number == null) {
            a.toast("Save this number with its country code first");
            return;
        }
        a.open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + number.replaceAll("[^0-9]", "")))
                .setPackage(WHATSAPP));
    }

    /** The exact number WhatsApp has for someone, when contacts access happens to be on. */
    private String whatsAppNumber(Person person) {
        if (!allowed()) return null;
        try (Cursor row = a.getContentResolver().query(ContactsContract.Data.CONTENT_URI,
                new String[]{ContactsContract.Data.DATA1},
                ContactsContract.Data.LOOKUP_KEY + "=? AND " + ContactsContract.Data.MIMETYPE + "=?",
                new String[]{person.lookup, "vnd.android.cursor.item/vnd.com.whatsapp.profile"}, null)) {
            String entry = row != null && row.moveToFirst() ? row.getString(0) : null; // number@s.whatsapp.net
            return entry != null && entry.matches("[0-9]{6,15}@s\\.whatsapp\\.net") ? entry : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String number(Person person) {
        try (Cursor row = a.getContentResolver().query(Phone.CONTENT_URI, new String[]{Phone.NUMBER},
                Phone.CONTACT_ID + "=?", new String[]{String.valueOf(person.id)}, Phone.IS_SUPER_PRIMARY + " DESC")) {
            return row != null && row.moveToFirst() ? row.getString(0) : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- contacts access

    boolean allowed() {
        return a.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    void withPermission(String why, Runnable then) {
        if (allowed()) {
            then.run();
            return;
        }
        a.dialog("Allow contacts access").setMessage(why + "\n\nYour contacts stay on this phone.")
                .setPositiveButton("Continue", (d, w) -> {
                    afterPermission = then;
                    boolean refused = a.prefs.getBoolean("askedContacts", false)
                            && !a.shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS);
                    a.prefs.edit().putBoolean("askedContacts", true).apply();
                    if (refused) {
                        // Android no longer shows the question; it has to be changed in App info.
                        a.open(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", a.getPackageName(), null)));
                    } else {
                        a.requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, HomeActivity.ASK_CONTACTS);
                    }
                })
                .setNegativeButton("Not now", null).show();
    }

    void permissionAnswered() {
        Runnable then = afterPermission;
        afterPermission = null;
        if (!allowed()) return;
        shown();
        if (then != null) then.run();
    }

    /** Every contact's name, for search. Call off the main thread. */
    List<Person> everyone() {
        List<Person> people = new ArrayList<>();
        try (Cursor row = a.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{
                        ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY,
                        ContactsContract.Contacts.DISPLAY_NAME_PRIMARY}, null, null,
                ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)) {
            while (row != null && row.moveToNext()) {
                if (row.isNull(2)) continue;
                Person person = new Person();
                person.id = row.getLong(0);
                person.lookup = row.getString(1);
                person.name = row.getString(2);
                people.add(person);
            }
        } catch (RuntimeException ignored) {
        }
        return people;
    }

    /** The contact's small photo, cut to a circle. */
    private Bitmap photo(Person person) {
        try {
            Uri contact = ContactsContract.Contacts.lookupContact(a.getContentResolver(),
                    ContactsContract.Contacts.getLookupUri(person.id, person.lookup));
            if (contact == null) return null;
            try (InputStream in = ContactsContract.Contacts.openContactPhotoInputStream(a.getContentResolver(), contact)) {
                Bitmap square = in == null ? null : BitmapFactory.decodeStream(in);
                if (square == null) return null;
                int size = Math.min(square.getWidth(), square.getHeight());
                Bitmap round = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                paint.setShader(new BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                new Canvas(round).drawCircle(size / 2f, size / 2f, size / 2f, paint);
                return round;
            }
        } catch (Exception e) {
            return null; // the contact was deleted, or access was removed
        }
    }
}
