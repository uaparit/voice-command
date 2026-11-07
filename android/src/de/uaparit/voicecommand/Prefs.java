/*
 * All service settings in SharedPreferences. The key names are stored data:
 * change them only with a migration.
 */

package de.uaparit.voicecommand;

import android.content.Context;
import android.content.SharedPreferences;

import java.security.SecureRandom;

final class Prefs {
    static final int DEFAULT_PORT = 1821;

    private static final String FILE = "settings";
    private static final String ENABLED = "enabled";
    private static final String PORT = "port";
    private static final String CONTACTS = "contacts";
    private static final String TEST_MODE = "test_mode";
    private static final String SIGNAL_URL = "signal_url";
    private static final String SIGNAL_TOKEN = "signal_token";
    private static final String COUNTRY_CODE = "country_code";
    private static final String REMINDERS = "reminders";
    private static final String NOTES = "notes";
    private static final String KEY = "key";
    private static final String SETUP_DONE = "setup_done";
    private static final String REMINDER_SOUND = "reminder_sound";
    private static final String NEXT_REMINDER = "next_reminder_id";
    private static final String DUE_REMINDERS = "due_reminders";
    private static final String ALARM_VOLUME = "alarm_volume_before";
    private static final String KEY_CHARS = "abcdefghijkmnpqrstuvwxyz23456789";
    private static final int KEY_LENGTH = 24;

    private final SharedPreferences sp;

    Prefs(Context context) {
        sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    boolean enabled() { return sp.getBoolean(ENABLED, false); }
    int port() { return sp.getInt(PORT, DEFAULT_PORT); }
    String contacts() { return sp.getString(CONTACTS, ""); }
    boolean testMode() { return sp.getBoolean(TEST_MODE, true); }
    String signalUrl() { return sp.getString(SIGNAL_URL, "").trim(); }
    String signalToken() { return sp.getString(SIGNAL_TOKEN, "").trim(); }
    String countryCode() { return sp.getString(COUNTRY_CODE, "+49").trim(); }
    boolean setupDone() { return sp.getBoolean(SETUP_DONE, false); }
    /** RequestOptions.SOUND_ALARM, SOUND_RINGTONE or SOUND_SILENT. */
    String reminderSound() { return sp.getString(REMINDER_SOUND, RequestOptions.SOUND_ALARM); }

    void saveReminderSound(String sound) {
        if (!sound.equals(reminderSound())) {
            sp.edit().putString(REMINDER_SOUND, sound).apply();
        }
    }

    /** Alarm volume before ringing; -1 if there is nothing to restore. */
    int alarmVolume() { return sp.getInt(ALARM_VOLUME, -1); }

    void saveAlarmVolume(int volume) {
        sp.edit().putInt(ALARM_VOLUME, volume).apply();
    }

    int nextReminderId() { return sp.getInt(NEXT_REMINDER, 1); }

    void saveNextReminderId(int id) {
        sp.edit().putInt(NEXT_REMINDER, id).apply();
    }

    String dueReminders() { return sp.getString(DUE_REMINDERS, ""); }

    void saveDueReminders(String ids) {
        sp.edit().putString(DUE_REMINDERS, ids).apply();
    }

    void setupDone(boolean done) {
        sp.edit().putBoolean(SETUP_DONE, done).apply();
    }

    void saveTestMode(boolean testMode) {
        sp.edit().putBoolean(TEST_MODE, testMode).apply();
    }

    /** Created on first use; threads share it, hence synchronized. */
    String key() {
        synchronized (Prefs.class) {
            String key = sp.getString(KEY, "");
            return key.isEmpty() ? newKey() : key;
        }
    }

    String newKey() {
        synchronized (Prefs.class) {
            SecureRandom r = new SecureRandom();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < KEY_LENGTH; i++) {
                sb.append(KEY_CHARS.charAt(r.nextInt(KEY_CHARS.length())));
            }
            sp.edit().putString(KEY, sb.toString()).apply();
            return sb.toString();
        }
    }

    void saveSignal(String url, String token, String countryCode) {
        sp.edit()
          .putString(SIGNAL_URL, url.trim())
          .putString(SIGNAL_TOKEN, token.trim())
          .putString(COUNTRY_CODE, countryCode.trim())
          .apply();
    }

    String reminders() { return sp.getString(REMINDERS, ""); }

    void saveReminders(String reminders) {
        sp.edit().putString(REMINDERS, reminders).apply();
    }

    String notes() { return sp.getString(NOTES, ""); }

    void saveNotes(String notes) {
        sp.edit().putString(NOTES, notes).apply();
    }

    void saveContacts(String contacts) {
        sp.edit().putString(CONTACTS, contacts).apply();
    }

    void save(boolean enabled, int port, boolean testMode) {
        sp.edit()
          .putBoolean(ENABLED, enabled)
          .putInt(PORT, port)
          .putBoolean(TEST_MODE, testMode)
          .apply();
    }
}
