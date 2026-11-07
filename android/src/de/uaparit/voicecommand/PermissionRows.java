/*
 * Rows with ✓/✗ per permission, plus battery optimization and alarms; tapping asks
 * again or opens the settings. For the Service tab and the setup.
 */

package de.uaparit.voicecommand;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class PermissionRows {
    static final int REQUEST_PERMISSION = 12;
    private static final String[][] PERMISSIONS = {
        {Manifest.permission.CALL_PHONE, I18n.t("Telefon", "Phone"), I18n.t("Anrufe starten", "Start calls")},
        {Manifest.permission.ANSWER_PHONE_CALLS, I18n.t("Anrufe beenden", "End calls"),
            I18n.t("Auflegen von der Uhr", "Hang up from the watch")},
        {Manifest.permission.SEND_SMS, "SMS", I18n.t("SMS senden", "Send SMS")},
        {Manifest.permission.POST_NOTIFICATIONS, I18n.t("Benachrichtigungen", "Notifications"),
            I18n.t("Dienst-Anzeige und „Handy gefunden?“", "Service notification and “Found your phone?”")},
        {Manifest.permission.READ_CONTACTS, I18n.t("Kontakte (optional)", "Contacts (optional)"),
            I18n.t("nur für „Mehrere aus Telefonbuch importieren“", "only for “Import several from phone book”")},
    };
    private static final int REQUIRED = PERMISSIONS.length - 1;

    private final Activity activity;
    private final int count;
    private final TextView[] rows;
    private final TextView batteryRow;
    private final TextView alarmRow;
    private final int textColor;

    PermissionRows(Activity activity, LinearLayout box, boolean withOptional) {
        this.activity = activity;
        count = withOptional ? PERMISSIONS.length : REQUIRED;
        rows = new TextView[count];
        for (int i = 0; i < count; i++) {
            final String permission = PERMISSIONS[i][0];
            rows[i] = row(v -> activity.requestPermissions(new String[] {permission}, REQUEST_PERMISSION));
            box.addView(rows[i]);
        }
        batteryRow = row(v -> activity.startActivity(batteryIntent(activity)));
        box.addView(batteryRow);
        alarmRow = row(v -> activity.startActivity(alarmIntent(activity)));
        box.addView(alarmRow);
        textColor = batteryRow.getCurrentTextColor();
    }

    static TextView networkHint(Activity activity) {
        return Ui.hint(activity, I18n.t("Unter GrapheneOS außerdem „Netzwerk“ einschalten (App-Info → "
                + "Berechtigungen), sonst ist der Dienst auch auf 127.0.0.1 nicht erreichbar. Das kann die App "
                + "nicht selbst prüfen.",
                "On GrapheneOS also turn on “Network” (App info → permissions), otherwise "
                + "the service is not reachable even on 127.0.0.1. The app cannot check this itself."));
    }

    static String[] missing(Activity activity) {
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < REQUIRED; i++) {
            if (activity.checkSelfPermission(PERMISSIONS[i][0]) != PackageManager.PERMISSION_GRANTED) {
                missing.add(PERMISSIONS[i][0]);
            }
        }
        return missing.toArray(new String[0]);
    }

    static boolean complete(Activity activity) {
        return missing(activity).length == 0 && battery(activity) && alarms(activity);
    }

    static Intent batteryIntent(Activity activity) {
        return new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + activity.getPackageName()));
    }

    static Intent alarmIntent(Activity activity) {
        return new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + activity.getPackageName()));
    }

    static boolean battery(Activity activity) {
        return activity.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(activity.getPackageName());
    }

    static boolean alarms(Activity activity) {
        return activity.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }

    private TextView row(View.OnClickListener onClick) {
        TextView t = Ui.text(activity, "", 15);
        t.setPadding(0, Ui.dp(activity, 8), 0, Ui.dp(activity, 8));
        t.setOnClickListener(onClick);
        return t;
    }

    void refresh() {
        for (int i = 0; i < count; i++) {
            boolean granted = activity.checkSelfPermission(PERMISSIONS[i][0]) == PackageManager.PERMISSION_GRANTED;
            mark(rows[i], granted, i >= REQUIRED, PERMISSIONS[i][1], PERMISSIONS[i][2]);
        }
        mark(batteryRow, battery(activity), false, I18n.t("Akku-Optimierung aus", "Battery optimization off"),
                I18n.t("sonst schläft der Dienst bei gesperrtem Handy", "otherwise the service sleeps while the phone is locked"));
        mark(alarmRow, alarms(activity), false,
                I18n.t("Wecker", "Alarms"), I18n.t("Erinnerungen pünktlich auslösen", "Fire reminders on time"));
    }

    private void mark(TextView row, boolean ok, boolean optional, String name, String purpose) {
        row.setText((ok ? "✓  " : optional ? "–  " : "✗  ") + name + "\n     " + purpose);
        row.setTextColor(ok ? Ui.GREEN : optional ? textColor : Ui.RED);
        row.setClickable(!ok);
    }

    static void onResult(Activity activity, String[] permissions, int[] results) {
        if (permissions.length > 0 && results.length > 0 && results[0] != PackageManager.PERMISSION_GRANTED
                && !activity.shouldShowRequestPermissionRationale(permissions[0])) {
            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + activity.getPackageName())));
        }
    }
}
