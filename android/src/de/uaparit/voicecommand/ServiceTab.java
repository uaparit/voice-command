/*
 * Tab "Service": status and switch, connection to the watch (port, key),
 * permissions, Signal and self-test. Changes apply only after saving.
 */

package de.uaparit.voicecommand;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

final class ServiceTab {
    private final Activity activity;
    private final Prefs prefs;
    private final Runnable onSaved;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final View view;
    private final ScrollView scroll;
    private final LinearLayout signalBox;
    private final LinearLayout statusBox;
    private final LinearLayout watchBox;
    private TextView status;
    private TextView selfTestResult;
    private Switch enabled;
    private Switch testMode;
    private PortField port;
    private TextView key;
    private EditText signalUrl;
    private EditText signalToken;
    private EditText countryCode;
    private TextView signalTestResult;
    private PermissionRows permissions;
    private Button saveButton;
    private String savedState;
    private int textColor;

    ServiceTab(Activity activity, Prefs prefs, Runnable onSaved, Runnable onSetup) {
        this.activity = activity;
        this.prefs = prefs;
        this.onSaved = onSaved;
        LinearLayout col = Ui.column(activity);
        statusBox = buildStatus();
        col.addView(statusBox);
        watchBox = buildWatch();
        col.addView(watchBox);
        signalBox = buildSignal();
        col.addView(signalBox);
        LinearLayout permissionBox = buildPermissions();
        col.addView(permissionBox);
        Ui.setOpen(statusBox, true);
        Ui.setOpen(watchBox, false);
        Ui.setOpen(signalBox, false);
        Ui.setOpen(permissionBox, !PermissionRows.complete(activity));

        scroll = Ui.scroll(col);
        LinearLayout actions = Ui.actions(activity);
        saveButton = Ui.primaryButton(activity, I18n.t("Speichern", "Save"), v -> save());
        actions.addView(saveButton);
        actions.addView(Ui.primaryButton(activity, I18n.t("Einrichtung erneut starten", "Start setup again"), v -> onSetup.run()));
        view = Ui.page(activity, scroll, actions, I18n.t(
                "Testmodus: Die Uhr zeigt, was erkannt wurde, aber nichts wird ausgeführt: kein Anruf, keine SMS, "
                + "kein Signal, kein Klingeln. Der Selbsttest schickt eine Probe wie die Uhr und ruft niemanden an.\n\n"
                + "Verbindung zur Uhr: Die Uhr-App „Voice Command“ schickt ihre Befehle über die Pebble-App an diesen "
                + "Dienst. Port und Schlüssel müssen dort genau so eingetragen sein (Pebble-App → Voice Command → "
                + "Zahnrad). Den Port nur ändern, wenn eine andere App ihn benutzt. Der Schlüssel wirkt wie ein "
                + "Passwort und schützt vor anderen Apps und Webseiten auf diesem Handy.\n\n"
                + "Signal: nur für Signal-Nachrichten, alles andere funktioniert auch ohne. Die Ländervorwahl gilt nur "
                + "für Nummern ohne +: Aus 0170… wird +49170…. Die Testnachricht nutzt die Werte oben, auch "
                + "ungespeichert; an deine eigene Nummer erscheint sie bei „Notiz an mich“.\n\n"
                + "Berechtigungen: Fehlt etwas, antippen: Android fragt erneut oder öffnet die App-Einstellungen.\n\n"
                + "Änderungen gelten erst nach Speichern.",
                "Test mode: the watch shows what was recognized, but nothing is carried out: no call, no SMS, "
                + "no Signal, no ringing. The self-test sends a probe like the watch and calls nobody.\n\n"
                + "Connection to the watch: the watch app “Voice Command” sends its commands to this service through "
                + "the Pebble app. Port and key must be entered there exactly like this (Pebble app → Voice Command → "
                + "gear). Only change the port if another app uses it. The key works like a password and protects "
                + "against other apps and web pages on this phone.\n\n"
                + "Signal: only for Signal messages, everything else works without it. The country code only applies "
                + "to numbers without +: 0170… becomes +49170…. The test message uses the values above, even "
                + "unsaved; sent to your own number it shows up under “Note to Self”.\n\n"
                + "Permissions: if something is missing, tap it: Android asks again or opens the app settings.\n\n"
                + "Changes apply only after saving."));
        load();
    }

