/*
 * Setup in 7 steps: welcome, permissions, service, watch app, contacts, test
 * command, Signal. Shows on first start and via the button in the Service tab.
 * Checks the test command itself and detects a wrong key.
 */

package de.uaparit.voicecommand;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class SetupGuide {
    interface Host {
        void finishSetup(boolean openSignal);

        void settingsChanged();
    }

    static final int REQUEST_PERMISSIONS = 13;
    private static final int STEPS = 7;
    private static final int TEST_STEP = 5;

    private final Activity activity;
    private final Prefs prefs;
    private final ContactsTab contacts;
    private final Host host;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final View view;
    private final TextView counter;
    private final LinearLayout body;
    private final ScrollView scroll;
    private final Button backButton;
    private final Button nextButton;
    private final List<Runnable> live = new ArrayList<>();
    private int step;
    // "Allow": 0 permissions, 1 battery, 2 alarms, -1 done
    private int allowStage = -1;
    private boolean left;
    private int hellosAtStart;
    private int commandsAtStart;
    private long testStarted;

    SetupGuide(Activity activity, Prefs prefs, ContactsTab contacts, Host host) {
        this.activity = activity;
        this.prefs = prefs;
        this.contacts = contacts;
        this.host = host;

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        counter = Ui.hint(activity, "");
        counter.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 16), Ui.dp(activity, 16), 0);
        root.addView(counter);
        body = Ui.column(activity);
        scroll = Ui.scroll(body);
        root.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = new LinearLayout(activity);
        int pad = Ui.dp(activity, 8);
        bar.setPadding(pad, pad, pad, pad);
        backButton = barButton(I18n.t("Zurück", "Back"), v -> back());
        bar.addView(backButton);
        bar.addView(barButton(I18n.t("Guide überspringen", "Skip guide"), v -> host.finishSetup(false)));
        nextButton = barButton("", v -> next());
        bar.addView(nextButton);
        root.addView(bar);
        view = root;
    }

    private Button barButton(String text, View.OnClickListener click) {
        Button b = new Button(activity);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return b;
    }

    View view() {
        return view;
    }

    int step() {
        return step;
    }

    void show(int index) {
        step = Math.max(0, Math.min(STEPS - 1, index));
        live.clear();
        body.removeAllViews();
        counter.setText(I18n.t("Einrichtung ", "Setup ") + (step + 1) + " / " + STEPS);
        backButton.setEnabled(step > 0);
        nextButton.setText(step == STEPS - 1 ? I18n.t("Fertig", "Done") : I18n.t("Weiter", "Next"));
        switch (step) {
            case 0: welcome(); break;
            case 1: permissions(); break;
            case 2: service(); break;
            case 3: watch(); break;
            case 4: contactList(); break;
            case TEST_STEP: test(); break;
            default: signal(); break;
        }
        scroll.scrollTo(0, 0);
        refresh();
    }

    private void next() {
        if (step == STEPS - 1) {
            host.finishSetup(false);
        } else {
            show(step + 1);
        }
    }

    boolean back() {
        if (step == 0) {
            return false;
        }
        show(step - 1);
        return true;
    }

    private void continueAllow() {
        left = false;
        if (allowStage == 0) {
            allowStage = 1;
            String[] missing = PermissionRows.missing(activity);
            if (missing.length > 0) {
                activity.requestPermissions(missing, REQUEST_PERMISSIONS);
                return;
            }
        }
        if (allowStage == 1) {
            allowStage = 2;
            if (!PermissionRows.battery(activity) && open(PermissionRows.batteryIntent(activity))) {
                return;
            }
        }
        if (allowStage == 2) {
            allowStage = -1;
            if (!PermissionRows.alarms(activity) && open(PermissionRows.alarmIntent(activity))) {
                return;
            }
        }
        allowStage = -1;
        refresh();
    }

    private boolean open(Intent intent) {
        try {
            activity.startActivity(intent);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    void onPause() {
        left = true;
        ui.removeCallbacks(ticker);
    }

    /** Continue as soon as the user is back from the dialog or the settings page. */
    void onResume() {
        if (step == TEST_STEP) {
            ui.removeCallbacks(ticker);
            ui.post(ticker);
        }
        if (left && allowStage >= 0) {
            continueAllow();
        }
    }

    /** Without a dialog (permanently denied) there is no onResume: continue directly. */
    void onPermissionsResult() {
        if (!left && allowStage >= 0) {
            continueAllow();
        }
        refresh();
    }

    void refresh() {
        for (Runnable r : live) {
            r.run();
        }
    }

    private void title(String de, String en) {
        TextView t = Ui.heading(activity, I18n.t(de, en), 22);
        t.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 4));
        body.addView(t);
    }

    private void text(String de, String en) {
        body.addView(Ui.paragraph(activity, I18n.t(de, en)));
    }

    private void hint(String de, String en) {
        body.addView(Ui.hint(activity, I18n.t(de, en)));
    }

    private TextView statusLine() {
        TextView t = Ui.text(activity, "", 16);
        t.setPadding(0, Ui.dp(activity, 12), 0, Ui.dp(activity, 4));
        body.addView(t);
        return t;
    }

    private static void mark(TextView t, String text, int color) {
        t.setText(text);
        t.setTextColor(color);
    }

    private void welcome() {
        title("Willkommen", "Welcome");
        text("Voice Command Service führt aus, was du in die Uhr sprichst: anrufen, SMS oder Signal schicken, "
                + "Notizen und Erinnerungen speichern, das Handy klingeln lassen.",
                "Voice Command Service carries out what you say into your watch: call, send an SMS or a Signal "
                + "message, save notes and reminders, make the phone ring.");
        body.addView(Ui.label(activity, I18n.t("Du brauchst", "You need")));
        body.addView(Ui.bullets(activity,
                I18n.t("Pebble Time 2 oder Pebble Round 2 mit Firmware 4.44.3 oder neuer",
                        "Pebble Time 2 or Pebble Round 2 with firmware 4.44.3 or newer"),
                I18n.t("die Pebble-App auf diesem Handy", "the Pebble app on this phone"),
                I18n.t("die Uhr-App „Voice Command“, das Mikrofon dafür in der Pebble-App erlaubt",
                        "the watch app “Voice Command”, with the microphone allowed in the Pebble app")));
        body.addView(Ui.label(activity, I18n.t("Am besten vorher", "Best done first")));
        body.addView(Ui.bullets(activity,
                I18n.t("Voice Command auf der Uhr installieren", "Install Voice Command on the watch"),
                I18n.t("in der Pebble-App bei Voice Command einmal die Einstellungen (Zahnrad) öffnen; dort "
                        + "trägst du später den Schlüssel ein",
                        "open the settings of Voice Command (gear) in the Pebble app once; that is where you "
                        + "enter the key later")));
        hint("Dauert etwa 5 Minuten. Überspringen geht jederzeit; die Einrichtung startet wieder über "
                + "Menü ⋮ → Dienst → „Einrichtung erneut starten“.",
                "Takes about 5 minutes. You can skip at any time and start it again from menu ⋮ → Service → "
                + "“Start setup again”.");
    }

    private void permissions() {
        title("Berechtigungen", "Permissions");
        text("Damit der Dienst anrufen, SMS senden und auflegen kann und auch bei gesperrtem Handy wach bleibt.",
                "So the service can call, send SMS and hang up, and stays awake while the phone is locked.");
        body.addView(Ui.button(activity, I18n.t("Erlauben", "Allow"), v -> {
            allowStage = 0;
            continueAllow();
        }));
        hint("Fragt nacheinander alles ab, was noch fehlt: Berechtigungen, Akku-Optimierung, Wecker. Bei "
                + "„Wecker“ öffnet Android eine Einstellungsseite: Schalter an, dann zurück.",
                "Asks for everything still missing, one after another: permissions, battery optimization, alarms. "
                + "For alarms Android opens a settings page: turn the switch on, then go back.");
        PermissionRows rows = new PermissionRows(activity, body, false);
        live.add(rows::refresh);
        body.addView(PermissionRows.networkHint(activity));
    }

    private void service() {
        title("Dienst starten", "Start the service");
        text("Der Dienst läuft im Hintergrund und wartet auf Befehle von der Uhr. Er ist nur auf diesem Handy "
                + "erreichbar (127.0.0.1) und nimmt nur Befehle mit deinem Schlüssel an.",
                "The service runs in the background and waits for commands from the watch. It can only be "
                + "reached on this phone (127.0.0.1) and only accepts commands with your key.");
        text("Zuerst im Testmodus: Die Uhr zeigt, was verstanden wurde, aber nichts wird ausgeführt.",
                "First in test mode: the watch shows what was understood, but nothing is carried out.");
        PortField port = new PortField(activity, body);
        port.setValue(prefs.port());
        hint("Nur ändern, wenn eine andere App diesen Port schon benutzt. Den Port trägst du im nächsten Schritt "
                + "auch in der Uhr-App ein.",
                "Only change it if another app already uses this port. You enter the port in the watch app in "
                + "the next step as well.");
        TextView probe = Ui.text(activity, "", 15);
        body.addView(Ui.button(activity, I18n.t("Im Testmodus starten", "Start in test mode"), v -> {
            if (!port.validate()) {
                return;
            }
            prefs.save(true, port.value(), true);
            CommandService.restart(activity, true);
            host.settingsChanged();
            ui.postDelayed(() -> {
                refresh();
                port.check();
                selfTest(probe);
            }, 800);
        }));
        TextView status = statusLine();
        body.addView(probe);
        body.addView(Ui.button(activity, I18n.t("Selbsttest", "Self-test"), v -> selfTest(probe)));
        hint("Schickt eine Probe an den Dienst, so wie es die Uhr tut. Ruft niemanden an.",
                "Sends a probe to the service, just like the watch does. Calls nobody.");
        live.add(() -> {
            boolean on = CommandService.running();
            mark(status, (on ? "✓  " : "✗  ") + CommandService.status(), on ? Ui.GREEN : Ui.RED);
        });
    }

    private void selfTest(TextView out) {
        final int port = prefs.port();
        final String key = prefs.key();
        mark(out, I18n.t("Teste …", "Testing …"), Ui.hintColor(activity));
        new Thread(() -> {
            String error = ServiceTab.probe(port, key);
            ui.post(() -> mark(out, error == null ? I18n.t("✓  Dienst erreichbar", "✓  Service reachable")
                    : error + I18n.t("\nUnter GrapheneOS: Berechtigung „Netzwerk“ prüfen (Schritt Berechtigungen).",
                    "\nOn GrapheneOS: check the “Network” permission (step Permissions)."),
                    error == null ? Ui.GREEN : Ui.RED));
        }, "voicecommand-setup").start();
    }

    private void watch() {
        title("Uhr-App verbinden", "Connect the watch app");
        text("Öffne in der Pebble-App bei Voice Command die Einstellungen (Zahnrad). Im Reiter „Dienst“, "
                + "Block „Voice Command Service“:",
                "In the Pebble app, open the settings of Voice Command (gear). In the tab “Service”, box "
                + "“Voice Command Service”:");
        body.addView(Ui.bullets(activity,
                I18n.t("Haken bei „An Voice Command Service senden“ setzen; erst dann erscheinen Port und Schlüssel",
                        "Check “Send to Voice Command Service”; only then do port and key appear"),
                "Port: " + prefs.port(),
                I18n.t("Schlüssel: hier kopieren und dort einfügen. Steht dort schon ein alter, das Feld vorher "
                        + "leeren", "Key: copy it here and paste it there. If an old one is there, clear the field first"),
                I18n.t("Ganz unten „Speichern & schließen“", "“Save & close” at the very bottom")));
        body.addView(Ui.button(activity, I18n.t("Schlüssel kopieren", "Copy key"),
                v -> Ui.copySecret(activity, I18n.t("Schlüssel", "Key"), prefs.key())));
        body.addView(Ui.label(activity, I18n.t("Spracherkennung", "Speech recognition")));
        hint("Am einfachsten ist Pebble-Diktat (Standard): nichts einzustellen. Im selben Reiter lassen sich auch "
                + "Groq (eigener API-Schlüssel) oder ein eigener pebble-stt-Server wählen.",
                "Pebble dictation (default) is the easiest: nothing to set up. In the same tab you can also choose "
                + "Groq (your own API key) or your own pebble-stt server.");
    }

    private void contactList() {
        title("Kontakte", "Contacts");
        text("Der Dienst hat eine eigene Kontaktliste. Trage Namen so ein, wie du sie sagst: „Mama“, nicht "
                + "„Erika Müller“.",
                "The service has its own contact list. Enter names the way you say them: “Mom”, not "
                + "“Erika Miller”.");
        body.addView(Ui.button(activity, I18n.t("Aus Telefonbuch wählen", "Pick from phone book"), v -> contacts.pick()));
        body.addView(Ui.button(activity, I18n.t("Mehrere aus Telefonbuch importieren", "Import several from phone book"),
                v -> contacts.importMany()));
        body.addView(Ui.button(activity, I18n.t("Neuer Kontakt", "New contact"), v -> contacts.newContact()));
        TextView status = statusLine();
        hint("Einzeln wählen braucht keine Berechtigung, mehrere importieren fragt einmal nach dem Zugriff auf "
                + "die Kontakte. Importierte Namen danach auf das kürzen, was du sagst (Reiter Kontakte, antippen).",
                "Picking one needs no permission; importing several asks once for access to your contacts. "
                + "Afterwards shorten imported names to what you say (Contacts tab, tap an entry).");
        live.add(() -> {
            List<Contacts.Entry> entries = Contacts.parse(prefs.contacts());
            StringBuilder names = new StringBuilder();
            for (Contacts.Entry e : entries) {
                names.append(names.length() > 0 ? ", " : "").append(e.name);
            }
            mark(status, entries.isEmpty() ? I18n.t("✗  Noch keine Kontakte", "✗  No contacts yet")
                    : "✓  " + entries.size() + (entries.size() == 1 ? I18n.t(" Kontakt: ", " contact: ")
                    : I18n.t(" Kontakte: ", " contacts: ")) + names,
                    entries.isEmpty() ? Ui.RED : Ui.GREEN);
        });
    }

    private String testName() {
        List<Contacts.Entry> entries = Contacts.parse(prefs.contacts());
        return entries.isEmpty() ? I18n.t("Mama", "Mom") : entries.get(0).name;
    }

    private void startTest() {
        hellosAtStart = SetupCheck.hellos();
        commandsAtStart = SetupCheck.commands();
        testStarted = System.currentTimeMillis();
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (step == TEST_STEP && view.isAttachedToWindow()) {
                refresh();
                ui.postDelayed(this, 1000);
            }
        }
    };

    private void test() {
        startTest();
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 1000);
        title("Testbefehl", "Test command");
        TextView warning = Ui.text(activity, "", 15);
        warning.setPadding(0, Ui.dp(activity, 4), 0, Ui.dp(activity, 4));
        body.addView(warning);
        text("Starte Voice Command auf der Uhr, drücke Select und sag:",
                "Start Voice Command on the watch, press Select and say:");
        String name = testName();
        TextView phrase = Ui.heading(activity, I18n.t("„Kannst du bitte " + name + " anrufen“",
                "“Could you please call " + name + "”"), 20);
        phrase.setPadding(0, Ui.dp(activity, 8), 0, 0);
        body.addView(phrase);
        hint("Danach Select drücken. Im Testmodus zeigt die Uhr „(Test) " + name + "“, niemand wird angerufen.",
                "Then press Select. In test mode the watch shows “(Test) " + name + "”, nobody is called.");
        hint("Das Pebble-Diktat erkennt die Sprache selbst und liegt bei sehr kurzen Sätzen manchmal daneben "
                + "(z. B. Russisch). Darum der etwas längere Satz. Klappt es trotzdem nicht: in der Uhr-App Groq mit "
                + "fester Sprache wählen.",
                "Pebble dictation detects the language by itself and sometimes gets very short sentences wrong. "
                + "That is why the sentence is a bit longer. If it still fails, choose Groq with a fixed language "
                + "in the watch app.");
        TextView result = statusLine();
        Button retry = Ui.button(activity, I18n.t("Nochmal versuchen", "Try again"), v -> {
            startTest();
            refresh();
        });
        body.addView(retry);
        Button testToggle = Ui.button(activity, "", v -> {
            prefs.saveTestMode(!prefs.testMode());
            CommandService.restart(activity, prefs.enabled());
            host.settingsChanged();
            refresh();
        });
        body.addView(testToggle);
        hint("Ausschalten erst, wenn der Test geklappt hat: Danach werden Befehle wirklich ausgeführt. Später "
                + "findest du den Schalter unter Menü ⋮ → Dienst → Status; solange er an ist, steht oben eine "
                + "orange Leiste.",
                "Only turn it off once the test worked: after that, commands are really carried out. Later you "
                + "find the switch under menu ⋮ → Service → Status; while it is on, an orange bar shows at the top.");
        live.add(() -> {
            if (!CommandService.running()) {
                mark(warning, I18n.t("✗  Der Dienst läuft nicht: zurück zu „Dienst starten“.",
                        "✗  The service is not running: go back to “Start the service”."), Ui.RED);
            } else if (!prefs.testMode()) {
                mark(warning, I18n.t("Testmodus ist aus: Der Anruf wird wirklich gewählt.",
                        "Test mode is off: the call is really placed."), Ui.ORANGE);
            } else {
                warning.setText("");
            }
            warning.setVisibility(warning.getText().length() > 0 ? View.VISIBLE : View.GONE);
            testToggle.setText(prefs.testMode() ? I18n.t("Testmodus ausschalten", "Turn off test mode")
                    : I18n.t("Testmodus einschalten", "Turn on test mode"));
            long now = System.currentTimeMillis();
            SetupCheck.Result r = SetupCheck.result(hellosAtStart, SetupCheck.hellos(), commandsAtStart,
                    SetupCheck.commands(), SetupCheck.lastHello(), testStarted, now);
            retry.setVisibility(r == SetupCheck.Result.WAITING ? View.GONE : View.VISIBLE);
            switch (r) {
                case RECEIVED:
                    mark(result, I18n.t("✓  Befehl angekommen. Was verstanden wurde, steht auf der Uhr und unter "
                            + "Menü ⋮ → Log.",
                            "✓  Command received. What was understood is shown on the watch and under menu ⋮ → Log."),
                            Ui.GREEN);
                    break;
                case WRONG_KEY:
                    mark(result, "✗  " + wrongKey(SetupCheck.lastPrefix()), Ui.RED);
                    break;
                case NOTHING:
                    mark(result, I18n.t("Nichts angekommen. Ist in der Uhr-App „An Voice Command Service senden“ an, "
                            + "Port " + prefs.port() + " und der Schlüssel eingetragen? Was zeigt die Uhr? Danach "
                            + "„Nochmal versuchen“.",
                            "Nothing received. In the watch app, is “Send to Voice Command Service” on, port "
                            + prefs.port() + " and the key entered? What does the watch show? Then tap “Try again”."),
                            Ui.ORANGE);
                    break;
                default:
                    long left = Math.max(0, (SetupCheck.NOTHING_MS - (now - testStarted) + 999) / 1000);
                    mark(result, SetupCheck.hellos() > hellosAtStart
                            ? I18n.t("Die Uhr meldet sich …", "The watch is getting in touch …")
                            : I18n.t("Warte auf deinen Befehl von der Uhr … noch " + left + " s",
                            "Waiting for your command from the watch … " + left + " s left"), Ui.hintColor(activity));
                    break;
            }
        });
    }

    private String wrongKey(String watchPrefix) {
        String own = prefs.key().substring(0, RequestAuth.KEY_PREFIX) + "…";
        String fix = I18n.t(" In der Pebble-App bei Voice Command (Zahnrad) den Schlüssel neu einfügen und unten "
                + "„Speichern & schließen“ tippen, nicht Zurück.",
                " In the Pebble app open Voice Command (gear), paste the key again and tap “Save & close” at the bottom, "
                + "not back.");
        if (watchPrefix == null) {
            return I18n.t("Die Uhr erreicht den Dienst, aber der Schlüssel stimmt nicht.",
                    "The watch reaches the service, but the key does not match.") + fix;
        }
        if (watchPrefix.isEmpty()) {
            return I18n.t("In der Uhr-App ist kein Schlüssel gespeichert.", "No key is saved in the watch app.") + fix;
        }
        if (SetupCheck.keyMismatch(watchPrefix, prefs.key())) {
            return I18n.t("Die Uhr-App hat einen anderen Schlüssel: „" + watchPrefix + "…“, richtig ist „" + own + "“.",
                    "The watch app has a different key: “" + watchPrefix + "…”, the right one is “" + own + "”.") + fix;
        }
        return I18n.t("Der Schlüssel der Uhr-App beginnt richtig mit „" + own + "“, der Rest stimmt nicht.",
                "The key in the watch app starts correctly with “" + own + "”, but the rest does not match.") + fix;
    }

    private void signal() {
        title("Signal (optional)", "Signal (optional)");
        text("Nur für Signal-Nachrichten. Dafür brauchst du eine eigene Signal-Brücke auf einem Server "
                + "(eigenes Projekt, siehe dessen Anleitung). Ohne sie melden Signal-Befehle „Signal: nicht "
                + "eingerichtet“, alles andere funktioniert.",
                "Only for Signal messages. You need your own Signal bridge on a server (separate project, see "
                + "its guide). Without it Signal commands answer “Signal: not set up”, everything else works.");
        body.addView(Ui.button(activity, I18n.t("Signal einrichten", "Set up Signal"), v -> host.finishSetup(true)));
        hint("Beendet die Einrichtung und öffnet den Block Signal im Reiter Dienst.",
                "Finishes setup and opens the Signal box in the Service tab.");
        body.addView(Ui.label(activity, I18n.t("Fertig", "Done")));
        text("Alle Befehle und Formulierungen stehen unter Menü ⋮ → Hilfe. Die Einrichtung startet wieder über "
                + "Menü ⋮ → Dienst → „Einrichtung erneut starten“.",
                "All commands and phrasings are under menu ⋮ → Help. Setup starts again from menu ⋮ → Service → "
                + "“Start setup again”.");
    }
}
