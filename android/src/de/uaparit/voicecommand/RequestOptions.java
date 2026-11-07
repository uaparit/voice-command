/*
 * Watch app settings from the X-Options header, per request like I18n,
 * e.g. "confirm-calls,reminder-ringtone". Unknown parts are ignored.
 */

package de.uaparit.voicecommand;

import java.util.Arrays;
import java.util.List;

final class RequestOptions {
    static final String HEADER = "x-options";
    static final String SOUND_ALARM = "alarm";
    static final String SOUND_RINGTONE = "ringtone";
    // Reminders on the watch only: phone completely silent
    static final String SOUND_SILENT = "silent";
    private static final RequestOptions NONE = new RequestOptions(false, null);
    private static final ThreadLocal<RequestOptions> CURRENT = new ThreadLocal<>();

    final boolean confirmCalls;
    /** Phone sound for reminders; null: not in the request, the saved setting applies. */
    final String reminderSound;

    private RequestOptions(boolean confirmCalls, String reminderSound) {
        this.confirmCalls = confirmCalls;
        this.reminderSound = reminderSound;
    }

    static RequestOptions parse(String header) {
        if (header == null) {
            return NONE;
        }
        List<String> parts = Arrays.asList(header.trim().split("\\s*,\\s*"));
        String sound = null;
        for (String s : new String[] {SOUND_ALARM, SOUND_RINGTONE, SOUND_SILENT}) {
            if (parts.contains("reminder-" + s)) {
                sound = s;
            }
        }
        return new RequestOptions(parts.contains("confirm-calls"), sound);
    }

    static RequestOptions current() {
        RequestOptions o = CURRENT.get();
        return o != null ? o : NONE;
    }

    static void set(RequestOptions options) {
        if (options == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(options);
        }
    }
}
