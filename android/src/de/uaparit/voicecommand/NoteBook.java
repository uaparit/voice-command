/*
 * Note lists without Android. Stored as lines "L id name" and
 * "N id list done created text", separated by tabs. The default list always stays
 * and is called "Notes" or "Notizen" depending on the language.
 */

package de.uaparit.voicecommand;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class NoteBook {
    static final int DEFAULT_LIST = 1;
    static final String DEFAULT_NAME = "Notizen";  // stored; defaultName() is shown
    private static final String DEFAULT_NAME_EN = "Notes";
    static final int MAX_NAME_CHARS = 40;

    static final class NoteList {
        final int id;
        String name;

        NoteList(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    static final class Note {
        final int id;
        final int list;
        final long created;
        boolean done;
        String text;

        Note(int id, int list, long created, boolean done, String text) {
            this.id = id;
            this.list = list;
            this.created = created;
            this.done = done;
            this.text = text;
        }
    }

    private final List<NoteList> lists = new ArrayList<>();
    private final List<Note> notes = new ArrayList<>();

    static NoteBook parse(String data) {
        NoteBook book = new NoteBook();
        for (String line : data.split("\n")) {
            String[] p = line.split("\t", -1);
            try {
                if (p.length == 3 && p[0].equals("L")) {
                    book.lists.add(new NoteList(Integer.parseInt(p[1]), p[2]));
                } else if (p.length == 6 && p[0].equals("N")) {
                    book.notes.add(new Note(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Long.parseLong(p[4]),
                            p[3].equals("1"), p[5]));
                }
            } catch (NumberFormatException ignored) {
            }
        }
        if (book.list(DEFAULT_LIST) == null) {
            book.lists.add(0, new NoteList(DEFAULT_LIST, DEFAULT_NAME));
        }
        book.notes.removeIf(n -> book.list(n.list) == null);
        return book;
    }

    String serialize() {
        StringBuilder sb = new StringBuilder();
        for (NoteList l : lists) {
            sb.append("L\t").append(l.id).append('\t').append(l.name).append('\n');
        }
        for (Note n : notes) {
            sb.append("N\t").append(n.id).append('\t').append(n.list).append('\t').append(n.done ? 1 : 0)
              .append('\t').append(n.created).append('\t').append(n.text).append('\n');
        }
        return sb.toString();
    }

    static String clean(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    static String defaultName() {
        return I18n.t(DEFAULT_NAME, DEFAULT_NAME_EN);
    }

    static String name(NoteList list) {
        return list.id == DEFAULT_LIST ? defaultName() : list.name;
    }

    List<NoteList> lists() {
        List<NoteList> result = new ArrayList<>(lists);
        result.sort(Comparator.comparing((NoteList l) -> l.id != DEFAULT_LIST)
                .thenComparing(l -> l.name.toLowerCase(Locale.ROOT)));
        return result;
    }

    NoteList list(int id) {
        for (NoteList l : lists) {
            if (l.id == id) {
                return l;
            }
        }
        return null;
    }

    NoteList listNamed(String name) {
        String n = clean(name);
        if (n.equalsIgnoreCase(DEFAULT_NAME) || n.equalsIgnoreCase(DEFAULT_NAME_EN)) {
            return list(DEFAULT_LIST);
        }
        for (NoteList l : lists) {
            if (l.name.equalsIgnoreCase(n)) {
                return l;
            }
        }
        return null;
    }

    List<Note> notes(int listId) {
        List<Note> result = new ArrayList<>();
        for (Note n : notes) {
            if (n.list == listId) {
                result.add(n);
            }
        }
        result.sort(Comparator.comparing((Note n) -> n.done).thenComparingLong(n -> n.created)
                .thenComparingInt(n -> n.id));
        return result;
    }

    Note note(int id) {
        for (Note n : notes) {
            if (n.id == id) {
                return n;
            }
        }
        return null;
    }

    int openCount(int listId) {
        int count = 0;
        for (Note n : notes) {
            if (n.list == listId && !n.done) {
                count++;
            }
        }
        return count;
    }

    Note addNote(int listId, String text, long now) {
        String t = clean(text);
        if (t.isEmpty() || list(listId) == null) {
            return null;
        }
        int id = 1;
        for (Note n : notes) {
            id = Math.max(id, n.id + 1);
        }
        Note note = new Note(id, listId, now, false, t);
        notes.add(note);
        return note;
    }

    NoteList addList(String name) {
        String n = cleanName(name);
        if (n.isEmpty() || listNamed(n) != null) {
            return null;
        }
        int id = DEFAULT_LIST + 1;
        for (NoteList l : lists) {
            id = Math.max(id, l.id + 1);
        }
        NoteList list = new NoteList(id, n);
        lists.add(list);
        return list;
    }

    /** No colon: the watch splits the preview at the first ": ". */
    static String cleanName(String name) {
        String n = clean(name.replace(':', ' ')).replaceAll("[.!?]+$", "");
        if (n.length() > MAX_NAME_CHARS) {
            n = n.substring(0, MAX_NAME_CHARS).trim();
        }
        return n.isEmpty() ? n : Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    boolean renameList(int id, String name) {
        NoteList list = list(id);
        String n = cleanName(name);
        NoteList same = listNamed(n);
        if (list == null || n.isEmpty() || (same != null && same != list)) {
            return false;
        }
        list.name = n;
        return true;
    }

    boolean removeList(int id) {
        if (id == DEFAULT_LIST || !lists.removeIf(l -> l.id == id)) {
            return false;
        }
        notes.removeIf(n -> n.list == id);
        return true;
    }

    boolean editNote(int id, String text) {
        Note n = note(id);
        String t = clean(text);
        if (n == null || t.isEmpty()) {
            return false;
        }
        n.text = t;
        return true;
    }

    void setDone(int id, boolean done) {
        Note n = note(id);
        if (n != null) {
            n.done = done;
        }
    }

    void removeNote(int id) {
        notes.removeIf(n -> n.id == id);
    }

    void removeDone(int listId) {
        notes.removeIf(n -> n.list == listId && n.done);
    }

    String shareText(int listId) {
        StringBuilder sb = new StringBuilder(name(list(listId))).append(':');
        for (Note n : notes(listId)) {
            sb.append('\n').append(n.done ? "☑ " : "☐ ").append(n.text);
        }
        return sb.toString();
    }

    List<String> listNames() {
        List<String> names = new ArrayList<>();
        for (NoteList l : lists) {
            names.add(name(l));
        }
        return names;
    }
}