    View view() {
        return view;
    }

    static String masked(String key) {
        if (key.length() <= 3) {
            return key;
        }
        char[] stars = new char[key.length() - 3];
        Arrays.fill(stars, '*');
        return key.substring(0, 3) + new String(stars);
    }

    private Switch toggle(String text) {
        Switch s = new Switch(activity);
        s.setText(text);
        s.setTextColor(textColor);
        int pad = Ui.dp(activity, 8);
        s.setPadding(pad, Ui.dp(activity, 12), pad, Ui.dp(activity, 12));
        return s;
    }

    void highlightTestMode() {
        Ui.setOpen(statusBox, true);
        scroll.post(() -> scroll.smoothScrollTo(0, statusBox.getTop()));
        GradientDrawable flash = new GradientDrawable();
        flash.setCornerRadius(Ui.dp(activity, 8));
        flash.setColor(Ui.ORANGE);
        for (int i = 0; i < 6; i++) {
            final boolean on = i % 2 == 0;
            ui.postDelayed(() -> testMode.setBackground(on ? flash : null), 300 + i * 300L);
        }
    }

    void showSignal() {
        Ui.setOpen(signalBox, true);
        scroll.post(() -> scroll.smoothScrollTo(0, signalBox.getTop()));
    }

    private LinearLayout buildStatus() {
        LinearLayout box = Ui.collapsible(activity, "Status");
        status = Ui.text(activity, "", 15);
        textColor = status.getCurrentTextColor();
        status.setPadding(0, Ui.dp(activity, 6), 0, Ui.dp(activity, 4));
        box.addView(status);
        enabled = toggle(I18n.t("Dienst aktiv", "Service active"));
        box.addView(enabled);
        testMode = toggle(I18n.t("Testmodus", "Test mode"));
        box.addView(testMode);
        box.addView(Ui.button(activity, I18n.t("Selbsttest", "Self-test"), v -> selfTest()));
        selfTestResult = Ui.text(activity, "", 14);
        selfTestResult.setVisibility(View.GONE);
        box.addView(selfTestResult);
        return box;
    }

    private LinearLayout buildWatch() {
        LinearLayout box = Ui.collapsible(activity, I18n.t("Verbindung zur Uhr", "Connection to the watch"));
        port = new PortField(activity, box);
        box.addView(Ui.label(activity, I18n.t("Schlüssel", "Key")));
        key = Ui.text(activity, masked(prefs.key()), 15);
        box.addView(key);
        box.addView(Ui.button(activity, I18n.t("Schlüssel kopieren", "Copy key"), v -> Ui.copySecret(activity, I18n.t("Schlüssel", "Key"), prefs.key())));
        box.addView(Ui.button(activity, I18n.t("Neuen Schlüssel erzeugen", "Create new key"), v -> confirmNewKey()));
        return box;
    }

