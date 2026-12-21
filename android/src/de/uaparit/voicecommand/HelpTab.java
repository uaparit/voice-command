/*
 * Tab "Help": what the service does, commands with examples, using the watch
 * and the watch's error messages. All sections collapsible.
 */

package de.uaparit.voicecommand;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import static de.uaparit.voicecommand.I18n.t;

final class HelpTab {
    private HelpTab() {
    }

    private static String[][] errors() {
        return new String[][] {
            {t("Voice Command Service nicht erreichbar.", "Voice Command Service not reachable."),
                t("Dienst läuft nicht (Menü ⋮ → Dienst → Status), Port in Uhr-App und Dienst verschieden oder unter "
                + "GrapheneOS die Berechtigung „Netzwerk“ für Dienst oder Pebble-App aus.",
                "The service is not running (menu ⋮ → Service → Status), the port differs between watch app and "
                + "service, or on GrapheneOS the “Network” permission is off for the service or the Pebble app.")},
            {t("Falsche Antwort vom Dienst.", "Wrong answer from the service."),
                t("Auf dem Port antwortet eine andere App: Port in Uhr-App und Dienst ändern.",
                "Another app answers on this port: change the port in the watch app and the service.")},
            {t("Schlüssel falsch oder fremder Dienst.", "Wrong key or foreign service."),
                t("Schlüssel in Uhr-App und Dienst verschieden (Menü ⋮ → Dienst → Schlüssel kopieren) oder eine "
                + "andere App belegt den Port. Dein Text wurde nicht gesendet.",
                "The key differs between watch app and service (menu ⋮ → Service → Copy key) or another app uses "
                + "the port. Your text was not sent.")},
            {t("Kontakt unbekannt", "Unknown contact"),
                t("Name nicht im Reiter Kontakte oder anders verstanden (die Uhr zeigt, was sie verstanden hat). Bei "
                + "SMS und Signal muss der Name direkt nach „an“, „schreib“ oder „to“ stehen.",
                "Name not in the Contacts tab or understood differently (the watch shows what it understood). For "
                + "SMS and Signal the name must come right after “to”, “text” or “message”.")},
            {t("Unbekannter Befehl", "Unknown command"),
                t("Kein Befehl aus der Liste oben erkannt. Anruf und „Handy suchen“ laufen ohne Bestätigung und "
                + "gelten deshalb nur für kurze, klare Sätze.",
                "No command from the list above was recognized. Calls and “Find my phone” run without "
                + "confirmation, so they only work with short, clear sentences.")},
            {t("Kein Text für …", "No text for …"), t("SMS oder Signal ohne Nachricht.", "SMS or Signal without a message.")},
            {t("Text zu lang, bitte kürzer", "Text too long, please shorten"),
                t("Mehr als die Uhr vor dem Senden zeigen kann (rund 1000 Zeichen).",
                "More than the watch can show before sending (about 1000 characters).")},
            {t("Keine Uhrzeit erkannt", "No time recognized"),
                t("Erinnerung ohne Uhrzeit, Tag oder Tageszeit; die Uhr zeigt, was sie verstanden hat.",
                "Reminder without a time, day or time of day; the watch shows what it understood.")},
            {t("Keine Wiederholungen", "No repeating reminders"),
                t("„jeden Montag“, „montags“: jede Erinnerung klingelt nur einmal.",
                "“every Monday”, “on Mondays”: each reminder rings only once.")},
            {t("Lieber Wochentag sagen", "Say a weekday instead"),
                t("„nächste Woche“ und „Wochenende“ gehen noch nicht, z. B. „am Samstag“ sagen.",
                "“next week” and “weekend” are not supported yet; say e.g. “on Saturday”.")},
            {t("Datum gibt es nicht", "No such date"),
                t("Zum Beispiel „am 31.2.“.", "For example “on February 31st”.")},
            {t("Kein Text für die Erinnerung", "No text for the reminder"),
                t("Nur die Zeit gesagt, aber nicht, woran erinnert werden soll.",
                "Only the time was said, not what to be reminded of.")},
            {t("Zeit liegt in der Vergangenheit", "Time is in the past"),
                t("„heute um …“ mit einer Zeit, die schon vorbei ist.", "“today at …” with a time that has passed.")},
            {t("Text zu lang (max. 140)", "Text too long (max. 140)"),
                t("Erinnerungen dürfen höchstens 140 Zeichen haben. Den Text kürzer sagen.",
                "Reminders may have at most 140 characters. Say the text shorter.")},
            {t("Maximum erreicht (8)", "Maximum reached (8)"),
                t("Erinnerungen sind in der Uhr-App auf „Uhr“ gestellt, und 8 sind schon geplant. Erst eine im "
                + "Reiter Erinnerungen löschen.", "Reminders are set to “Watch” in the watch app and 8 are "
                + "already planned. Delete one in the Reminders tab first.")},
            {t("Zeit schon belegt", "Time already taken"),
                t("Auf der Uhr geht je Minute nur eine Erinnerung.", "The watch allows only one reminder per minute.")},
            {t("Liste unbekannt", "Unknown list"),
                t("„Notiz in …:“ mit einer Liste, die es nicht gibt. Erst „Neue Liste: …“ sagen. Ohne Doppelpunkt "
                + "wird es eine normale Notiz.", "“Note in …:” with a list that does not exist. Say “New list: …” "
                + "first. Without a colon it becomes a normal note.")},
            {t("WhatsApp geht nicht, nur SMS und Signal", "WhatsApp is not supported, only SMS and Signal"),
                t("Ein anderer Messenger wurde genannt (auch Telegram, Threema …). Es wurde nichts gesendet.",
                "Another messenger was named (also Telegram, Threema …). Nothing was sent.")},
            {t("Liste gibt es schon", "List already exists"),
                t("„Neue Liste: …“ mit einem Namen, den es (fast) schon gibt.",
                "“New list: …” with a name that (almost) exists already.")},
            {t("Erinnerung nicht erlaubt", "Reminder not allowed"),
                t("Berechtigung „Wecker“ fehlt (Menü ⋮ → Dienst → Berechtigungen).",
                "The “Alarms” permission is missing (menu ⋮ → Service → Permissions).")},
            {t("Kein Netz, nicht gesendet", "No network, not sent"),
                t("Kein Netz oder Flugmodus.", "No network or airplane mode.")},
            {t("SMS evtl. gesendet", "SMS maybe sent"),
                t("Das Mobilfunknetz hat nicht rechtzeitig geantwortet. Die SMS kann trotzdem rausgegangen sein.",
                "The mobile network did not answer in time. The SMS may have been sent anyway.")},
            {t("Anruf fehlgeschlagen / SMS fehlgeschlagen", "Call failed / SMS failed"),
                t("Berechtigung fehlt (Menü ⋮ → Dienst → Berechtigungen) oder Anrufe und SMS sind im Profil nicht "
                + "erlaubt (Eigentümer-Profil → Mehrere Nutzer).",
                "A permission is missing (menu ⋮ → Service → Permissions) or calls and SMS are not allowed in "
                + "this profile (owner profile → Multiple users).")},
            {t("Auflegen nicht erlaubt", "Hanging up not allowed"),
                t("Berechtigung „Anrufe beenden“ fehlt.", "The “End calls” permission is missing.")},
            {t("Signal: nicht eingerichtet", "Signal: not set up"),
                t("Signal-Adresse oder Token leer (Menü ⋮ → Dienst → Signal).",
                "Signal address or token empty (menu ⋮ → Service → Signal).")},
            {t("Signal: Token falsch", "Signal: wrong token"),
                t("Token passt nicht zum BRIDGE_TOKEN der Signal-Brücke.",
                "The token does not match the BRIDGE_TOKEN of the Signal bridge.")},
            {t("Signal: Brücke nicht erreichbar", "Signal: bridge not reachable"),
                t("Handy offline, Adresse falsch oder Server nicht erreichbar.",
                "Phone offline, wrong address or server not reachable.")},
            {t("Signal: evtl. gesendet", "Signal: maybe sent"),
                t("Die Signal-Brücke hat nicht rechtzeitig geantwortet. Die Nachricht kann trotzdem rausgegangen sein.",
                "The Signal bridge did not answer in time. The message may have been sent anyway.")},
            {t("Signal: Nummer ungültig", "Signal: invalid number"),
                t("Nummer ohne + und ohne passende Ländervorwahl.", "Number without + and without a matching country code.")},
            {t("Abgelaufen, bitte neu sprechen", "Expired, please speak again"),
                t("Mehr als 60 s bis zur Bestätigung, oder der Dienst wurde dazwischen neu gestartet.",
                "More than 60 s until confirmation, or the service was restarted in between.")},
            {t("Keine Antwort vom Dienst.", "No answer from the service."),
                t("Dienst hängt: unter Menü ⋮ → Dienst speichern (startet ihn neu).",
                "The service hangs: save under menu ⋮ → Service (restarts it).")},
        };
    }

