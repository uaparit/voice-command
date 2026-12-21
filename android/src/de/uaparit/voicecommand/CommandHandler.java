/*
 * Understands the spoken text (German and English) and returns a command:
 * call, SMS, Signal, note, new list, find my phone, flashlight. Executes nothing itself.
 * Contacts and list names are matched tolerantly (endings, one typo).
 * No Android, tested in LogicTest.
 */

package de.uaparit.voicecommand;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CommandHandler {

    public enum Kind {
        CALL, CALL_ASK, SMS, SIGNAL, FIND_PHONE, NOTE, NEW_LIST, FLASHLIGHT_ON, FLASHLIGHT_OFF,
        UNKNOWN, NO_CONTACT, NO_MESSAGE, NO_NOTE_TEXT, NO_LIST, NO_LIST_NAME, LIST_EXISTS, OTHER_MESSENGER
    }

    public static final class Command {
        public final Kind kind;
        public final String name;
        public final String number;
        public final String message;  // SMS, Signal, note; for OTHER_MESSENGER its name

        Command(Kind kind, String name, String number, String message) {
            this.kind = kind;
            this.name = name;
            this.number = number;
            this.message = message;
        }
    }

    private static final Pattern WORD = Pattern.compile("[a-zäöüß0-9'’]+");
    private static final List<String> CALL_WORDS = Arrays.asList("ruf", "rufe", "rufen", "ruft", "anrufen", "call");
    // Calls and ringing run without confirmation: so only these words besides name and command
    private static final List<String> CALL_FILLERS = Arrays.asList(
            "an", "bitte", "please", "mal", "kurz", "jetzt", "noch", "die", "den", "der", "dem", "the",
            "mein", "meine", "meinen", "meiner", "meinem", "my", "hey", "ok", "okay", "ich", "möchte", "will",
            "kannst", "du", "can", "could", "you", "now");
    private static final List<String> PHONE_WORDS = Arrays.asList(
            "handy", "telefon", "smartphone", "mobiltelefon", "phone", "cell", "cellphone", "mobile");
    private static final List<String> FIND_WORDS = Arrays.asList(
            "such", "suche", "suchen", "find", "finde", "finden", "klingel", "klingeln", "wo", "where", "where's",
            "ring", "orte", "orten", "verlegt", "locate", "ping", "lost");
    // Flashlight: only these words besides on/off and fillers, so it runs without confirmation
    private static final List<String> LIGHT_WORDS = Arrays.asList(
            "taschenlampe", "taschenlicht", "lampe", "licht", "flashlight", "torch", "flash", "light");
    private static final List<String> LIGHT_ON = Arrays.asList(
            "an", "ein", "anmachen", "anschalten", "einschalten", "on", "enable");
    private static final List<String> LIGHT_OFF = Arrays.asList(
            "aus", "ausmachen", "ausschalten", "abschalten", "off", "disable");
    private static final List<String> LIGHT_FILLERS = Arrays.asList(
            "mach", "mache", "schalt", "schalte", "turn", "die", "das", "the", "bitte", "please", "mal", "jetzt",
            "now", "mein", "meine", "my", "kannst", "du", "can", "could", "you", "hey", "ok", "okay");
    // "nicht"/"can't" only here: "Ich finde mein Handy nicht", "I can't find my phone"
    private static final List<String> FIND_FILLERS = Arrays.asList(
            "ist", "is", "lass", "lassen", "mein", "meine", "my", "das", "the", "bitte", "please", "mal", "ich",
            "kannst", "du", "hey", "ok", "okay", "nicht", "hab", "habe", "i", "i've", "have", "can't", "cannot",
            "can", "you", "make");
    private static final List<String> SMS_WORDS = Arrays.asList(
            "schreib", "schreibe", "schreibt", "sms", "nachricht", "schick", "schicke", "sende",
            "text", "message", "send");
    // Only as the first word, otherwise "Ruf Mama an und sag Hallo" becomes an SMS
    private static final List<String> SAY_WORDS = Arrays.asList(
            "sag", "sage", "antworte", "antwort", "tell", "reply");
    private static final List<String> MESSENGERS = Arrays.asList(
            "WhatsApp", "Telegram", "Threema", "iMessage", "Messenger", "Instagram");
    // "and": dictation sometimes hears German "an" as "and"
    private static final List<String> HEAD = Arrays.asList(
            "signal", "an", "and", "to", "for", "für", "a", "ein", "eine", "einen", "per", "über", "ueber",
            "via", "mit", "on", "bitte", "please", "mal", "kurz", "noch", "jetzt", "hey", "ok", "okay",
            "mein", "meine", "meiner", "meinem", "meinen", "my", "the", "die", "der", "dem", "den");
    private static final List<String> FILLERS = Arrays.asList("dass", "das", "that", "saying");
    static final List<String> PRONOUNS = Arrays.asList("ich", "wir", "du", "er", "sie", "es", "ihr");

    private static final List<String> NEW_WORDS = Arrays.asList("neue", "neu", "new", "eine", "a", "leg", "lege");
    private static final List<String> CREATE_LEADS = Arrays.asList(
            "erstell", "erstelle", "mach", "mache", "create", "make", "start", "add");
    private static final List<String> CREATE_WORDS = Arrays.asList(
            "an", "anlegen", "erstellen", "machen", "create", "namens", "named", "called", "for");
    private static final Pattern NAME_LEAD = Pattern.compile(
            "(?iu)^(mit dem namen|die heißt|die heisst|with the name|the|die|der|das|den)\s+");
    private static final List<String> LIST_WORDS = Arrays.asList("liste", "list");
    private static final List<String> NOTE_LEADS = Arrays.asList(
            "neue", "eine", "mach", "mache", "schreib", "schreibe",
            "new", "a", "take", "make", "add", "write", "create");
    private static final String[][] NOTE_PHRASES = {
        {"notier"}, {"notiere"}, {"schreib", "auf"}, {"schreibe", "auf"}, {"merk", "dir"}, {"merke", "dir"},
        {"jot", "down"}, {"note", "down"}, {"write", "down"},
    };
    private static final List<String> INTO_WORDS = Arrays.asList("in", "into");
    private static final List<String> LIST_ARTICLES = Arrays.asList(
            "die", "der", "den", "meine", "meiner", "my", "the", "liste", "list");

    private final Map<String, String> contacts;  // lower-case name -> number
    private final List<String> lists;

    public CommandHandler(Map<String, String> contacts) {
        this(contacts, Arrays.asList(NoteBook.defaultName()));
    }

    public CommandHandler(Map<String, String> contacts, List<String> lists) {
        this.contacts = contacts;
        this.lists = lists;
    }

    public static Map<String, String> parseContacts(String text) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Contacts.Entry e : Contacts.parse(text)) {
            result.put(lower(e.name), e.number.replaceAll("[ /()-]", ""));
        }
        return result;
    }

    /** Char by char: same length as text, so positions also apply to the original. */
    static String lower(String text) {
        char[] chars = text.toCharArray();
        for (int i = 0; i < chars.length; i++) {
            chars[i] = Character.toLowerCase(chars[i]);
        }
        return new String(chars);
    }

    static List<String> words(String text) {
        List<String> result = new ArrayList<>();
        Matcher m = WORD.matcher(lower(text));
        while (m.find()) {
            result.add(m.group().replace('’', '\''));
        }
        return result;
    }

    public Command parse(String text) {
        List<String> w = words(text);
        int newList = newListEnd(w);
        if (newList > 0) {
            return newList(text, newList);
        }
        int note = noteEnd(w);
        if (note > 0) {
            return note(text, w, note);
        }
        if (isFindPhone(w)) {
            return new Command(Kind.FIND_PHONE, null, null, null);
        }
        Boolean light = flashlight(w);
        if (light != null) {
            return new Command(light ? Kind.FLASHLIGHT_ON : Kind.FLASHLIGHT_OFF, null, null, null);
        }
        boolean signal = w.contains("signal");
        if (signal || hasSmsWord(w) || messengerAt(w, 0) != null) {
            Match match = findRecipient(w);
            String messenger = messengerAt(w, 0);
            if (messenger == null && match != null && !colonAfter(text, match.end)) {
                messenger = messengerAt(w, match.end);
            }
            if (messenger != null) {
                return new Command(Kind.OTHER_MESSENGER, null, null, messenger);
            }
            if (match == null) {
                return new Command(Kind.NO_CONTACT, null, null, null);
            }
            Map.Entry<String, String> contact = match.contact;
            String message = messageAfter(text, match.end);
            if (message.isEmpty()) {
                return new Command(Kind.NO_MESSAGE, title(contact.getKey()), contact.getValue(), null);
            }
            boolean viaSignal = signal && (!hasSmsWord(w) || mentionsSignal(w, match.end));
            return new Command(viaSignal ? Kind.SIGNAL : Kind.SMS, title(contact.getKey()), contact.getValue(), message);
        }

        if (w.stream().noneMatch(CALL_WORDS::contains)) {
            return new Command(Kind.UNKNOWN, null, null, null);
        }
        Map.Entry<String, String> contact = findContact(w, true);
        boolean sure = contact != null;
        if (!sure) {
            contact = findContact(w, false);
        }
        if (contact == null) {
            return new Command(Kind.NO_CONTACT, null, null, null);
        }
        if (!onlyCallWords(w, contact.getKey())) {
            return new Command(Kind.UNKNOWN, null, null, null);
        }
        // Only a similar name ("Markt" for Mark): ask first instead of calling the wrong person
        return new Command(sure ? Kind.CALL : Kind.CALL_ASK, title(contact.getKey()), contact.getValue(), null);
    }

    /**
     * Two-step target: only kind and recipient, the message may be missing. SMS/Signal keep their
     * kind even without a message (parse() returns NO_MESSAGE there); a note without text becomes
     * a NOTE target. Everything else (calls, find my phone, lists, errors) is left to parse().
     */
    public Command parseTarget(String text) {
        List<String> w = words(text);
        if (newListEnd(w) > 0) {
            return parse(text);  // a list has no separate content: single-step
        }
        int note = noteEnd(w);
        if (note > 0) {
            Command c = note(text, w, note);
            return c.kind == Kind.NO_NOTE_TEXT ? new Command(Kind.NOTE, c.name, null, null) : c;
        }
        boolean signal = w.contains("signal");
        if (signal || hasSmsWord(w) || messengerAt(w, 0) != null) {
            Match match = findRecipient(w);
            String messenger = messengerAt(w, 0);
            if (messenger == null && match != null && !colonAfter(text, match.end)) {
                messenger = messengerAt(w, match.end);
            }
            if (messenger != null) {
                return new Command(Kind.OTHER_MESSENGER, null, null, messenger);
            }
            if (match == null) {
                return new Command(Kind.NO_CONTACT, null, null, null);
            }
            Map.Entry<String, String> contact = match.contact;
            String message = messageAfter(text, match.end);
            boolean viaSignal = signal && (!hasSmsWord(w) || mentionsSignal(w, match.end));
            return new Command(viaSignal ? Kind.SIGNAL : Kind.SMS, title(contact.getKey()), contact.getValue(),
                    message.isEmpty() ? null : message);
        }
        return parse(text);  // calls, find my phone, unknown
    }

    private Command newList(String text, int end) {
        String name = NoteBook.cleanName(NAME_LEAD.matcher(messageAfter(text, end)).replaceFirst(""));
        if (name.isEmpty()) {
            return new Command(Kind.NO_LIST_NAME, null, null, null);
        }
        List<String> nameWords = words(name);
        ListMatch existing = findList(nameWords, 0);
        if (existing != null && existing.end == nameWords.size()) {
            return new Command(Kind.LIST_EXISTS, existing.name, null, null);
        }
        return new Command(Kind.NEW_LIST, name, null, null);
    }

    private Command note(String text, List<String> w, int end) {
        String list = NoteBook.defaultName();
        if (end < w.size() && INTO_WORDS.contains(w.get(end))) {
            int start = end + 1;
            while (start < w.size() && LIST_ARTICLES.contains(w.get(start))) {
                start++;
            }
            ListMatch match = findList(w, start);
            if (match == null && namesList(text, end + 1)) {
                return new Command(Kind.NO_LIST, null, null, null);
            }
            if (match == null) {
                // "Notiz in zwei Wochen Reifen wechseln" is text
                String message = messageAfter(text, end);
                return new Command(Kind.NOTE, list, null, message);
            }
            list = match.name;
            end = match.end;
            if (end < w.size() && LIST_WORDS.contains(w.get(end))) {
                end++;
            }
        }
        String message = messageAfter(text, end);
        return message.isEmpty() ? new Command(Kind.NO_NOTE_TEXT, list, null, null)
                : new Command(Kind.NOTE, list, null, message);
    }

    private static boolean colonAfter(String text, int wordEnd) {
        return rawAfter(text, wordEnd).trim().startsWith(":");
    }

    private static String rawAfter(String text, int wordEnd) {
        Matcher m = WORD.matcher(lower(text));
        for (int i = 0; i < wordEnd; i++) {
            if (!m.find()) {
                return "";
            }
        }
        return text.substring(wordEnd == 0 ? 0 : m.end());
    }

    /** "In Urlaub: …": at most three words before the colon, so clearly a list name. */
    private static boolean namesList(String text, int wordEnd) {
        String rest = rawAfter(text, wordEnd);
        int colon = rest.indexOf(':');
        return colon >= 0 && words(rest.substring(0, colon)).size() <= 3;
    }

    static int newListEnd(List<String> w) {
        int i = 0;
        boolean create = false;
        if (!w.isEmpty() && CREATE_LEADS.contains(w.get(0))) {
            create = true;
            i++;
        }
        int leads = i;
        while (i < w.size() && i < leads + 2 && NEW_WORDS.contains(w.get(i))) {
            create |= !w.get(i).equals("eine") && !w.get(i).equals("a");
            i++;
        }
        if (i >= w.size() || !LIST_WORDS.contains(w.get(i))) {
            return 0;
        }
        i++;
        while (i < w.size() && CREATE_WORDS.contains(w.get(i))) {
            create = true;
            i++;
        }
        return create ? i : 0;
    }

    private static final class ListMatch {
        final String name;
        final int end;

        ListMatch(String name, int end) {
            this.name = name;
            this.end = end;
        }
    }

    private ListMatch findList(List<String> w, int start) {
        ListMatch found = null;
        for (String name : lists) {
            List<String> parts = words(name);
            if (parts.isEmpty() || start + parts.size() > w.size()) {
                continue;
            }
            boolean all = true;
            for (int i = 0; i < parts.size() && all; i++) {
                all = sameListWord(parts.get(i), w.get(start + i));
            }
            if (all && (found == null || start + parts.size() > found.end)) {
                found = new ListMatch(name, start + parts.size());
            }
        }
        return found;
    }

    static boolean sameListWord(String a, String b) {
        String x = stem(a);
        String y = stem(b);
        return x.equals(y) || similar(x, y) || similar(y, x);
    }

    static String stem(String word) {
        String s = word;
        for (String suffix : LIST_WORDS) {
            if (s.endsWith(suffix) && s.length() >= suffix.length() + 3) {
                s = s.substring(0, s.length() - suffix.length());
                break;
            }
        }
        for (String suffix : new String[] {"en", "s", "n", "e"}) {
            if (s.endsWith(suffix) && s.length() >= suffix.length() + 3) {
                return s.substring(0, s.length() - suffix.length());
            }
        }
        return s;
    }

    private static boolean hasSmsWord(List<String> w) {
        return !w.isEmpty() && SAY_WORDS.contains(w.get(0)) || w.stream().anyMatch(SMS_WORDS::contains);
    }

    private static boolean isSmsWord(List<String> w, int i) {
        return SMS_WORDS.contains(w.get(i)) || i == 0 && SAY_WORDS.contains(w.get(i));
    }

    private static String messengerAt(List<String> w, int from) {
        for (int i = from; i < w.size(); i++) {
            for (String name : MESSENGERS) {
                if (w.get(i).equals(lower(name))) {
                    return name;
                }
            }
            if (!isHead(w.get(i)) && !isSmsWord(w, i)) {
                return null;
            }
        }
        return null;
    }

    /** "Signal" in the command, not only in the message ("SMS an Lisa: Das Signal ist schlecht"). */
    private static boolean mentionsSignal(List<String> w, int recipientEnd) {
        if (w.subList(0, recipientEnd).contains("signal")) {
            return true;
        }
        for (int i = recipientEnd; i < w.size() && isHead(w.get(i)); i++) {
            if (w.get(i).equals("signal")) {
                return true;
            }
        }
        return false;
    }

    private static boolean onlyCallWords(List<String> w, String name) {
        List<String> rest = new ArrayList<>(w);
        for (String part : name.split("\\s+")) {
            int i = 0;
            while (i < rest.size() && !rest.get(i).equals(part) && !similar(part, rest.get(i))) {
                i++;
            }
            if (i < rest.size()) {
                rest.remove(i);
            }
        }
        return rest.stream().allMatch(x -> CALL_WORDS.contains(x) || CALL_FILLERS.contains(x));
    }

    static int noteEnd(List<String> w) {
        for (String[] phrase : NOTE_PHRASES) {
            if (w.size() >= phrase.length && w.subList(0, phrase.length).equals(Arrays.asList(phrase))) {
                return phrase.length;
            }
        }
        int i = 0;
        while (i < w.size() && NOTE_LEADS.contains(w.get(i))) {
            i++;
        }
        if (i >= w.size() || i > 3 || !(w.get(i).equals("notiz") || w.get(i).equals("note"))) {
            return 0;
        }
        i++;
        if (i < w.size() && (w.get(i).equals("aufnehmen") || w.get(i).equals("machen"))) {
            i++;
        } else if (i + 1 < w.size() && w.get(i).equals("to") && w.get(i + 1).equals("self")) {
            i += 2;
        }
        return i;
    }

    /** on/off for a flashlight command, else null (only light + on/off + fillers, nothing else). */
    static Boolean flashlight(List<String> w) {
        boolean light = false;
        Boolean on = null;
        for (String x : w) {
            if (LIGHT_WORDS.contains(x)) {
                light = true;
            } else if (LIGHT_ON.contains(x)) {
                on = true;
            } else if (LIGHT_OFF.contains(x)) {
                on = false;
            } else if (!LIGHT_FILLERS.contains(x)) {
                return null;
            }
        }
        return light && on != null ? on : null;
    }

    static boolean isFindPhone(List<String> w) {
        boolean phone = false;
        boolean find = false;
        for (String x : w) {
            if (PHONE_WORDS.contains(x)) {
                phone = true;
            } else if (FIND_WORDS.contains(x)) {
                find = true;
            } else if (!FIND_FILLERS.contains(x)) {
                return false;
            }
        }
        return phone && find;
    }

    private static final class Match {
        final Map.Entry<String, String> contact;
        final int end;

        Match(Map.Entry<String, String> contact, int end) {
            this.contact = contact;
            this.end = end;
        }
    }

    /** Exact: longest name wins; tolerant: only if exactly one contact matches. */
    private Map.Entry<String, String> findContact(List<String> w, boolean exact) {
        Map.Entry<String, String> found = null;
        int count = 0;
        int foundParts = 0;
        for (Map.Entry<String, String> e : contacts.entrySet()) {
            String[] parts = e.getKey().split("\\s+");
            boolean all = true;
            for (String part : parts) {
                boolean seen = false;
                for (String word : w) {
                    if (exact ? word.equals(part) : similar(part, word)) {
                        seen = true;
                        break;
                    }
                }
                if (!seen) {
                    all = false;
                    break;
                }
            }
            if (all && (!exact || parts.length > foundParts)) {
                found = e;
                foundParts = parts.length;
                count++;
            }
        }
        return exact || count == 1 ? found : null;
    }

    /** Name right after or before the command, so words of the message never become recipients. */
    private Match findRecipient(List<String> w) {
        int command = 0;
        while (command < w.size() && !isSmsWord(w, command) && !w.get(command).equals("signal")) {
            command++;
        }
        int from = command + 1;
        int to = from;
        while (to < w.size() && isHead(w.get(to))) {
            to++;
        }
        for (int i = 0; i < command; i++) {
            if (!isHead(w.get(i))) {
                from = 0;
                to = command - 1;
                break;
            }
        }
        for (boolean exact : new boolean[] {true, false}) {
            Match found = null;
            int count = 0;
            int foundParts = 0;
            for (Map.Entry<String, String> e : contacts.entrySet()) {
                String[] parts = e.getKey().split("\\s+");
                for (int start = from; start <= to; start++) {
                    if (matchesAt(w, start, parts, exact)) {
                        if (!exact || parts.length > foundParts) {
                            found = new Match(e, start + parts.length);
                            foundParts = parts.length;
                            count++;
                        }
                        break;
                    }
                }
            }
            if (exact ? found != null : count == 1) {
                return found;
            }
        }
        return null;
    }

    private static boolean isHead(String word) {
        return HEAD.contains(word) || SMS_WORDS.contains(word);
    }

    private static boolean matchesAt(List<String> w, int start, String[] parts, boolean exact) {
        if (start + parts.length > w.size()) {
            return false;
        }
        for (int i = 0; i < parts.length; i++) {
            String word = w.get(start + i);
            if (exact ? !word.equals(parts[i]) : !similar(parts[i], word)) {
                return false;
            }
        }
        return true;
    }

    /** Up to 2 appended letters; from 6 letters also one differing. */
    static boolean similar(String name, String word) {
        if (name.length() < 4) {
            return false;
        }
        if (word.startsWith(name) && word.length() - name.length() <= 2) {
            return true;
        }
        return name.length() >= 6 && distance(name, word) <= 1;
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    static String messageAfter(String text, int wordEnd) {
        String rest = rawAfter(text, wordEnd);
        String before;
        do {
            before = rest;
            rest = rest.replaceFirst("^[\\s,:;.!?-]+", "")
                       .replaceFirst("(?iu)^(per|über|ueber|via|on|over|with|mit|auf)\\s+signal(?![\\p{L}0-9])", "")
                       .replaceFirst("(?iu)^(eine |a )?(signal[- ]?)?(sms|nachricht|message|text)(?![\\p{L}0-9])", "")
                       .replaceFirst("(?iu)^signal(?![\\p{L}0-9])", "");
        } while (!rest.equals(before));
        String[] tokens = rest.split("\\s+", 2);
        boolean subordinate = false;
        boolean misspeltDass = tokens[0].equalsIgnoreCase("das") && tokens.length > 1
                && PRONOUNS.contains(tokens[1].split("\\s+")[0].toLowerCase(Locale.GERMAN));
        if (misspeltDass || (!tokens[0].equalsIgnoreCase("das") && FILLERS.contains(tokens[0].toLowerCase(Locale.GERMAN)))) {
            subordinate = misspeltDass || tokens[0].equalsIgnoreCase("dass");
            rest = tokens.length > 1 ? tokens[1] : "";
        }
        rest = rest.trim();
        if (subordinate) {
            rest = verbSecond(rest);
        }
        if (rest.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(rest.charAt(0)) + rest.substring(1);
    }

    /** "ich zehn Minuten später komme." -> "ich komme zehn Minuten später." */
    static String verbSecond(String clause) {
        Matcher end = Pattern.compile("^(.*?)([.!?]*)$").matcher(clause.trim());
        if (!end.matches()) {
            return clause;
        }
        String[] w = end.group(1).split("\\s+");
        if (w.length < 3 || !PRONOUNS.contains(w[0].toLowerCase(Locale.GERMAN))) {
            return clause;
        }
        StringBuilder sb = new StringBuilder(w[0]).append(' ').append(w[w.length - 1]);
        for (int i = 1; i < w.length - 1; i++) {
            sb.append(' ').append(w[i]);
        }
        return sb.append(end.group(2).isEmpty() ? "." : end.group(2)).toString();
    }

    public static String toE164(String number, String countryCode) {
        String n = number.replaceAll("[ /()-]", "");
        if (n.startsWith("00")) {
            n = "+" + n.substring(2);
        } else if (n.startsWith("0")) {
            String cc = countryCode.trim();
            n = (cc.startsWith("+") ? cc : "+" + cc) + n.substring(1);
        }
        return n.matches("\\+[1-9][0-9]{6,14}") ? n : null;
    }

    static String title(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.split("\\s+")) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }
}