    private LinearLayout buildSignal() {
        LinearLayout box = Ui.collapsible(activity, "Signal");
        box.addView(Ui.label(activity, I18n.t("Adresse der Signal-Brücke", "Signal bridge address")));
        signalUrl = new EditText(activity);
        signalUrl.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(signalUrl);

        box.addView(Ui.label(activity, "Token"));
        LinearLayout tokenRow = new LinearLayout(activity);
        signalToken = new EditText(activity);
        tokenRow.addView(signalToken, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        Button show = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        show.setOnClickListener(v -> showToken(!tokenVisible(), show));
        tokenRow.addView(show);
        showToken(false, show);
        box.addView(tokenRow);
        box.addView(Ui.hint(activity, I18n.t("BRIDGE_TOKEN der Signal-Brücke, nicht das Token des "
                + "Spracherkennungs-Servers.",
                "BRIDGE_TOKEN of the Signal bridge, not the token of the speech recognition server.")));

        box.addView(Ui.label(activity, I18n.t("Ländervorwahl", "Country code")));
        countryCode = new EditText(activity);
        countryCode.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(countryCode);

        box.addView(Ui.button(activity, I18n.t("Testnachricht senden", "Send test message"), v -> signalTest()));
        signalTestResult = Ui.text(activity, "", 14);
        signalTestResult.setVisibility(View.GONE);
        box.addView(signalTestResult);
        return box;
    }

    private LinearLayout buildPermissions() {
        LinearLayout box = Ui.collapsible(activity, I18n.t("Berechtigungen", "Permissions"));
        permissions = new PermissionRows(activity, box, true);
        box.addView(PermissionRows.networkHint(activity));
        return box;
    }

    void reload() {
        load();
    }

    private void load() {
        enabled.setChecked(prefs.enabled());
        testMode.setChecked(prefs.testMode());
        port.setValue(prefs.port());
        signalUrl.setText(prefs.signalUrl());
        signalToken.setText(prefs.signalToken());
        countryCode.setText(prefs.countryCode());
        savedState = state();
        if (saveButton.getTag() == null) {  // Listener only once
            saveButton.setTag(true);
            TextWatcher watcher = new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { updateSaveButton(); }
            };
            for (EditText e : new EditText[] {port.input(), signalUrl, signalToken, countryCode}) {
                e.addTextChangedListener(watcher);
            }
            enabled.setOnCheckedChangeListener((b, on) -> updateSaveButton());
            testMode.setOnCheckedChangeListener((b, on) -> updateSaveButton());
        }
        updateSaveButton();
    }

    private String state() {
        return enabled.isChecked() + "\n" + testMode.isChecked() + "\n" + port.input().getText()
                + "\n" + signalUrl.getText() + "\n" + signalToken.getText() + "\n" + countryCode.getText();
    }

    boolean dirty() {
        return !state().equals(savedState);
    }

    private void updateSaveButton() {
        saveButton.setVisibility(dirty() ? View.VISIBLE : View.GONE);
    }

