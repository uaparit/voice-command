/*
 * Tab "Notes": overview of the lists, tapping opens a list. Check off, edit, share,
 * delete; rename and delete lists.
 */

package de.uaparit.voicecommand;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Paint;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Consumer;

final class NotesTab {
    private static final int OVERVIEW = -1;
    private static final int MENU_SHARE = 1;
    private static final int MENU_CLEAR = 2;
    private static final int MENU_RENAME = 3;
    private static final int MENU_DELETE = 4;

    private final Activity activity;
    private final LinearLayout col;
    private final LinearLayout actions;
    private final ScrollView scroll;
    private final View view;
    private int open = OVERVIEW;
    private String shown;

    NotesTab(Activity activity) {
        this.activity = activity;
        col = Ui.column(activity);
        scroll = Ui.scroll(col);
        actions = Ui.actions(activity);
        view = Ui.page(activity, scroll, actions, I18n.t("Per Sprache, z. B. „Notiz: Zahnarzt anrufen“, „Neue Liste: Einkaufen“, "
                + "„Notiz in Einkaufen: Kartoffeln“. Gespeichert nur in dieser App. Liste antippen zum Öffnen, "
                + "Eintrag antippen zum Bearbeiten.",
                "By voice, e.g. “Note: call the dentist”, “New list: shopping”, “Note in shopping: potatoes”. "
                + "Stored only in this app. Tap a list to open it, tap an entry to edit it."));
        refresh();
    }

    View view() {
        return view;
    }

    boolean back() {
        if (open == OVERVIEW) {
            return false;
        }
        show(OVERVIEW);
        return true;
    }

    void refresh() {
        NoteBook book = Notes.load(activity);
        if (open != OVERVIEW && book.list(open) == null) {
            open = OVERVIEW;
        }
        String key = open + "\n" + book.serialize();
        if (key.equals(shown)) {
            return;
        }
        shown = key;
        col.removeAllViews();
        actions.removeAllViews();
        if (open == OVERVIEW) {
            overview(book);
        } else {
            details(book, book.list(open));
        }
    }

    private void show(int list) {
        open = list;
        shown = null;
        refresh();
        scroll.scrollTo(0, 0);
    }

    private void change(Consumer<NoteBook> change) {
        Notes.change(activity, change);
        refresh();
    }

    private void overview(NoteBook book) {
        String newList = I18n.t("Neue Liste", "New list");
        actions.addView(Ui.primaryButton(activity, newList, v -> prompt(newList, "", name -> {
            boolean[] ok = {false};
            change(b -> ok[0] = b.addList(name) != null);
            if (!ok[0]) {
                toast(I18n.t("Name leer oder schon vergeben", "Name empty or already taken"));
            }
        })));
        for (NoteBook.NoteList list : book.lists()) {
            LinearLayout row = row();
            row.setOrientation(LinearLayout.VERTICAL);
            row.addView(Ui.heading(activity, NoteBook.name(list), 17));
            int count = book.openCount(list.id);
            row.addView(Ui.hint(activity, count == 0 ? I18n.t("nichts offen", "nothing open")
                    : count + I18n.t(" offen", " open")));
            row.setOnClickListener(v -> show(list.id));
            col.addView(row);
        }
    }

    private void details(NoteBook book, NoteBook.NoteList list) {
        LinearLayout head = new LinearLayout(activity);
        Button back = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        back.setText(I18n.t("‹ Listen", "‹ Lists"));
        back.setAllCaps(false);
        back.setOnClickListener(v -> show(OVERVIEW));
        head.addView(back);
        TextView title = Ui.heading(activity, NoteBook.name(list), 20);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button menu = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        menu.setText("⋮");
        menu.setOnClickListener(v -> listMenu(menu, list));
        head.addView(menu);
        head.setGravity(Gravity.CENTER_VERTICAL);
        col.addView(head);

        String newEntry = I18n.t("Neuer Eintrag", "New entry");
        actions.addView(Ui.primaryButton(activity, newEntry, v -> prompt(newEntry, "", text ->
                change(b -> b.addNote(list.id, text, System.currentTimeMillis())))));
        if (book.notes(list.id).isEmpty()) {
            col.addView(Ui.hint(activity, I18n.t("Noch leer.", "Still empty.")));
        }
        for (NoteBook.Note note : book.notes(list.id)) {
            col.addView(noteRow(note));
        }
    }

