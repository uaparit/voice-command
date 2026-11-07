/*
 * Tab "Contacts": edit the list, pick single contacts from the phone book or
 * import several (only that needs READ_CONTACTS).
 */

package de.uaparit.voicecommand;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract.CommonDataKinds.Phone;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

final class ContactsTab {
    static final int REQUEST_PICK = 10;
    static final int REQUEST_PERMISSION = 11;

    private final Activity activity;
    private final Prefs prefs;
    private final LinearLayout list;
    private final View view;

    ContactsTab(Activity activity, Prefs prefs) {
        this.activity = activity;
        this.prefs = prefs;

        LinearLayout col = Ui.column(activity);
        String info = I18n.t("Namen so eintragen, wie du sie sagst (z. B. „Mama“ statt „Erika Müller“); "
                + "Namen aus mehreren Wörtern („Tante Erika“) vollständig sagen. Signal an dich selbst: einen "
                + "Kontakt wie „Ich“ mit deiner eigenen Nummer anlegen. Antippen zum Bearbeiten.",
                "Enter names the way you say them (e.g. “Mom” instead of “Erika Miller”); say names with several "
                + "words (“Aunt Erika”) in full. Signal to yourself: add a contact like “Me” with your own "
                + "number. Tap to edit.");
        LinearLayout actions = Ui.actions(activity);
        actions.addView(Ui.primaryButton(activity, I18n.t("Neuer Kontakt", "New contact"), v -> newContact()));
        actions.addView(Ui.primaryButton(activity, I18n.t("Aus Telefonbuch wählen", "Pick from phone book"), v -> pick()));
        actions.addView(Ui.primaryButton(activity, I18n.t("Mehrere aus Telefonbuch importieren", "Import several from phone book"), v -> importMany()));

        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);