    void confirmLeave(Runnable proceed) {
        if (!dirty()) {
            proceed.run();
            return;
        }
        new AlertDialog.Builder(activity)
                .setMessage(I18n.t("Änderungen unter Menü ⋮ → Dienst speichern?", "Save changes under menu ⋮ → Service?"))
                .setPositiveButton(I18n.t("Speichern", "Save"), (d, w) -> {
                    if (save()) {
                        proceed.run();
                    }
                })
                .setNegativeButton(I18n.t("Verwerfen", "Discard"), (d, w) -> {
                    load();
                    proceed.run();
                })
                .setNeutralButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private boolean save() {
        if (!port.validate()) {
            Ui.setOpen(watchBox, true);
            return false;
        }
        if (!SignalClient.allowedUrl(signalUrl.getText().toString())) {
            Ui.setOpen(signalBox, true);
            signalUrl.setError(I18n.t("Nur https://, sonst wären Token und Nachricht im Netz lesbar",
                    "https:// only, otherwise token and message could be read on the network"));
            signalUrl.requestFocus();
            return false;
        }
        prefs.save(enabled.isChecked(), port.value(), testMode.isChecked());
        prefs.saveSignal(signalUrl.getText().toString(), signalToken.getText().toString(),
                countryCode.getText().toString());
        CommandService.restart(activity, prefs.enabled());
        load();
        Toast.makeText(activity, I18n.t("Gespeichert", "Saved"), Toast.LENGTH_SHORT).show();
        onSaved.run();
        ui.postDelayed(() -> {
            refresh();
            port.check();
        }, 500);
        return true;
    }

    private boolean tokenVisible() {
        return signalToken.getInputType() == (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
    }

    private void showToken(boolean visible, Button toggle) {
        signalToken.setInputType(InputType.TYPE_CLASS_TEXT | (visible
                ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD : InputType.TYPE_TEXT_VARIATION_PASSWORD));
        signalToken.setSelection(signalToken.getText().length());
        toggle.setText(visible ? I18n.t("Verbergen", "Hide") : I18n.t("Anzeigen", "Show"));
    }

    private void confirmNewKey() {
        new AlertDialog.Builder(activity)
                .setMessage(I18n.t("Neuen Schlüssel erzeugen? Danach musst du ihn auch in der Pebble-App eintragen.",
                "Create a new key? You then have to enter it in the Pebble app too."))
                .setPositiveButton(I18n.t("Erzeugen", "Create"), (d, w) -> key.setText(masked(prefs.newKey())))
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private void selfTest() {
        final int port = prefs.port();
        final String key = prefs.key();
        show(selfTestResult, I18n.t("Teste …", "Testing …"), 0);
        new Thread(() -> {
            String error = probe(port, key);
            String r = error == null ? I18n.t("✓ Dienst erreichbar", "✓ Service reachable") : error;
            ui.post(() -> show(selfTestResult, r + (dirty() ? I18n.t("\n(gilt für die gespeicherten Werte)", "\n(applies to the saved values)") : ""),
                    error == null ? Ui.GREEN : Ui.RED));
        }, "voicecommand-selftest").start();
    }

    /** Probe like the watch; null on success, else a message. Do not call on the main thread. */
    static String probe(int port, String key) {
        try {
            return selfTest("http://127.0.0.1:" + port, key);
        } catch (IOException | RuntimeException e) {
            return I18n.t("✗ Nicht erreichbar: ", "✗ Not reachable: ") + e.getMessage();
        }
    }

    private static String selfTest(String base, String key) throws IOException {
        String clientNonce = RequestAuth.newNonce();
        String[] hello = post(base + RequestAuth.HELLO_PATH, null, clientNonce);
        String[] parts = hello[1].split("\n");
        if (!hello[0].equals("200") || parts.length != 2
                || !parts[1].equals(RequestAuth.proof(key, clientNonce, parts[0]))) {
            return I18n.t("✗ Antwort ", "✗ Answer ") + hello[0]
                    + I18n.t(": kein echter Dienst oder anderer Schlüssel", ": not the real service or a different key");
        }
        String path = CommandProcessor.PATH + CommandProcessor.SELF_TEST_SUFFIX;
        String[] reply = post(base + path, RequestAuth.header(key, parts[0], path, new byte[0]), "");
        return reply[0].equals("200") ? null : I18n.t("✗ Antwort ", "✗ Answer ") + reply[0] + ": " + reply[1];
    }

    private static String[] post(String url, String auth, String body) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            if (auth != null) {
                c.setRequestProperty("Authorization", auth);
            }
            try (OutputStream o = c.getOutputStream()) {
                o.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            return new String[] {String.valueOf(code),
                    in == null ? "" : new String(LocalHttpServer.readAll(in), StandardCharsets.UTF_8)};
        } finally {
            c.disconnect();
        }
    }

    private void signalTest() {
        List<Contacts.Entry> contacts = Contacts.parse(prefs.contacts());
        if (contacts.isEmpty()) {
            show(signalTestResult, I18n.t("✗ Keine Kontakte: im Reiter Kontakte anlegen.", "✗ No contacts: add some in the Contacts tab."), Ui.RED);
            return;
        }
        String[] names = new String[contacts.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = contacts.get(i).name;
        }
        new AlertDialog.Builder(activity)
                .setTitle(I18n.t("Testnachricht an", "Test message to"))
                .setItems(names, (d, which) -> signalTest(contacts.get(which).number))
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show();
    }

    private void signalTest(String number) {
        final String url = signalUrl.getText().toString().trim();
        final String token = signalToken.getText().toString().trim();
        final String cc = countryCode.getText().toString().trim();
        show(signalTestResult, I18n.t("Sende …", "Sending …"), 0);
        new Thread(() -> {
            String error = SignalClient.send(url, token, cc, number, "Test from Voice Command Service");
            ui.post(() -> show(signalTestResult, error == null ? I18n.t("✓ Gesendet: in Signal nachsehen", "✓ Sent: check Signal")
                    : "✗ Signal: " + error, error == null ? Ui.GREEN : Ui.RED));
        }, "voicecommand-signaltest").start();
    }

    private void show(TextView t, String text, int color) {
        t.setText(text);
        t.setTextColor(color == 0 ? textColor : color);
        t.setVisibility(View.VISIBLE);
    }

    void refresh() {
        status.setText(CommandService.status());
        status.setTextColor(CommandService.running() ? Ui.GREEN : Ui.RED);
        permissions.refresh();
    }

    void onPermissionResult(String[] permissions, int[] results) {
        PermissionRows.onResult(activity, permissions, results);
        refresh();
    }
}
