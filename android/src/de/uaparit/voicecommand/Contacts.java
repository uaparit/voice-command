/*
 * Contact list as text, one line per contact ("Mom = +1 555 0100"):
 * read, write, clean up names and numbers. No Android.
 */

package de.uaparit.voicecommand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Contacts {

    public static final class Entry {
        public final String name;
        public final String number;

        public Entry(String name, String number) {
            this.name = name;
            this.number = number;
        }
    }

    private static final Pattern LINE = Pattern.compile("^\\s*(.+?)\\s*[=:]\\s*(\\+?[0-9][0-9 /()-]*)\\s*$");

    private Contacts() {
    }

    public static List<Entry> parse(String text) {
        List<Entry> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        for (String line : text.split("\n")) {
            Matcher m = LINE.matcher(line);
            if (m.matches()) {
                result.add(new Entry(m.group(1).trim(), m.group(2).trim()));
            }
        }
        return result;
    }

    public static String format(List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : entries) {
            sb.append(e.name).append(" = ").append(e.number).append('\n');
        }
        return sb.toString();
    }

    public static String cleanName(String name) {
        return name == null ? "" : name.replaceAll("[=:\\r\\n]", " ").replaceAll("\\s+", " ").trim();
    }

    public static String cleanNumber(String number) {
        if (number == null) {
            return "";
        }
        String n = number.trim();
        boolean plus = n.startsWith("+");
        n = n.replaceAll("[^0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (n.replace(" ", "").length() < 3) {
            return "";
        }
        return plus ? "+" + n : n;
    }

    public static int indexOfName(List<Entry> entries, String name, int ignore) {
        for (int i = 0; i < entries.size(); i++) {
            if (i != ignore && entries.get(i).name.toLowerCase(Locale.GERMAN).equals(name.toLowerCase(Locale.GERMAN))) {
                return i;
            }
        }
        return -1;
    }
}
