/*
 * Note lists in the app's preferences (NoteBook); service and UI access them
 * at the same time, hence synchronized.
 */

package de.uaparit.voicecommand;

import android.content.Context;

import java.util.List;
import java.util.function.Consumer;

final class Notes {
    private Notes() {
    }

    static synchronized NoteBook load(Context context) {
        return NoteBook.parse(new Prefs(context).notes());
    }

    static synchronized void change(Context context, Consumer<NoteBook> change) {
        NoteBook book = load(context);
        change.accept(book);
        new Prefs(context).saveNotes(book.serialize());
    }

    static synchronized List<String> listNames(Context context) {
        return load(context).listNames();
    }

    static synchronized String add(Context context, String listName, String text) {
        NoteBook book = load(context);
        NoteBook.NoteList list = book.listNamed(listName);
        if (list == null) {
            return I18n.t("Liste unbekannt", "Unknown list");
        }
        if (book.addNote(list.id, text, System.currentTimeMillis()) == null) {
            return I18n.t("Kein Text für die Notiz", "No text for the note");
        }
        new Prefs(context).saveNotes(book.serialize());
        return null;
    }

    static synchronized String addList(Context context, String name) {
        NoteBook book = load(context);
        if (book.addList(name) == null) {
            return I18n.t("Liste gibt es schon", "List already exists");
        }
        new Prefs(context).saveNotes(book.serialize());
        return null;
    }
}