        view = Ui.page(activity, Ui.scroll(col), actions, info);
        render();
    }

    View view() {
        return view;
    }

    private List<Contacts.Entry> load() {
        return Contacts.parse(prefs.contacts());
    }

    private void store(List<Contacts.Entry> entries) {
        prefs.saveContacts(Contacts.format(entries));
        render();
    }

    private void render() {
        list.removeAllViews();
        List<Contacts.Entry> entries = load();
        if (entries.isEmpty()) {
            list.addView(Ui.hint(activity, I18n.t("Noch keine Kontakte.", "No contacts yet.")));
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            final int index = i;
            Contacts.Entry e = entries.get(i);
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.VERTICAL);
            Ui.card(activity, row);
            TextView name = Ui.heading(activity, e.name, 17);
            row.addView(name);
            TextView number = Ui.text(activity, e.number, 14);
            number.setTextColor(Ui.hintColor(activity));
            row.addView(number);
            row.setOnClickListener(v -> edit(index, e.name, e.number));
            list.addView(row);
        }
    }

    private void edit(int index, String name, String number) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 8), Ui.dp(activity, 20), 0);
        form.addView(Ui.label(activity, I18n.t("Name (so, wie du ihn sagst)", "Name (the way you say it)")));
        EditText nameField = new EditText(activity);
        nameField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameField.setText(name);
        form.addView(nameField);
        form.addView(Ui.label(activity, I18n.t("Nummer", "Number")));
        EditText numberField = new EditText(activity);
        numberField.setInputType(InputType.TYPE_CLASS_PHONE);
        numberField.setText(number);
        form.addView(numberField);

        AlertDialog.Builder b = new AlertDialog.Builder(activity)
                .setTitle(index < 0 ? I18n.t("Neuer Kontakt", "New contact") : I18n.t("Kontakt bearbeiten", "Edit contact"))
                .setView(form)
                .setPositiveButton(I18n.t("Speichern", "Save"), null)
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null);
        if (index >= 0) {
            b.setNeutralButton(I18n.t("Löschen", "Delete"), (d, w) -> confirmDelete(index));
        }
        AlertDialog dialog = b.create();
        // Own click handler so the dialog stays open on invalid input
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = Contacts.cleanName(nameField.getText().toString());
            String nr = Contacts.cleanNumber(numberField.getText().toString());
            List<Contacts.Entry> entries = load();
            if (n.isEmpty()) {
                nameField.setError(I18n.t("Name fehlt", "Name missing"));
            } else if (nr.isEmpty()) {
                numberField.setError(I18n.t("Keine gültige Nummer", "Not a valid number"));
            } else if (Contacts.indexOfName(entries, n, index) >= 0) {
                nameField.setError(I18n.t("Diesen Namen gibt es schon", "This name already exists"));
            } else {
                Contacts.Entry entry = new Contacts.Entry(n, nr);
                if (index >= 0 && index < entries.size()) {
                    entries.set(index, entry);
                } else {
                    entries.add(entry);
                }
                store(entries);
                dialog.dismiss();
            }
        }));
        dialog.show();
    }

    private void confirmDelete(int index) {
        List<Contacts.Entry> entries = load();
        if (index >= entries.size()) {
            return;
        }
        new AlertDialog.Builder(activity)
                .setMessage(I18n.t(entries.get(index).name + " löschen?", "Delete " + entries.get(index).name + "?"))
                .setPositiveButton(I18n.t("Löschen", "Delete"), (d, w) -> {
                    entries.remove(index);
                    store(entries);
                })
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    void newContact() {
        edit(-1, "", "");
    }

    void pick() {
        try {
            activity.startActivityForResult(new Intent(Intent.ACTION_PICK).setType(Phone.CONTENT_TYPE), REQUEST_PICK);
        } catch (RuntimeException e) {
            toast(I18n.t("Keine Kontakte-App gefunden", "No contacts app found"));
        }
    }

    void onPicked(Uri uri) {
        if (uri == null) {
            return;
        }
        try (Cursor c = activity.getContentResolver().query(uri,
                new String[] {Phone.DISPLAY_NAME, Phone.NUMBER}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                edit(-1, Contacts.cleanName(c.getString(0)), Contacts.cleanNumber(c.getString(1)));
                return;
            }
        } catch (RuntimeException ignored) {
            // e.g. permission withdrawn: the toast below says it
        }
        toast(I18n.t("Kontakt konnte nicht gelesen werden", "Could not read the contact"));
    }

    void importMany() {
        if (activity.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[] {Manifest.permission.READ_CONTACTS}, REQUEST_PERMISSION);
            return;
        }
        List<Contacts.Entry> found = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        try (Cursor c = activity.getContentResolver().query(Phone.CONTENT_URI,
                new String[] {Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL},
                null, null, Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC")) {
            while (c != null && c.moveToNext()) {
                String name = Contacts.cleanName(c.getString(0));
                String number = Contacts.cleanNumber(c.getString(1));
                if (name.isEmpty() || number.isEmpty()) {
                    continue;
                }
                CharSequence type = Phone.getTypeLabel(activity.getResources(), c.getInt(2), c.getString(3));
                found.add(new Contacts.Entry(name, number));
                labels.add(name + "\n" + number + " (" + type + ")");
            }
        } catch (RuntimeException e) {
            toast(I18n.t("Telefonbuch konnte nicht gelesen werden", "Could not read the phone book"));
            return;
        }
        if (found.isEmpty()) {
            toast(I18n.t("Keine Kontakte mit Telefonnummer gefunden", "No contacts with a phone number found"));
            return;
        }
        boolean[] checked = new boolean[found.size()];
        new AlertDialog.Builder(activity)
                .setTitle(I18n.t("Kontakte importieren", "Import contacts"))
                .setMultiChoiceItems(labels.toArray(new CharSequence[0]), checked, (d, w, on) -> checked[w] = on)
                .setPositiveButton(I18n.t("Importieren", "Import"), (d, w) -> {
                    List<Contacts.Entry> entries = load();
                    int added = 0;
                    int skipped = 0;
                    for (int i = 0; i < found.size(); i++) {
                        if (!checked[i]) {
                            continue;
                        }
                        Contacts.Entry e = found.get(i);
                        if (Contacts.indexOfName(entries, e.name, -1) >= 0) {
                            skipped++;
                        } else {
                            entries.add(e);
                            added++;
                        }
                    }
                    store(entries);
                    toast(added + I18n.t(" importiert", " imported") + (skipped > 0
                            ? ", " + skipped + I18n.t(" übersprungen (Name schon vorhanden)", " skipped (name already exists)") : ""));
                })
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private void toast(String s) {
        Toast.makeText(activity, s, Toast.LENGTH_LONG).show();
    }
}
