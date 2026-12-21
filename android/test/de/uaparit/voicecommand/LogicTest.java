/*
 * Tests of the Android-free parts on the PC (own main, no JUnit):
 * commands, reminders, contacts, notes, HTTP server with login.
 * Run: android/test.sh
 */

package de.uaparit.voicecommand;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class LogicTest {
    static int failed = 0;
    static long now = 1_000_000;
    static final String KEY = "testschluessel";
    static String signKey = KEY;
    static String language = "de";
    static String options;
    static String lastHeader;

    static void check(String name, Object got, Object want) {
        boolean ok = want.equals(got);
        System.out.println((ok ? "ok    " : "FAIL  ") + name + " -> " + got + (ok ? "" : "   (expected " + want + ")"));
        if (!ok) failed++;
    }

    static String parse(CommandHandler h, String text) {
        CommandHandler.Command c = h.parse(text);
        switch (c.kind) {
            case CALL: return "CALL " + c.name + " " + c.number;
            case CALL_ASK: return "CALL_ASK " + c.name + " " + c.number;
            case OTHER_MESSENGER: return "OTHER_MESSENGER " + c.message;
            case SMS: return "SMS " + c.name + ": " + c.message;
            case SIGNAL: return "SIGNAL " + c.name + ": " + c.message;
            case NOTE: return "NOTE " + c.name + ": " + c.message;
            case NEW_LIST: return "NEW_LIST " + c.name;
            case LIST_EXISTS: return "LIST_EXISTS " + c.name;
            default: return c.kind.toString();
        }
    }

    static String remind(String text, LocalDateTime t) {
        ReminderParser.Result r = ReminderParser.parse(text, t);
        if (r == null) return "kein Befehl";
        return r.error != null ? r.error : r.when + " " + r.text;
    }

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.GERMANY);
        Map<String, String> contacts = CommandHandler.parseContacts(
                "Mama = +49 170 1234567\nPapa: 0171/7654321\n\nTante Erika = 030 123\nLisa = 0172 1111\nkaputt ohne Nummer\n"
                + "Kartoffel = 0173 2222\nMaximilian = 0174 3333\nNotiz = 0175 4444\n");
        check("Kontakte gelesen", contacts.toString(),
                "{mama=+491701234567, papa=01717654321, tante erika=030123, lisa=01721111, kartoffel=01732222, maximilian=01743333, notiz=01754444}");
        CommandHandler h = new CommandHandler(contacts);

        System.out.println("-- Watch app options");
        RequestOptions o = RequestOptions.parse(" confirm-calls , reminder-ringtone");
        check("beide Optionen", o.confirmCalls + " " + o.reminderSound, "true ringtone");
        o = RequestOptions.parse("reminder-alarm");
        check("Wecker, ohne Bestätigung", o.confirmCalls + " " + o.reminderSound, "false alarm");
        check("Handy still", RequestOptions.parse("reminder-silent").reminderSound, "silent");
        o = RequestOptions.parse(null);
        check("alte Uhr-App: nichts bekannt", o.confirmCalls + " " + o.reminderSound, "false null");
        check("Unbekanntes zählt nicht", RequestOptions.parse("confirm-calls-x,").confirmCalls, false);

        System.out.println("-- Reminders on the watch");
        check("auf dem Handy egal", CommandProcessor.watchReminderError(null, 0) == null, true);
        List<Long> times = new java.util.ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            times.add(i * 3_600_000L);
        }
        check("8. geht", CommandProcessor.watchReminderError(times, 10 * 3_600_000L) == null, true);
        check("gleiche Minute", CommandProcessor.watchReminderError(times, 3_600_000L + 59_000),
                "Zeit schon belegt");
        check("eine Minute Abstand geht", CommandProcessor.watchReminderError(times, 3_600_000L + 60_000) == null, true);
        times.add(9 * 3_600_000L);
        check("9. abgelehnt", CommandProcessor.watchReminderError(times, 10 * 3_600_000L),
                "Maximum erreicht (8)");

        System.out.println("-- Contacts tab");
        List<Contacts.Entry> list = Contacts.parse(
                "Mama = +49 170 1234567\nkaputt ohne Nummer\nTante Erika: 030 123\n");
        check("Liste gelesen", list.size() + " " + list.get(1).name + " " + list.get(1).number, "2 Tante Erika 030 123");
        list.add(new Contacts.Entry(Contacts.cleanName(" Lisa = Müller:\n"), Contacts.cleanNumber("0172/111-22.33")));
        String stored = Contacts.format(list);
        check("zurückgeschrieben", stored, "Mama = +49 170 1234567\nTante Erika = 030 123\nLisa Müller = 0172 111 22 33\n");
        check("wieder erkennbar", CommandHandler.parseContacts(stored).toString(),
                "{mama=+491701234567, tante erika=030123, lisa müller=01721112233}");
        check("Nummer mit +", Contacts.cleanNumber("+49 (170) 1234567"), "+49 170 1234567");
        check("keine Nummer", Contacts.cleanNumber("**"), "");
        check("Name doppelt", Contacts.indexOfName(list, "MAMA", -1), 0);
        check("eigener Eintrag zählt nicht", Contacts.indexOfName(list, "Mama", 0), -1);

        System.out.println("-- Calls");
        String[][] calls = {
            {"Rufe Mama an.", "CALL Mama +491701234567"},
            {"Ruf die Mama an", "CALL Mama +491701234567"},
            {"Rufen Mama an.", "CALL Mama +491701234567"},
            {"Bitte Papa anrufen", "CALL Papa 01717654321"},
            {"Move from Mama an.", "UNKNOWN"},
            {"Kannst du Mama anrufen", "CALL Mama +491701234567"},
            {"Kannst du bitte Mama anrufen", "CALL Mama +491701234567"},
            {"Could you please call Papa", "CALL Papa 01717654321"},
            {"Can you call Papa now", "CALL Papa 01717654321"},
            {"Could you maybe call Papa", "UNKNOWN"},
            {"Bei Mama kommt das Paket morgen an", "UNKNOWN"},
            {"Lisa kommt gegen acht an", "UNKNOWN"},
            {"Wir rufen Mama nicht", "UNKNOWN"},
            {"Mama anrufen ist blöd", "UNKNOWN"},
            {"Ruf Mama und Lisa an", "UNKNOWN"},
            {"Ruf Tante Erika an", "CALL Tante Erika 030123"},
            {"Call Mama.", "CALL Mama +491701234567"},
            {"Call mom", "NO_CONTACT"},
            {"Ruf Oma an", "NO_CONTACT"},
            {"Wie spät ist es?", "UNKNOWN"},
        };
        for (String[] c : calls) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);
        for (String annas : new String[] {"Anna = 01\nAnna Schmidt = 02\n", "Anna Schmidt = 02\nAnna = 01\n"}) {
            CommandHandler a = new CommandHandler(CommandHandler.parseContacts(annas));
            check("Anna Schmidt vor Anna", parse(a, "Ruf Anna Schmidt an"), "CALL Anna Schmidt 02");
            check("Anna allein", parse(a, "Ruf Anna an"), "CALL Anna 01");
        }

        System.out.println("-- SMS");
        String[][] sms = {
            {"Schreib Lisa, dass ich zehn Minuten später komme.", "SMS Lisa: Ich komme zehn Minuten später."},
            {"Schreibt Lisa, das ich gleich da bin", "SMS Lisa: Ich bin gleich da."},
            {"SMS an Mama: Bin gleich da.", "SMS Mama: Bin gleich da."},
            {"Schick Papa eine Nachricht: Wir treffen uns um acht", "SMS Papa: Wir treffen uns um acht"},
            {"Send Lisa a message: on my way", "SMS Lisa: On my way"},
            {"Nachricht an Papa, wir treffen uns um acht.", "SMS Papa: Wir treffen uns um acht."},
            {"Text Lisa I'm running late.", "SMS Lisa: I'm running late."},
            {"Send a message to Lisa saying I'll be there at five.", "SMS Lisa: I'll be there at five."},
            {"Schreib Oma, dass ich komme", "NO_CONTACT"},
            {"Schreib Lisa", "NO_MESSAGE"},
        };
        for (String[] c : sms) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);

        System.out.println("-- Signal");
        String[][] signal = {
            {"Signal and Lisa Hallo Welt", "SIGNAL Lisa: Hallo Welt"},
            {"SMS and Mama: Bin gleich da", "SMS Mama: Bin gleich da"},
            {"Signal an Lisa: Bin gleich da.", "SIGNAL Lisa: Bin gleich da."},
            {"Schreib Lisa per Signal, dass ich gleich da bin.", "SIGNAL Lisa: Ich bin gleich da."},
            {"Schick Mama eine Signal-Nachricht: Komme später", "SIGNAL Mama: Komme später"},
            {"Signal Lisa I'm running late.", "SIGNAL Lisa: I'm running late."},
            {"Send Lisa a Signal message saying on my way", "SIGNAL Lisa: On my way"},
            {"Signal an Oma: Hallo", "NO_CONTACT"},
            {"SMS an Lisa: Das Signal ist schlecht", "SMS Lisa: Das Signal ist schlecht"},
            {"SMS an Lisa: Das Auto ist kaputt", "SMS Lisa: Das Auto ist kaputt"},
            {"Lisa hat kein Signal", "SIGNAL Lisa: Hat kein Signal"},
        };
        for (String[] c : signal) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);

        System.out.println("-- Tolerant names");
        String[][] fuzzy = {
            {"Signal an Kartoffeln: Bin gleich da.", "SIGNAL Kartoffel: Bin gleich da."},
            {"Ruf Kartoffeln an", "CALL_ASK Kartoffel 01732222"},
            {"Ruf Maximillian an", "CALL_ASK Maximilian 01743333"},
            {"Schreib Lisas, dass ich komme", "SMS Lisa: Ich komme"},
            {"Ruf Lina an", "NO_CONTACT"},
            {"Ruf Mamas an", "CALL_ASK Mama +491701234567"},
            {"Ruf Kartoffelsalat an", "NO_CONTACT"},
        };
        for (String[] c : fuzzy) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);

        System.out.println("-- Recipient before the message");
        String[][] recipient = {
            {"Signal an Notiz Kartoffeln einkaufen", "SIGNAL Notiz: Kartoffeln einkaufen"},
            {"Signal an Notitz Kartoffeln einkaufen", "NO_CONTACT"},
            {"SMS an Lena: Kartoffeln mitbringen", "NO_CONTACT"},
            {"Schreib Lena per Signal Kartoffeln kaufen", "NO_CONTACT"},
            {"SMS an Oma: Sag Mama Bescheid", "NO_CONTACT"},
            {"SMS an Lisa: Ruf Mama an", "SMS Lisa: Ruf Mama an"},
            {"Send a message to Mama saying call Papa", "SMS Mama: Call Papa"},
            {"Lisa eine SMS: Bin gleich da", "SMS Lisa: Bin gleich da"},
            {"Lisa per Signal: Bin da", "SIGNAL Lisa: Bin da"},
            {"Schick bitte eine Signal-Nachricht an Lisa: Bin da", "SIGNAL Lisa: Bin da"},
            {"Schreib meiner Mama, dass ich komme", "SMS Mama: Ich komme"},
            {"SMS an Tante Erika: Danke", "SMS Tante Erika: Danke"},
            {"Hey, Signal an Lisa Bin da", "SIGNAL Lisa: Bin da"},
        };
        for (String[] c : recipient) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);

        System.out.println("-- Note and list");
        CommandHandler n = new CommandHandler(contacts, List.of("Notizen", "Einkaufen", "Baumarkt Samstag"));
        String[][] notes = {
            {"Notiz aufnehmen: Kartoffeln einkaufen.", "NOTE Notizen: Kartoffeln einkaufen."},
            {"Notiz aufnehmen Kartoffeln einkaufen", "NOTE Notizen: Kartoffeln einkaufen"},
            {"Neue Notiz: Zahnarzt anrufen", "NOTE Notizen: Zahnarzt anrufen"},
            {"Notiz: Handy suchen", "NOTE Notizen: Handy suchen"},
            {"Notiz aufnehmen, dass ich Kartoffeln kaufen muss", "NOTE Notizen: Ich muss Kartoffeln kaufen."},
            {"Take a note: buy potatoes", "NOTE Notizen: Buy potatoes"},
            {"Note to self buy potatoes", "NOTE Notizen: Buy potatoes"},
            {"Notiz aufnehmen", "NO_NOTE_TEXT"},
            {"Ruf Mama an und mach eine Notiz", "UNKNOWN"},
            {"Neue Notiz in Einkaufen: Kartoffeln", "NOTE Einkaufen: Kartoffeln"},
            {"Notiz in Einkaufen Kartoffeln", "NOTE Einkaufen: Kartoffeln"},
            {"Notiz in die Einkaufsliste: Milch", "NOTE Einkaufen: Milch"},
            {"Notiz in Einkauf Liste: Milch", "NOTE Einkaufen: Milch"},
            {"Notiz in meine Einkaufen Liste: Milch", "NOTE Einkaufen: Milch"},
            {"Notiz in Baumarkt Samstag: Schrauben", "NOTE Baumarkt Samstag: Schrauben"},
            {"Notiz in Baumarkt: Schrauben", "NO_LIST"},
            {"Notiz in Urlaub: Koffer", "NO_LIST"},
            {"Notiz in Einkaufen", "NO_NOTE_TEXT"},
            {"Notiz: in Ruhe nachdenken", "NOTE Notizen: In Ruhe nachdenken"},
            {"Notiz in zwei Wochen Reifen wechseln", "NOTE Notizen: In zwei Wochen Reifen wechseln"},
            {"Neue Liste: Urlaub", "NEW_LIST Urlaub"},
            {"Neue Liste Urlaub Italien.", "NEW_LIST Urlaub Italien"},
            {"Liste anlegen: Geschenke", "NEW_LIST Geschenke"},
            {"Eine Liste erstellen Geschenke", "NEW_LIST Geschenke"},
            {"New list: hardware store", "NEW_LIST Hardware store"},
            {"Neue Liste: Einkaufsliste", "LIST_EXISTS Einkaufen"},
            {"Neue Liste: Baumarkt", "NEW_LIST Baumarkt"},
            {"Neue Liste", "NO_LIST_NAME"},
            {"Liste Einkaufen", "UNKNOWN"},
            {"Signal an Notiz Kartoffeln einkaufen", "SIGNAL Notiz: Kartoffeln einkaufen"},
        };
        for (String[] c : notes) check("\"" + c[0] + "\"", parse(n, c[0]), c[1]);
        check("Grundform Einkaufsliste", CommandHandler.stem("einkaufsliste"), "einkauf");
        check("Grundform Einkaufen", CommandHandler.stem("einkaufen"), "einkauf");
        check("Grundform kurzes Wort", CommandHandler.stem("tee"), "tee");

        System.out.println("-- Notebook");
        NoteBook book = NoteBook.parse("");
        check("Standardliste da", book.listNames().toString(), "[Notizen]");
        NoteBook.NoteList shop = book.addList(" einkaufen. ");
        check("Liste angelegt", shop.name + " " + shop.id, "Einkaufen 2");
        check("doppelter Name abgelehnt", String.valueOf(book.addList("EINKAUFEN")), "null");
        book.addNote(shop.id, "Kartoffeln", 10);
        NoteBook.Note milk = book.addNote(shop.id, " Milch\tund\nButter ", 20);
        book.addNote(NoteBook.DEFAULT_LIST, "Zahnarzt", 30);
        check("Text eine Zeile", milk.text, "Milch und Butter");
        check("leerer Text abgelehnt", String.valueOf(book.addNote(shop.id, "  ", 40)), "null");
        book.setDone(book.notes(shop.id).get(0).id, true);
        check("abgehakte unten", book.notes(shop.id).get(1).text + " " + book.openCount(shop.id), "Kartoffeln 1");
        check("teilen", book.shareText(shop.id), "Einkaufen:\n☐ Milch und Butter\n☑ Kartoffeln");
        NoteBook copy = NoteBook.parse(book.serialize() + "N\tkaputt\nL\t99\n");
        check("gespeichert und gelesen", copy.serialize(), book.serialize());
        check("bearbeitet", copy.editNote(milk.id, "Hafermilch") + " " + copy.note(milk.id).text, "true Hafermilch");
        copy.removeDone(shop.id);
        check("Abgehakte entfernt", copy.notes(shop.id).size(), 1);
        check("umbenannt", copy.renameList(shop.id, "lebensmittel") + " " + copy.list(shop.id).name, "true Lebensmittel");
        check("Standardliste bleibt", copy.removeList(NoteBook.DEFAULT_LIST), false);
        check("Liste samt Notizen gelöscht", copy.removeList(shop.id) + " " + copy.serialize().split("\n").length, "true 2");
        check("Name ohne Doppelpunkt", NoteBook.cleanName("Urlaub: Italien"), "Urlaub Italien");
        check("Name gekürzt", NoteBook.cleanName("x".repeat(60)).length(), NoteBook.MAX_NAME_CHARS);

        System.out.println("-- Reminders (Sunday 14:00)");
        LocalDateTime t = LocalDateTime.of(2026, 11, 1, 14, 0);
        String[][] reminders = {
            {"Erinnere mich um 18 Uhr, die Wäsche zu holen.", "2026-11-01T18:00 Wäsche holen"},
            {"Erinnere mich um 18 Uhr 30 an die Wäsche", "2026-11-01T18:30 Wäsche"},
            {"Erinnere mich an die Wäsche um 18:30", "2026-11-01T18:30 Wäsche"},
            {"Bitte erinnere mich um achtzehn Uhr dreißig an den Kuchen", "2026-11-01T18:30 Kuchen"},
            {"Erinnere mich um 18 Uhr 2 Brote zu kaufen", "2026-11-01T18:00 2 Brote kaufen"},
            {"Erinnere mich um 18 Uhr, dass ich die Wäsche holen muss", "2026-11-01T18:00 Ich muss die Wäsche holen"},
            {"Erinnere mich um 18 Uhr daran, dass morgen Müll ist", "2026-11-01T18:00 Morgen Müll ist"},
            {"Erinnere mich in 20 Minuten an den Kuchen.", "2026-11-01T14:20 Kuchen"},
            {"Erinnere mich in zwanzig Minuten an den Kuchen", "2026-11-01T14:20 Kuchen"},
            {"Erinnere mich in einer Stunde an den Kuchen", "2026-11-01T15:00 Kuchen"},
            {"Erinnere mich in einer halben Stunde an den Kuchen", "2026-11-01T14:30 Kuchen"},
            {"Erinnere mich in anderthalb Stunden an den Kuchen", "2026-11-01T15:30 Kuchen"},
            {"Erinnere mich in 2 Stunden 30 Minuten an den Kuchen", "2026-11-01T16:30 Kuchen"},
            {"Erinnere mich in 3 Tagen an den Kuchen", "2026-11-04T14:00 Kuchen"},
            {"Erinnere mich morgen um 8 an den Kuchen", "2026-11-02T08:00 Kuchen"},
            {"Erinnere mich morgen, den Kuchen zu holen um 8 Uhr", "2026-11-02T08:00 Kuchen holen"},
            {"Erinnere mich übermorgen um 20 Uhr an den Kuchen", "2026-11-03T20:00 Kuchen"},
            {"Erinnere mich morgen Abend um 8 an den Kuchen", "2026-11-02T20:00 Kuchen"},
            {"Erinnere mich heute Abend um 8 an den Kuchen", "2026-11-01T20:00 Kuchen"},
            {"Erinnere mich um 7 Uhr morgens an den Kuchen", "2026-11-02T07:00 Kuchen"},
            {"Erinnere mich um halb sieben an den Kuchen", "2026-11-01T18:30 Kuchen"},
            {"Erinnere mich um viertel nach 6 an den Kuchen", "2026-11-01T18:15 Kuchen"},
            {"Erinnere mich um viertel vor 7 an den Kuchen", "2026-11-01T18:45 Kuchen"},
            {"Erinnere mich um zehn vor acht an den Kuchen", "2026-11-01T19:50 Kuchen"},
            {"Erinnere mich um 6 Uhr an den Kuchen", "2026-11-01T18:00 Kuchen"},
            {"Erinnere mich um 12 Uhr an den Kuchen", "2026-11-02T12:00 Kuchen"},
            {"Erinnere mich um 13 Uhr an den Kuchen", "2026-11-02T13:00 Kuchen"},
            {"Erinnere mich um 06:30 an den Kuchen", "2026-11-02T06:30 Kuchen"},
            {"Erinnere mich heute um 10 Uhr an den Kuchen", "2026-11-01T22:00 Kuchen"},
            {"Erinnere mich heute um 13 Uhr an den Kuchen", "Zeit liegt in der Vergangenheit"},
            {"Erinnerung um 18 Uhr Wäsche holen", "2026-11-01T18:00 Wäsche holen"},
            {"Neue Erinnerung: um 18 Uhr Wäsche holen", "2026-11-01T18:00 Wäsche holen"},
            {"Remind me at 6 pm to get the laundry.", "2026-11-01T18:00 Get the laundry"},
            {"Remind me at 6:30 p.m. to get the laundry", "2026-11-01T18:30 Get the laundry"},
            {"Remind me in 20 minutes to get the laundry", "2026-11-01T14:20 Get the laundry"},
            {"Remind me in an hour to get the laundry", "2026-11-01T15:00 Get the laundry"},
            {"Remind me in half an hour to get the laundry", "2026-11-01T14:30 Get the laundry"},
            {"Remind me tomorrow at 8 am to get the laundry", "2026-11-02T08:00 Get the laundry"},
            {"Remind me at half past six to get the laundry", "2026-11-01T18:30 Get the laundry"},
            {"Remind me tonight at 9 to get the laundry", "2026-11-01T21:00 Get the laundry"},
            {"Erinnere mich morgen um 24 Uhr an den Kuchen", "2026-11-03T00:00 Kuchen"},
            {"Erinnere mich heute um 24 Uhr an den Kuchen", "2026-11-02T00:00 Kuchen"},
            {"Erinnere mich um 24 Uhr an den Kuchen", "2026-11-02T00:00 Kuchen"},
            {"Erinnere mich um 0 Uhr an den Kuchen", "2026-11-02T00:00 Kuchen"},
            {"Erinnere mich İİİİİİİİİİ um 6 Uhr", "2026-11-01T18:00 İİİİİİİİİİ"},
            {"Erinnere mich İİİ an Milch um 6 Uhr bitte", "2026-11-01T18:00 İİİ an Milch bitte"},
            {"Erinnere mich an die Wäsche", "Keine Uhrzeit erkannt"},
            {"Erinnere mich um eine Pizza zu holen", "Keine Uhrzeit erkannt"},
            {"Erinnere mich um 18 Uhr", "Kein Text für die Erinnerung"},
            {"Neuer Alarm morgen um 8", "2026-11-02T08:00 Alarm"},
            {"Alarm morgen um 8", "2026-11-02T08:00 Alarm"},
            {"Wecker morgen um 7 Uhr", "2026-11-02T07:00 Wecker"},
            {"Neuer Alarm morgen um 8 Uhr Zahnarzt", "2026-11-02T08:00 Zahnarzt"},
            {"Set an alarm for tomorrow at 7 am", "2026-11-02T07:00 Alarm"},
            {"SMS an Lisa: Erinnere mich um 18 Uhr", "kein Befehl"},
            {"Rufe Mama an", "kein Befehl"},
        };
        for (String[] c : reminders) check("\"" + c[0] + "\"", remind(c[0], t), c[1]);
        LocalDateTime evening = LocalDateTime.of(2026, 11, 1, 19, 0);
        check("6 Uhr um 19 Uhr: morgen früh", remind("Erinnere mich um 6 Uhr an den Kuchen", evening), "2026-11-02T06:00 Kuchen");
        check("Anzeige heute", ReminderParser.describe(t.withHour(18), t), "18:00");
        check("Anzeige morgen", ReminderParser.describe(t.plusDays(1).withHour(8), t), "morgen 08:00");
        check("Anzeige später", ReminderParser.describe(t.plusDays(3).withHour(8), t), "Mi 04.11. 08:00");
        check("Anzeige nächstes Jahr", ReminderParser.describe(LocalDateTime.of(2027, 5, 12, 9, 0), t), "Mi 12.05.27 09:00");
        I18n.setRequest("en");
        check("Anzeige englisch", ReminderParser.describe(t.plusDays(3).withHour(8), t), "Wed Nov 4, 08:00");
        I18n.setRequest(null);

        check("Ordnungszahl dritten", ReminderParser.ordinal("dritten"), 3);
        check("Ordnungszahl zwanzigsten", ReminderParser.ordinal("zwanzigsten"), 20);
        check("Ordnungszahl eleventh", ReminderParser.ordinal("eleventh"), 11);
        check("keine Ordnungszahl", ReminderParser.ordinal("letzten"), -1);

        System.out.println("-- Examples from the help");
        CommandHandler help = new CommandHandler(CommandHandler.parseContacts(
                "Mama = 01\nMom = 02\nPapa = 03\nDad = 04\nLisa = 05\n"), List.of("Notizen", "Einkaufen", "Shopping"));
        String[][] examples = {
            {"Rufe Mama an", "CALL Mama 01"},
            {"Mama anrufen", "CALL Mama 01"},
            {"Call Mom", "CALL Mom 02"},
            {"Call Mom please", "CALL Mom 02"},
            {"SMS an Lisa: Bin gleich da", "SMS Lisa: Bin gleich da"},
            {"Schreib Lisa, dass ich gleich komme", "SMS Lisa: Ich komme gleich."},
            {"Schick Papa eine Nachricht: Wir treffen uns um acht", "SMS Papa: Wir treffen uns um acht"},
            {"Text Lisa I'm running late", "SMS Lisa: I'm running late"},
            {"Send a message to Lisa saying I'll be late", "SMS Lisa: I'll be late"},
            {"SMS to Dad: we meet at eight", "SMS Dad: We meet at eight"},
            {"Signal an Lisa: Bin gleich da", "SIGNAL Lisa: Bin gleich da"},
            {"Schreib Lisa per Signal, dass ich gleich da bin", "SIGNAL Lisa: Ich bin gleich da."},
            {"Schick Mama eine Signal-Nachricht: Komme später", "SIGNAL Mama: Komme später"},
            {"Signal to Lisa: on my way", "SIGNAL Lisa: On my way"},
            {"Send Lisa a Signal message saying on my way", "SIGNAL Lisa: On my way"},
            {"Signal message to Mom: I'll be late", "SIGNAL Mom: I'll be late"},
            {"Notiz: Zahnarzt anrufen", "NOTE Notizen: Zahnarzt anrufen"},
            {"Take a note: call the dentist", "NOTE Notizen: Call the dentist"},
            {"New note: buy milk", "NOTE Notizen: Buy milk"},
            {"New note in shopping: potatoes", "NOTE Shopping: Potatoes"},
            {"Make a note: call Lisa", "NOTE Notizen: Call Lisa"},
            {"Add a note: water the plants", "NOTE Notizen: Water the plants"},
            {"Write a note: pay rent", "NOTE Notizen: Pay rent"},
            {"Create a new note: pay rent", "NOTE Notizen: Pay rent"},
            {"Mach eine Notiz: Miete zahlen", "NOTE Notizen: Miete zahlen"},
            {"Schreib eine Notiz: Miete zahlen", "NOTE Notizen: Miete zahlen"},
            {"Write Lisa a note", "UNKNOWN"},
            {"Neue Liste: Urlaub", "NEW_LIST Urlaub"},
            {"New list: holiday", "NEW_LIST Holiday"},
            {"Neue Notiz in Einkaufen: Kartoffeln", "NOTE Einkaufen: Kartoffeln"},
            {"Notiz in Einkaufsliste: Milch", "NOTE Einkaufen: Milch"},
            {"Note in shopping: potatoes", "NOTE Shopping: Potatoes"},
            {"Note into my shopping list: milk", "NOTE Shopping: Milk"},
            {"Suche Handy", "FIND_PHONE"},
            {"Wo ist mein Handy?", "FIND_PHONE"},
            {"Handy klingeln lassen", "FIND_PHONE"},
            {"Find my phone", "FIND_PHONE"},
            {"Where is my phone?", "FIND_PHONE"},
            {"Ring my phone", "FIND_PHONE"},
            {"Sag Lisa, dass ich später komme", "SMS Lisa: Ich komme später."},
            {"Tell Lisa that I'm on my way", "SMS Lisa: I'm on my way"},
            {"Merk dir: Parkplatz Ebene 3", "NOTE Notizen: Parkplatz Ebene 3"},
            {"Jot down parking level 3", "NOTE Notizen: Parking level 3"},
            {"Ich finde mein Handy nicht", "FIND_PHONE"},
            {"I can't find my phone", "FIND_PHONE"},
            {"Taschenlampe an", "FLASHLIGHT_ON"},
            {"Taschenlampe aus", "FLASHLIGHT_OFF"},
            {"Mach das Licht an", "FLASHLIGHT_ON"},
            {"Schalte die Taschenlampe aus", "FLASHLIGHT_OFF"},
            {"Licht einschalten", "FLASHLIGHT_ON"},
            {"Turn on the flashlight", "FLASHLIGHT_ON"},
            {"Flashlight off", "FLASHLIGHT_OFF"},
            {"Turn the torch on", "FLASHLIGHT_ON"},
            {"Licht", "UNKNOWN"},
            {"Ruf Licht an", "NO_CONTACT"},
        };
        for (String[] c : examples) check("\"" + c[0] + "\"", parse(help, c[0]), c[1]);
        LocalDateTime noon = LocalDateTime.of(2026, 11, 1, 12, 0);
        String[][] helpReminders = {
            {"Erinnere mich um 18 Uhr, die Wäsche zu holen", "2026-11-01T18:00 Wäsche holen"},
            {"Erinnere mich in 20 Minuten an den Kuchen", "2026-11-01T12:20 Kuchen"},
            {"Erinnere mich morgen um 8 an den Müll", "2026-11-02T08:00 Müll"},
            {"Erinnere mich um halb sieben an den Kuchen", "2026-11-01T18:30 Kuchen"},
            {"Remind me at 6 pm to get the laundry", "2026-11-01T18:00 Get the laundry"},
            {"Remind me in 20 minutes to check the cake", "2026-11-01T12:20 Check the cake"},
            {"Remind me tomorrow at 8 am to take out the trash", "2026-11-02T08:00 Take out the trash"},
            {"Remind me at half past six to call Lisa", "2026-11-01T18:30 Call Lisa"},
            {"Erinnere mich heute Abend, Mama anzurufen", "2026-11-01T19:00 Mama anrufen"},
            {"Don't let me forget the keys tonight", "2026-11-01T19:00 The keys"},
        };
        for (String[] c : helpReminders) check("\"" + c[0] + "\"", remind(c[0], noon), c[1]);

        System.out.println("-- Find my phone");
        String[][] find = {
            {"Suche Handy.", "FIND_PHONE"},
            {"Such mein Handy", "FIND_PHONE"},
            {"Wo ist mein Handy?", "FIND_PHONE"},
            {"Handy klingeln lassen", "FIND_PHONE"},
            {"Lass mein Telefon klingeln", "FIND_PHONE"},
            {"Find my phone.", "FIND_PHONE"},
            {"Ring my phone", "FIND_PHONE"},
            {"Where is my phone?", "FIND_PHONE"},
            {"SMS an Lisa: Ich suche mein Handy", "SMS Lisa: Ich suche mein Handy"},
            {"Schreib Lisa, dass ich mein Handy suche", "SMS Lisa: Ich suche mein Handy."},
            {"Leg auf", "UNKNOWN"},
            {"Mein Handy klingelt nicht", "UNKNOWN"},
            {"Ich finde mein Handy toll", "UNKNOWN"},
            {"Wo liegt dein Telefon", "UNKNOWN"},
            {"Kannst du mal mein Handy suchen", "FIND_PHONE"},
            {"Ruf Mama an", "CALL Mama +491701234567"},
        };
        for (String[] c : find) check("\"" + c[0] + "\"", parse(h, c[0]), c[1]);

        System.out.println("-- More phrasings");
        CommandHandler v2 = new CommandHandler(CommandHandler.parseContacts(
                "Mama = 01\nPapa = 03\nDad = 04\nLisa = 05\nMark = 06\n"), List.of("Notizen", "Einkaufen"));
        String[][] phrases = {
            {"Ruf Markt an", "CALL_ASK Mark 06"},
            {"Ruf Mark an", "CALL Mark 06"},
            {"Ruf Mama an und sag Hallo", "UNKNOWN"},
            {"Sag Lisa, dass ich später komme", "SMS Lisa: Ich komme später."},
            {"Antworte Lisa: Passt", "SMS Lisa: Passt"},
            {"Tell Lisa that I'm on my way", "SMS Lisa: I'm on my way"},
            {"Reply to Dad: sounds good", "SMS Dad: Sounds good"},
            {"Schreib Lisa per WhatsApp, dass ich komme", "OTHER_MESSENGER WhatsApp"},
            {"Schick eine WhatsApp an Lisa: hi", "OTHER_MESSENGER WhatsApp"},
            {"Telegram an Lisa: hi", "OTHER_MESSENGER Telegram"},
            {"SMS an Lisa: per WhatsApp geht nicht", "SMS Lisa: Per WhatsApp geht nicht"},
            {"Notiere: Parkplatz Ebene 3", "NOTE Notizen: Parkplatz Ebene 3"},
            {"Schreib auf: Code 4711", "NOTE Notizen: Code 4711"},
            {"Schreib Lisa: Code 4711", "SMS Lisa: Code 4711"},
            {"Merk dir: Schlüssel liegt beim Nachbarn", "NOTE Notizen: Schlüssel liegt beim Nachbarn"},
            {"Jot down call the plumber", "NOTE Notizen: Call the plumber"},
            {"Note down call the plumber", "NOTE Notizen: Call the plumber"},
            {"Notiz in Urlaub: Sonnencreme", "NO_LIST"},
            {"Erstelle eine Liste Urlaub", "NEW_LIST Urlaub"},
            {"Mach eine neue Liste namens Packliste", "NEW_LIST Packliste"},
            {"Leg eine Liste an namens Baumarkt", "NEW_LIST Baumarkt"},
            {"Erstelle eine Liste, die heißt Urlaub", "NEW_LIST Urlaub"},
            {"Create a list called camping", "NEW_LIST Camping"},
            {"Make a new list named gifts", "NEW_LIST Gifts"},
            {"Start a list for the party", "NEW_LIST Party"},
            {"Add a list called camping", "NEW_LIST Camping"},
            {"Add milk to my list", "UNKNOWN"},
            {"Eine Liste Urlaub", "UNKNOWN"},
            {"Mach eine Notiz: Reifen", "NOTE Notizen: Reifen"},
            {"Where's my phone", "FIND_PHONE"},
            {"Where’s my phone", "FIND_PHONE"},
            {"Ich finde mein Handy nicht", "FIND_PHONE"},
            {"I can't find my phone", "FIND_PHONE"},
            {"I've lost my phone", "FIND_PHONE"},
            {"Make my phone ring", "FIND_PHONE"},
            {"Kannst du mein Handy orten", "FIND_PHONE"},
            {"Wo bist du", "UNKNOWN"},
        };
        for (String[] c : phrases) check("\"" + c[0] + "\"", parse(v2, c[0]), c[1]);
        String[][] reminders2 = {
            {"Erinnere mich morgen an den Müll", "2026-11-02T09:00 Müll"},
            {"Erinnere mich heute Abend, Mama anzurufen", "2026-11-01T19:00 Mama anrufen"},
            {"Erinnere mich morgen früh an den Müll", "2026-11-02T08:00 Müll"},
            {"Erinnere mich nachmittags an den Tee", "2026-11-01T15:00 Tee"},
            {"Erinnere mich mittags an den Tee", "2026-11-02T12:00 Tee"},
            {"Erinnere mich heute früh an den Tee", "Zeit liegt in der Vergangenheit"},
            {"Remind me tomorrow morning that the car needs gas", "2026-11-02T08:00 The car needs gas"},
            {"Don't forget the keys tonight", "2026-11-01T19:00 The keys"},
            {"Remind me the day after tomorrow to call Lisa", "2026-11-03T09:00 Call Lisa"},
            {"Denk dran, um 8 die Tabletten zu nehmen", "2026-11-01T20:00 Tabletten nehmen"},
            {"Erinnere mich um halb sieben ans Essen", "2026-11-01T18:30 Essen"},
            {"Erinnere mich um dreiviertel sieben an den Tee", "2026-11-01T18:45 Tee"},
            {"Remind me at half six to eat", "2026-11-01T18:30 Eat"},
            {"Remind me at half seven to eat", "2026-11-01T19:30 Eat"},
            {"Remind me at 6 o'clock to eat", "2026-11-01T18:00 Eat"},
            {"Erinnere mich in ein paar Minuten an den Tee", "2026-11-01T14:05 Tee"},
            {"Remind me in an hour and a half to check", "2026-11-01T15:30 Check"},
            {"Remind me in 1 h to check", "2026-11-01T15:00 Check"},
            {"Erinnere mich am Montag an den Arzt", "2026-11-02T09:00 Arzt"},
            {"Erinnere mich am Montag um 8 an den Arzt", "2026-11-02T08:00 Arzt"},
            {"Erinnere mich Montagabend an den Arzt", "2026-11-02T19:00 Arzt"},
            {"Erinnere mich am Montag morgen um 7 an den Arzt", "2026-11-02T07:00 Arzt"},
            {"Erinnere mich am Freitag um 18 Uhr an den Arzt", "2026-11-06T18:00 Arzt"},
            {"Erinnere mich Freitag Abend an den Arzt", "2026-11-06T19:00 Arzt"},
            {"Erinnere mich am Sonntag um 18 Uhr an den Arzt", "2026-11-01T18:00 Arzt"},
            {"Erinnere mich am Sonntag früh an den Arzt", "2026-11-08T08:00 Arzt"},
            {"Erinnere mich nächsten Sonntag um 18 Uhr an den Arzt", "2026-11-08T18:00 Arzt"},
            {"Remind me on Friday at 5 pm to call", "2026-11-06T17:00 Call"},
            {"Remind me next Monday to call", "2026-11-02T09:00 Call"},
            {"Remind me friday evening to call", "2026-11-06T19:00 Call"},
            {"Erinnere mich am 12. Mai an den Arzt", "2027-05-12T09:00 Arzt"},
            {"Erinnere mich um 8 am 12.5. an den Arzt", "2027-05-12T08:00 Arzt"},
            {"Erinnere mich am 24.12. um 18 Uhr an die Geschenke", "2026-12-24T18:00 Geschenke"},
            {"Erinnere mich am 3. November 2026 um 9 Uhr an den Arzt", "2026-11-03T09:00 Arzt"},
            {"Remind me on May 12th to call", "2027-05-12T09:00 Call"},
            {"Remind me on the 3rd of December at 9 am to call", "2026-12-03T09:00 Call"},
            {"Remind me on December 3, 2026 to call", "2026-12-03T09:00 Call"},
            {"Erinnere mich am dreißigsten zwölften um zehn uhr Silvester", "2026-12-30T10:00 Silvester"},
            {"Erinnere mich am dritten Mai an den Arzt", "2027-05-03T09:00 Arzt"},
            {"Erinnere mich am ersten ersten um 9 an den Arzt", "2027-01-01T09:00 Arzt"},
            {"Erinnere mich am sechsten zwölften an den Nikolaus", "2026-12-06T09:00 Nikolaus"},
            {"Erinnere mich am einunddreißigsten Dezember an Silvester", "2026-12-31T09:00 Silvester"},
            {"Remind me on the thirtieth of December to buy fireworks", "2026-12-30T09:00 Buy fireworks"},
            {"Remind me on December twenty-first at 8 am to call", "2026-12-21T08:00 Call"},
            {"Erinnere mich um 18 Uhr am besten Tag an den Arzt", "2026-11-01T18:00 Am besten Tag an den Arzt"},
            {"Erinnere mich am 12. Mai 2025 an den Arzt", "Zeit liegt in der Vergangenheit"},
            {"Erinnere mich am 31.2. an den Arzt", "Datum gibt es nicht"},
            {"Erinnere mich jeden Montag an den Müll", "Keine Wiederholungen"},
            {"Erinnere mich montags an den Müll", "Keine Wiederholungen"},
            {"Remind me every Friday to call", "Keine Wiederholungen"},
            {"Erinnere mich nächste Woche an den Arzt", "Lieber Wochentag sagen"},
            {"Erinnere mich am Wochenende an den Arzt", "Lieber Wochentag sagen"},
            {"Erinnere mich am Montag", "Kein Text für die Erinnerung"},
            {"Erinnere mich um 18 Uhr, Oma am 12. Mai zu gratulieren", "2027-05-12T18:00 Oma gratulieren"},
            {"Erinnere mich in 10 Minuten an das Meeting am Montag", "2026-11-01T14:10 Meeting am Montag"},
            {"Erinnere mich um 18.30. an den Tee", "2026-11-01T18:30 Tee"},
            {"Vergiss nicht", "Keine Uhrzeit erkannt"},
        };
        for (String[] c : reminders2) check("\"" + c[0] + "\"", remind(c[0], t), c[1]);

        System.out.println("-- Characters that get longer in lower case");
        check("hinter dem Text", parse(h, "İİİİİİİİİİ Lisa SMS"), "NO_MESSAGE");
        check("Nachricht vollständig", parse(h, "İİİ Lisa SMS: Hallo Welt"), "SMS Lisa: Hallo Welt");

        System.out.println("-- Numbers for Signal");
        check("0172 1111 + +49", CommandHandler.toE164("0172 1111", "+49"), "+491721111");
        check("+49 170 1234567", CommandHandler.toE164("+491701234567", "+49"), "+491701234567");
        check("0043... -> +43...", CommandHandler.toE164("00436641234567", "+49"), "+436641234567");
        check("Ländervorwahl ohne +", CommandHandler.toE164("01701234567", "49"), "+491701234567");
        check("Unsinn", String.valueOf(CommandHandler.toE164("12", "+49")), "null");

        System.out.println("-- Flow with confirmation");
        List<String> done = new ArrayList<>();
        boolean[] test = {false};
        CommandProcessor p = new CommandProcessor(new CommandProcessor.Config() {
            public Map<String, String> contacts() { return contacts; }
            public List<String> noteLists() { return List.of("Notizen", "Einkaufen"); }
            public boolean testMode() { return test[0]; }
        }, new CommandProcessor.Actions() {
            public boolean call(String n) { done.add("call " + n); return true; }
            public String sms(String n, String m) { done.add("sms " + n + " " + m); return null; }
            public String signal(String n, String m) {
                done.add("signal " + n + " " + m);
                return n.equals("01721111") ? null : "Unregistered user";
            }
            public String hangup() {
                done.add("hangup");
                return done.size() % 2 == 0 ? null : CommandProcessor.NO_CALL;
            }
            public String ring() { done.add("ring"); return null; }
            public boolean stopRing() { done.add("stop"); return done.size() == 4; }
            public String flashlight(boolean on) { done.add("light " + on); return null; }
            public String remind(long at, String t) { done.add("remind " + (at - now) + " " + t); return null; }
            public String note(String l, String t) { done.add("note " + l + " " + t); return null; }
            public String newList(String name) { done.add("list " + name); return null; }
        }, () -> now);

        LocalHttpServer server = new LocalHttpServer((path, body) -> {
            if (body.equals("boom")) {
                throw new IllegalStateException();
            }
            return p.handle(path, body);
        }, new RequestAuth(() -> KEY, () -> now), prefix -> SetupCheck.hello(now, prefix));
        server.start(18211);
        check("lauscht auf IPv4 127.0.0.1", server.boundAddress(), "/127.0.0.1");
        check("Anruf meldet sich als Anruf", post("/command", "Rufe Mama an."), "200 call\nMama");
        String r = post("/command", "Schreib Lisa, dass ich gleich da bin");
        String id = r.substring(4, r.indexOf('\n'));
        check("SMS braucht Bestätigung", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1), "202 sms\nLisa\nIch bin gleich da.");
        check("noch nichts gesendet", done.toString(), "[call +491701234567]");
        check("bestätigt", post("/command/confirm", id), "200 SMS an Lisa gesendet");
        check("SMS gesendet", done.get(1), "sms 01721111 Ich bin gleich da.");
        check("Kennung nur einmal gültig", post("/command/confirm", id), "422 Abgelaufen, bitte neu sprechen");
        r = post("/command", "SMS an Mama: Test");
        id = r.substring(4, r.indexOf('\n'));
        now += CommandProcessor.CONFIRM_TIMEOUT_MS + 1;
        check("nach 60 s abgelaufen", post("/command/confirm", id), "422 Abgelaufen, bitte neu sprechen");
        check("falsche Kennung", post("/command/confirm", "xyz"), "422 Abgelaufen, bitte neu sprechen");
        r = post("/command", "Signal an Lisa: Bin da");
        check("Signal-Vorschau", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1), "202 signal\nLisa\nBin da");
        check("Signal gesendet", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 Signal an Lisa gesendet");
        check("über Signal, nicht SMS", done.get(done.size() - 1), "signal 01721111 Bin da");
        r = post("/command", "Signal an Mama: Hallo");
        check("Signal-Fehler mit Grund", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "422 Signal: Unregistered user");
        r = post("/command", "Notiz in Einkaufsliste: Milch");
        check("Notiz-Vorschau", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1), "202 note\nEinkaufen\nMilch");
        check("Notiz gespeichert", post("/command/confirm", r.substring(4, r.indexOf('\n'))),
                "200 Notiz in Einkaufen gespeichert");
        check("in die richtige Liste", done.get(done.size() - 1), "note Einkaufen Milch");
        r = post("/command", "Neue Liste: Urlaub");
        check("Listen-Vorschau", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1), "202 list\n\nUrlaub");
        check("Liste angelegt", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 Liste Urlaub angelegt");
        check("unbekannte Liste", post("/command", "Notiz in Urlaub: Koffer"), "422 Liste unbekannt");
        check("Liste doppelt", post("/command", "Neue Liste Einkaufen"), "422 Liste gibt es schon");
        r = post("/command", "Ruf Mamas an");
        check("unsicherer Name fragt nach", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1), "202 call\nMama\n+491701234567");
        int callsBefore = done.size();
        check("Anruf nach Bestätigung", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 call\nMama");
        check("erst dann gewählt", done.size() == callsBefore + 1 && done.get(callsBefore).equals("call +491701234567"), true);
        options = "confirm-calls, reminder-ringtone";
        r = post("/command", "Rufe Mama an");
        check("Anruf mit Bestätigung fragt auch bei sicherem Namen", r.substring(0, 4) + r.substring(r.indexOf('\n') + 1),
                "202 call\nMama\n+491701234567");
        check("Option gilt nur für ihre Anfrage", RequestOptions.current().confirmCalls, false);
        options = null;
        check("fremder Messenger", post("/command", "Schreib Lisa per WhatsApp: Hallo"), "422 WhatsApp geht nicht, nur SMS und Signal");
        List<String> before = new ArrayList<>(done);
        done.clear();
        check("auflegen ohne Anruf", post("/command/hangup", ""), "422 gone\nKein Anruf aktiv");
        check("auflegen", post("/command/hangup", ""), "200 hangup\nAufgelegt");
        check("Handy suchen", post("/command", "Wo ist mein Handy?"), "200 find\nHandy klingelt");
        check("Klingeln stoppen", post("/command/stop", ""), "200 stopped\nKlingeln gestoppt");
        check("stoppen ohne Klingeln", post("/command/stop", ""), "422 gone\nKlingelt nicht");
        check("Taschenlampe an", post("/command", "Taschenlampe an"), "200 Taschenlampe an");
        check("Taschenlampe aus", post("/command", "Mach das Licht aus"), "200 Taschenlampe aus");
        check("Auflegen, Klingeln, Licht ausgeführt", done.toString(),
                "[hangup, hangup, ring, stop, stop, light true, light false]");
        done.clear();
        done.addAll(before);
        test[0] = true;
        check("Testmodus Anruf", post("/command", "Call Papa"), "200 call\n(Test) Papa");
        r = post("/command", "Text Lisa on my way");
        id = r.substring(4, r.indexOf('\n'));
        check("Testmodus SMS", post("/command/confirm", id), "200 (Test) SMS an Lisa gesendet");
        check("Testmodus Handy suchen", post("/command", "Suche Handy"), "200 find\n(Test) Handy klingelt");
        check("Testmodus Auflegen", post("/command/hangup", ""), "200 hangup\n(Test) Aufgelegt");
        check("Testmodus führt nichts aus", done.size(), 7);
        p.handle("/command", "Text Lisa on my way");
        check("Protokoll", p.lastLog(), "? SMS an Lisa wartet auf Bestätigung");
        check("Umlaute", post("/command", "Wie spät ist es?"), "422 Unbekannter Befehl");
        p.handle("/command", "Wie spät ist es?");
        check("Protokoll abgelehnt", p.lastLog(), "✗ Unbekannter Befehl: „Wie spät ist es?“");
        check("Protokoll fremde Zeichen", CommandProcessor.unusualChars("Wie Привет a"),
                " (Zeichen: U+041F U+0440 U+0438 U+0432 U+0435 U+0442)");
        check("Protokoll nur Latin-1", CommandProcessor.unusualChars("Wäsche"), "");
        check("falscher Pfad", post("/anders", "Rufe Mama an."), "404 Wrong path");
        check("Selbsttest", post("/command/selftest", ""), "200 OK");
        p.handle("/command/selftest", "");
        check("Protokoll Selbsttest", p.lastLog(), "✓ Selbsttest erfolgreich");
        check("GET abgelehnt", request("/command", null, "GET"), "405 POST only");
        check("zu lang", post("/command", "x".repeat(5000)), "413 Too long");
        check("Vorschau zu lang", post("/command", "SMS an Lisa: " + "ä".repeat(500)), "422 Text zu lang, bitte kürzer");
        check("Erinnerung zu lang", post("/command", "Erinnere mich in 5 Minuten an " + "x".repeat(1100)),
                "422 Text zu lang (max. 140)");
        check("141 Zeichen zu lang", post("/command", "Erinnere mich in 5 Minuten an ä" + "x".repeat(140)).substring(0, 3), "422");
        check("140 Zeichen gehen", post("/command", "Erinnere mich in 5 Minuten an ä" + "x".repeat(139)).substring(0, 3), "202");
        check("Vorschau passt", post("/command", "SMS an Lisa: " + "x".repeat(900)).startsWith("202 "), true);
        check("danach noch erreichbar", post("/command", "Ruf Mama an"), "200 call\n(Test) Mama");
        r = post("/command", "Erinnere mich in 20 Minuten an den Kuchen");
        id = r.substring(4, r.indexOf('\n'));
        check("Erinnerung Testmodus", post("/command/confirm", id).startsWith("200 (Test) Erinnerung "), true);
        test[0] = false;
        done.clear();
        r = post("/command", "Erinnere mich in 20 Minuten an den Kuchen");
        check("Erinnerung braucht Bestätigung", r.replaceAll("^202 \\w+\n", "").matches("reminder\n\\d\\d:\\d\\d\nKuchen"), true);
        check("noch nicht geplant", done.size(), 0);
        id = r.substring(4, r.indexOf('\n'));
        check("Erinnerung gespeichert", post("/command/confirm", id).matches("200 Erinnerung .* gespeichert"), true);
        check("Erinnerung geplant", done.toString(), "[remind 1200000 Kuchen]");
        check("Erinnerung ohne Zeit", post("/command", "Erinnere mich an den Kuchen"), "422 Keine Uhrzeit erkannt");

        System.out.println("-- Two-step (target then content)");
        done.clear();
        r = post("/command/target", "SMS Lisa");
        String tid = r.substring(4, r.indexOf('\n'));
        check("Ziel SMS groß", r.replaceAll("^202 \\w+\n", ""), "sms\nAn Lisa");
        check("Ziel sendet nichts", done.size(), 0);
        r = post("/command/body", tid + "\nIch komme morgen zum Essen");
        check("Inhalt -> Vorschau", r.replaceAll("^202 \\w+\n", ""), "sms\nLisa\nIch komme morgen zum Essen");
        r = post("/command/body", tid + "\nIch komme doch nicht");
        check("Inhalt wiederholbar, Ziel bleibt", r.replaceAll("^202 \\w+\n", ""), "sms\nLisa\nIch komme doch nicht");
        String cid = r.substring(4, r.indexOf('\n'));
        check("gesendet nach Bestätigung", post("/command/confirm", cid), "200 SMS an Lisa gesendet");
        check("richtiger Inhalt gesendet", done.get(done.size() - 1), "sms 01721111 Ich komme doch nicht");
        r = post("/command/target", "Signal Lisa");
        tid = r.substring(4, r.indexOf('\n'));
        check("Ziel Signal", r.replaceAll("^202 \\w+\n", ""), "signal\nAn Lisa");
        r = post("/command/body", tid + "\nBis gleich");
        check("Signal gesendet", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 Signal an Lisa gesendet");
        r = post("/command/target", "Neue Notiz");
        tid = r.substring(4, r.indexOf('\n'));
        check("Ziel Notiz", r.replaceAll("^202 \\w+\n", ""), "note\nIn Notizen");
        r = post("/command/body", tid + "\nKartoffeln kaufen");
        check("Notiz Vorschau", r.replaceAll("^202 \\w+\n", ""), "note\nNotizen\nKartoffeln kaufen");
        check("Notiz gespeichert", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 Notiz in Notizen gespeichert");
        r = post("/command/target", "Erinnerung morgen 9 Uhr");
        tid = r.substring(4, r.indexOf('\n'));
        check("Ziel Erinnerung mit Zeit", r.replaceAll("^202 \\w+\n", ""), "reminder\nmorgen 09:00");
        r = post("/command/body", tid + "\nZahnarzt anrufen");
        check("Erinnerung Vorschau", r.replaceAll("^202 \\w+\n", ""), "reminder\nmorgen 09:00\nZahnarzt anrufen");
        check("Erinnerung gespeichert", post("/command/confirm", r.substring(4, r.indexOf('\n'))).matches("200 Erinnerung .* gespeichert"), true);
        check("Ziel mit Inhalt direkt", post("/command/target", "SMS Lisa: Hallo").replaceAll("^202 \\w+\n", ""), "sms\nLisa\nHallo");
        check("Anruf nicht zweistufig", post("/command/target", "Rufe Mama an"), "200 call\nMama");
        check("unbekannter Kontakt im Ziel", post("/command/target", "SMS Oma"), "422 Kontakt unbekannt");
        r = post("/command/target", "SMS Lisa");
        tid = r.substring(4, r.indexOf('\n'));
        check("leerer Inhalt abgelehnt", post("/command/body", tid + "\n"), "422 Nichts verstanden");
        check("Ziel bleibt nach leerem Inhalt", post("/command/body", tid + "\nDoch was")
                .replaceAll("^202 \\w+\n", ""), "sms\nLisa\nDoch was");
        r = post("/command/target", "SMS Lisa");
        tid = r.substring(4, r.indexOf('\n'));
        now += CommandProcessor.CONFIRM_TIMEOUT_MS + 1;
        check("Ziel läuft ab", post("/command/body", tid + "\nHallo"), "422 Abgelaufen, bitte neu sprechen");
        check("Inhalt ohne Ziel", post("/command/body", "xyz\nHallo"), "422 Abgelaufen, bitte neu sprechen");

        System.out.println("-- English per request");
        language = "en";
        r = post("/command", "Text Lisa on my way");
        check("Vorschau gleich", r.replaceAll("^202 \\w+\n", ""), "sms\nLisa\nOn my way");
        check("Antwort englisch", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 SMS to Lisa sent");
        check("Fehler englisch", post("/command", "What time is it"), "422 Unknown command");
        r = post("/command", "Take a note: buy milk");
        check("Standardliste englisch", r.replaceAll("^202 \\w+\n", ""), "note\nNotes\nBuy milk");
        check("Notiz englisch", post("/command/confirm", r.substring(4, r.indexOf('\n'))), "200 Note saved in Notes");
        check("Notizen = Notes", done.get(done.size() - 1), "note Notes Buy milk");
        check("Erinnerung englisch", post("/command", "Remind me tomorrow at 8 am to get the laundry").replaceAll("^202 \\w+\n", ""),
                "reminder\ntomorrow 08:00\nGet the laundry");
        check("ohne Angabe: Sprache des Handys", I18n.t("de", "en"), "de");
        language = null;
        check("ohne Kopf wie das Handy", post("/command", "Wie spät ist es?"), "422 Unbekannter Befehl");
        language = "de";

        System.out.println("-- Server");
        done.clear();
        check("HMAC wie RFC 4231", RequestAuth.hmac("Jefe", "what do ya want for nothing?".getBytes(StandardCharsets.UTF_8)),
                "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843");
        signKey = null;
        check("ohne Signatur", post("/command", "Suche Handy"), "401 Wrong key");
        signKey = "falsch";
        check("falscher Schlüssel", post("/command", "Suche Handy"), "401 Wrong key");
        check("Bestätigen mit falschem Schlüssel", post("/command/confirm", "x"), "401 Wrong key");
        signKey = KEY;
        check("Schlüssel im Klartext reicht nicht", rawAuth("/command", "Bearer " + KEY, "Suche Handy"), "401");
        post("/command", "Wer bist du");
        check("Signatur nur einmal gültig", rawAuth("/command", lastHeader, "Wer bist du"), "401");
        check("Hallo mit Unsinn", rawAuth(RequestAuth.HELLO_PATH, "", "GROSS und falsch"), "400");
        String[] hi = hello();
        String tampered = RequestAuth.header(KEY, hi[0], "/command", "Wer bist du".getBytes(StandardCharsets.UTF_8));
        check("anderer Text, gleiche Signatur", rawAuth("/command", tampered, "Suche Handy"), "401");
        hi = hello();
        check("Beweis stimmt", hi[1], RequestAuth.proof(KEY, hi[2], hi[0]));
        check("falscher Schlüssel beweist nichts", !hi[1].equals(RequestAuth.proof("falsch", hi[2], hi[0])), true);
        hi = hello();
        now += 10_001;
        check("Kennung läuft ab", rawAuth("/command", RequestAuth.header(KEY, hi[0], "/command",
                "Suche Handy".getBytes(StandardCharsets.UTF_8)), "Suche Handy"), "401");
        check("nichts ausgeführt", done.size(), 0);
        RequestAuth flood = new RequestAuth(() -> KEY, () -> now);
        String first = flood.hello("ab").split("\n")[0];
        for (int i = 0; i < 32; i++) {
            flood.hello("ab");
        }
        check("höchstens 32 offene Kennungen", flood.verify(RequestAuth.header(KEY, first, "/x", new byte[0]), "/x", new byte[0]), false);
        check("Fremdwörter im Text", RequestAuth.signature("k", "n", "/p", "ä€😀".getBytes(StandardCharsets.UTF_8)).length(), 64);
        check("Ausnahme im Handler", post("/command", "boom"), "500 Internal error");
        check("danach erreichbar", post("/command", "Wer bist du").startsWith("422"), true);
        check("abgebrochener Body", raw("POST /command HTTP/1.1\r\n"
                + "Content-Length: 200\r\n\r\nSuche Handy"), "HTTP/1.1 400 Bad Request");
        check("nicht ausgeführt", done.size(), 0);
        try (Socket slow = new Socket("127.0.0.1", 18211)) {
            slow.getOutputStream().write("POST".getBytes(StandardCharsets.UTF_8));
            slow.getOutputStream().flush();
            long start = System.currentTimeMillis();
            check("langsame Verbindung blockiert nicht", post("/command", "Wer bist du").startsWith("422"), true);
            check("sofort beantwortet", System.currentTimeMillis() - start < 2000, true);
        }
        int hellos = SetupCheck.hellos();
        hello();
        check("Hallo wird gezählt", SetupCheck.hellos(), hellos + 1);
        rawAuth(RequestAuth.HELLO_PATH, "", "GROSS und falsch");
        check("ungültiges Hallo nicht", SetupCheck.hellos(), hellos + 1);
        check("ältere Uhr-App: Anfang unbekannt", String.valueOf(SetupCheck.lastPrefix()), "null");
        check("Hallo mit Schlüsselanfang", rawBody(RequestAuth.HELLO_PATH, RequestAuth.newNonce() + "\nxyz").split("\n").length, 2);
        check("Anfang gemerkt", SetupCheck.lastPrefix(), "xyz");
        rawBody(RequestAuth.HELLO_PATH, RequestAuth.newNonce() + "\n");
        check("Uhr-App ohne Schlüssel", SetupCheck.lastPrefix(), "");
        rawBody(RequestAuth.HELLO_PATH, RequestAuth.newNonce() + "\nABC<");
        check("fremde Zeichen verworfen", String.valueOf(SetupCheck.lastPrefix()), "null");
        check("Port belegt", LocalHttpServer.isFree(18211), false);
        server.stop();
        check("gestoppt", server.isRunning(), false);
        check("Port wieder frei", LocalHttpServer.isFree(18211), true);
        check("Port im Bereich", LocalHttpServer.parsePort(" 1821 "), 1821);
        check("Port zu klein", LocalHttpServer.parsePort("80"), -1);
        check("Port im Bereich ausgehender Verbindungen", LocalHttpServer.parsePort("40000"), -1);
        check("Port Grenze oben", LocalHttpServer.parsePort("32767"), 32767);
        check("Port keine Zahl", LocalHttpServer.parsePort("18a"), -1);

        System.out.println("-- Setup");
        check("Schlüssel passt", SetupCheck.keyMismatch("tes", KEY), false);
        check("anderer Schlüssel", SetupCheck.keyMismatch("abc", KEY), true);
        check("kein Schlüssel", SetupCheck.keyMismatch("", KEY), true);
        check("ältere Uhr-App", SetupCheck.keyMismatch(null, KEY), false);
        check("neu installiert: Einrichtung", SetupCheck.showOnStart(false, false), true);
        check("Update mit aktivem Dienst: keine", SetupCheck.showOnStart(false, true), false);
        check("schon erledigt: keine", SetupCheck.showOnStart(true, false), false);
        long t0 = 1_000_000;
        check("wartet", SetupCheck.result(3, 3, 5, 5, 0, t0, t0 + 1000), SetupCheck.Result.WAITING);
        check("Befehl angekommen", SetupCheck.result(3, 4, 5, 6, t0 + 500, t0, t0 + 1000), SetupCheck.Result.RECEIVED);
        check("Hallo, Befehl folgt gleich", SetupCheck.result(3, 4, 5, 5, t0 + 500, t0, t0 + 1000), SetupCheck.Result.WAITING);
        check("Hallo ohne Befehl: Schlüssel", SetupCheck.result(3, 4, 5, 5, t0 + 500, t0,
                t0 + 501 + SetupCheck.KEY_WAIT_MS), SetupCheck.Result.WRONG_KEY);
        check("gar nichts", SetupCheck.result(3, 3, 5, 5, 0, t0, t0 + SetupCheck.NOTHING_MS + 1), SetupCheck.Result.NOTHING);
        check("später doch angekommen", SetupCheck.result(3, 5, 5, 6, t0 + 60_000, t0, t0 + 90_000), SetupCheck.Result.RECEIVED);
        RequestAuth noKey = new RequestAuth(() -> "", () -> now);
        check("leerer Schlüssel: kein Hallo", String.valueOf(noKey.hello("ab")), "null");
        check("leerer Schlüssel gilt nie", noKey.verify("VoiceCommand a b", "/x", new byte[0]), false);

        System.out.println(failed == 0 ? "\nAll tests passed" : "\n" + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static String raw(String request) throws Exception {
        try (Socket s = new Socket("127.0.0.1", 18211)) {
            s.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            s.shutdownOutput();
            return new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8)).readLine();
        }
    }

    static String[] hello() throws Exception {
        String nonce = RequestAuth.newNonce();
        String text = rawBody(RequestAuth.HELLO_PATH, nonce);
        String[] parts = text.split("\n");
        return new String[] {parts[0], parts[1], nonce};
    }

    static String rawBody(String path, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:18211" + path).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        return new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    }

    static String rawAuth(String path, String header, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:18211" + path).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Authorization", header);
        try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        return String.valueOf(c.getResponseCode());
    }

    static String post(String path, String body) throws Exception {
        return request(path, body, "POST");
    }

    static String request(String path, String body, String method) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:18211" + path).openConnection();
        c.setRequestMethod(method);
        if (signKey != null && body != null) {
            lastHeader = RequestAuth.header(signKey, hello()[0], path, body.getBytes(StandardCharsets.UTF_8));
            c.setRequestProperty("Authorization", lastHeader);
        }
        if (language != null) {
            c.setRequestProperty("Accept-Language", language);
        }
        if (options != null) {
            c.setRequestProperty("X-Options", options);
        }
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/plain; charset=utf-8");
            try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
        }
        int status = c.getResponseCode();
        InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
        String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
        return status + " " + text;
    }
}