    private View noteRow(NoteBook.Note note) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        CheckBox box = new CheckBox(activity);
        box.setChecked(note.done);
        box.setOnCheckedChangeListener((b, checked) -> change(book -> book.setDone(note.id, checked)));
        row.addView(box);
        TextView text = Ui.text(activity, note.text, 16);
        if (note.done) {
            text.setPaintFlags(text.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            text.setTextColor(Ui.hintColor(activity));
        }
        text.setOnClickListener(v -> editNote(note));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return row;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(activity);
        Ui.card(activity, row);
        return row;
    }

    private void editNote(NoteBook.Note note) {
        EditText input = input(note.text);
        new AlertDialog.Builder(activity)
                .setTitle(I18n.t("Eintrag", "Entry"))
                .setView(padded(input))
                .setPositiveButton(I18n.t("Speichern", "Save"),
                        (d, w) -> change(b -> b.editNote(note.id, input.getText().toString())))
                .setNeutralButton(I18n.t("Teilen", "Share"), (d, w) -> share(note.text))
                .setNegativeButton(I18n.t("Löschen", "Delete"), (d, w) -> confirm(I18n.t("Eintrag löschen?", "Delete entry?") + "\n\n" + note.text,
                        () -> change(b -> b.removeNote(note.id))))
                .show();
    }

    private void listMenu(View anchor, NoteBook.NoteList list) {
        PopupMenu menu = new PopupMenu(activity, anchor);
        menu.getMenu().add(0, MENU_SHARE, 0, I18n.t("Teilen", "Share"));
        menu.getMenu().add(0, MENU_CLEAR, 0, I18n.t("Abgehakte entfernen", "Remove checked"));
        if (list.id != NoteBook.DEFAULT_LIST) {
            menu.getMenu().add(0, MENU_RENAME, 0, I18n.t("Umbenennen", "Rename"));
            menu.getMenu().add(0, MENU_DELETE, 0, I18n.t("Liste löschen", "Delete list"));
        }
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case MENU_SHARE:
                    share(Notes.load(activity).shareText(list.id));
                    break;
                case MENU_CLEAR:
                    change(b -> b.removeDone(list.id));
                    break;
                case MENU_RENAME:
                    prompt(I18n.t("Liste umbenennen", "Rename list"), list.name, name -> {
                        boolean[] ok = {false};
                        change(b -> ok[0] = b.renameList(list.id, name));
                        if (!ok[0]) {
                            toast(I18n.t("Name leer oder schon vergeben", "Name empty or already taken"));
                        }
                    });
                    break;
                default:
                    confirm(I18n.t("Liste „" + list.name + "“ mit allen Einträgen löschen?",
                            "Delete list “" + list.name + "” with all entries?"), () -> {
                        change(b -> b.removeList(list.id));
                        show(OVERVIEW);
                    });
                    break;
            }
            return true;
        });
        menu.show();
    }

    private void share(String text) {
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        activity.startActivity(Intent.createChooser(send, I18n.t("Teilen", "Share")));
    }

    private EditText input(String text) {
        EditText input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setText(text);
        input.setSelection(text.length());
        return input;
    }

    private View padded(View content) {
        LinearLayout box = new LinearLayout(activity);
        int p = Ui.dp(activity, 20);
        box.setPadding(p, Ui.dp(activity, 8), p, 0);
        box.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void prompt(String title, String text, Consumer<String> done) {
        EditText input = input(text);
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(padded(input))
                .setPositiveButton("OK", (d, w) -> done.accept(input.getText().toString()))
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private void confirm(String message, Runnable action) {
        new AlertDialog.Builder(activity)
                .setMessage(message)
                .setPositiveButton(I18n.t("Löschen", "Delete"), (d, w) -> action.run())
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }
}