    static View build(Context c) {
        LinearLayout col = Ui.column(c);

        LinearLayout about = Ui.collapsible(c, t("Was macht der Dienst?", "What does the service do?"));
        about.addView(Ui.paragraph(c, t("Er führt die Sprachbefehle der Pebble-Uhr-App „Voice Command“ auf diesem "
                + "Handy aus: Die Uhr nimmt auf, die in der Uhr-App gewählte Spracherkennung liefert den Text, die "
                + "Pebble-App reicht ihn an diesen Dienst weiter. Er lauscht nur auf 127.0.0.1 und ist aus dem WLAN "
                + "nicht erreichbar. SMS und Signal gehen erst raus, wenn du sie auf der Uhr bestätigst.",
                "It carries out the voice commands of the Pebble watch app “Voice Command” on this phone: the watch "
                + "records, the speech recognition chosen in the watch app delivers the text, and the Pebble app "
                + "passes it on to this service. It only listens on 127.0.0.1 and cannot be reached from Wi-Fi. "
                + "SMS and Signal messages only go out after you confirm them on the watch.")));
        Ui.setOpen(about, true);
        col.addView(about);

        LinearLayout commands = Ui.collapsible(c, t("Befehle", "Commands"));
        commands.addView(Ui.hint(c, t("Deutsch und Englisch werden immer verstanden. Namen so sagen, wie sie im "
                + "Reiter Kontakte stehen.", "English and German are always understood. Say names the way they "
                + "are written in the Contacts tab.")));
        LinearLayout call = Ui.subCollapsible(c, t("Anrufen", "Call"));
        call.addView(Ui.hint(c, t("Die Uhr fragt vorher, Select wählt. Ist in der Uhr-App „Anrufe bestätigen“ "
                + "aus, wählt sie sofort und fragt nur, wenn ein Name ungefähr passt („Markt“ für Mark).",
                "The watch asks first, Select dials. With “Confirm calls” off in the watch app it dials right away "
                + "and only asks if a name roughly matches (“Marks” for Mark).")));
        call.addView(Ui.bullets(c, t("„Rufe Mama an“", "“Call Mom”"), t("„Mama anrufen“", "“Call Mom please”"),
                t("„Kannst du bitte Mama anrufen“", "“Could you please call Mom”")));
        LinearLayout sms = Ui.subCollapsible(c, "SMS");
        sms.addView(Ui.bullets(c,
                t("„SMS an Lisa: Bin gleich da“", "“Text Lisa I'm running late”"),
                t("„Schreib Lisa, dass ich gleich komme“", "“Send a message to Lisa saying I'll be late”"),
                t("„Schick Papa eine Nachricht: Wir treffen uns um acht“", "“SMS to Dad: we meet at eight”"),
                t("„Sag Lisa, dass ich später komme“", "“Tell Lisa that I'm on my way”")));
        LinearLayout signal = Ui.subCollapsible(c, "Signal");
        signal.addView(Ui.bullets(c,
                t("„Signal an Lisa: Bin gleich da“", "“Signal to Lisa: on my way”"),
                t("„Schreib Lisa per Signal, dass ich gleich da bin“", "“Send Lisa a Signal message saying on my way”"),
                t("„Schick Mama eine Signal-Nachricht: Komme später“", "“Signal message to Mom: I'll be late”")));
        LinearLayout note = Ui.subCollapsible(c, t("Notiz und Liste", "Note and list"));
        note.addView(Ui.hint(c, t("Gespeichert nur in dieser App, Reiter Notizen. Ohne Liste landet sie in "
                + "„Notizen“. Listennamen dürfen ungenau sein („Einkaufsliste“ für „Einkaufen“).",
                "Stored only in this app, Notes tab. Without a list it goes to “Notes”. List names may be "
                + "inexact (“shopping list” for “Shopping”).")));
        note.addView(Ui.bullets(c,
                t("„Notiz: Zahnarzt anrufen“", "“New note: call the dentist”"),
                t("„Merk dir: Parkplatz Ebene 3“", "“Jot down parking level 3”"),
                t("„Neue Liste: Einkaufen“", "“New list: shopping”"),
                t("„Neue Notiz in Einkaufen: Kartoffeln“", "“Note in shopping: potatoes”"),
                t("„Notiz in Einkaufsliste: Milch“", "“Note into my shopping list: milk”")));
        LinearLayout reminder = Ui.subCollapsible(c, t("Erinnerung", "Reminder"));
        reminder.addView(Ui.hint(c, t("Klingelt wie ein Wecker, auch im Lautlos-Modus, höchstens 60 s; in der Uhr-App "
                + "auch als normaler Klingelton einstellbar. Stoppen oder „In 10 Minuten“ in der "
                + "Benachrichtigung. In der Uhr-App lassen sich Erinnerungen stattdessen auf die Uhr legen. Liste im Reiter Erinnerungen. Ohne Uhrzeit: morgens 8, "
                + "mittags 12, nachmittags 15, abends 19 Uhr, nur ein Tag 9 Uhr. Ein Wochentag meint den nächsten "
                + "solchen Tag; ein Datum ohne Jahr das nächste solche Datum.",
                "Rings like an alarm, even in silent mode, for at most 60 s; can be set to the normal ringtone in "
                + "the watch app. Stop or “In 10 minutes” in the notification. In the "
                + "watch app reminders can be moved to the watch instead. List in the Reminders tab. Without a time: morning 8, noon 12, afternoon 3 pm, "
                + "evening 7 pm, only a day 9 am. A weekday means the next such day; a date without a year the next "
                + "such date.")));
        reminder.addView(Ui.bullets(c,
                t("„Erinnere mich um 18 Uhr, die Wäsche zu holen“", "“Remind me at 6 pm to get the laundry”"),
                t("„Erinnere mich in 20 Minuten an den Kuchen“", "“Remind me in 20 minutes to check the cake”"),
                t("„Erinnere mich morgen um 8 an den Müll“", "“Remind me tomorrow at 8 am to take out the trash”"),
                t("„Erinnere mich am Freitag um 18 Uhr an den Sport“", "“Remind me on Friday at 6 pm to go to the gym”"),
                t("„Erinnere mich am 12. Mai an Omas Geburtstag“", "“Remind me on May 12th about Grandma's birthday”"),
                t("„Erinnere mich um halb sieben an den Kuchen“", "“Remind me at half past six to call Lisa”"),
                t("„Erinnere mich heute Abend, Mama anzurufen“", "“Don't let me forget the keys tonight”")));
        LinearLayout findPhone = Ui.subCollapsible(c, t("Handy suchen", "Find phone"));
        findPhone.addView(Ui.hint(c, t("Weckerton in voller Lautstärke, auch im Lautlos-Modus, höchstens 60 s.",
                "Alarm sound at full volume, even in silent mode, for at most 60 s.")));
        findPhone.addView(Ui.bullets(c,
                t("„Suche Handy“", "“Find my phone”"),
                t("„Wo ist mein Handy?“", "“Where is my phone?”"),
                t("„Handy klingeln lassen“", "“Ring my phone”"),
                t("„Ich finde mein Handy nicht“", "“I can't find my phone”")));
        LinearLayout light = Ui.subCollapsible(c, t("Taschenlampe", "Flashlight"));
        light.addView(Ui.hint(c, t("Schaltet die Taschenlampe am Handy an oder aus, ohne Bestätigung.",
                "Turns the phone's flashlight on or off, without confirmation.")));
        light.addView(Ui.bullets(c,
                t("„Taschenlampe an“", "“Flashlight on”"),
                t("„Taschenlampe aus“", "“Flashlight off”"),
                t("„Mach das Licht an“", "“Turn on the flashlight”")));
        for (LinearLayout group : new LinearLayout[] {call, sms, signal, note, reminder, findPhone, light}) {
            Ui.setOpen(group, false);
            commands.addView(group);
        }
        Ui.setOpen(commands, false);
        col.addView(commands);

        LinearLayout watch = Ui.collapsible(c, t("Auf der Uhr", "On the watch"));
        watch.addView(Ui.bullets(c,
                t("Select oder doppelt tippen: Aufnahme starten und beenden",
                        "Select or double tap: start and stop recording"),
                t("Back während der Aufnahme: verwerfen, das Handy wertet sie nicht aus",
                        "Back while recording: discard, the phone does not process it"),
                t("SMS, Signal, Notiz, Liste, Erinnerung, unsicherer Anruf: Select bestätigt, Back verwirft; nach "
                        + "60 s verfällt sie", "SMS, Signal, note, list, reminder, uncertain call: Select confirms, "
                        + "Back discards; it expires after 60 s"),
                t("Langer Text in der Vorschau: Up/Down oder mit dem Finger wischen blättert",
                        "Long text in the preview: Up/Down or swipe with your finger to scroll"),
                t("Anruf: Select legt auf, Back geht zum Startbildschirm ohne aufzulegen",
                        "Call: Select hangs up, Back returns to the start screen without hanging up"),
                t("Handy suchen: Back stoppt das Klingeln (oder die Benachrichtigung am Handy)",
                        "Find phone: Back stops the ringing (or the notification on the phone)"),
                t("Erinnerung auf der Uhr: hat Vorrang vor allem anderen; Back stoppt, Up/Down blättert",
                        "Reminder on the watch: takes priority over everything; Back stops, Up/Down scrolls")));
        Ui.setOpen(watch, false);
        col.addView(watch);

        LinearLayout errors = Ui.collapsible(c, t("Fehler auf der Uhr", "Errors on the watch"));
        for (String[] e : errors()) {
            errors.addView(Ui.label(c, e[0]));
            errors.addView(Ui.hint(c, e[1]));
        }
        Ui.setOpen(errors, false);
        col.addView(errors);

        return Ui.scroll(col);
    }
}
