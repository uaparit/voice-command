/*
 * German or English: per request like the watch (Accept-Language), otherwise like
 * the phone. English is the default.
 */

package de.uaparit.voicecommand;

import java.util.Locale;

final class I18n {
    private static final ThreadLocal<Boolean> REQUEST = new ThreadLocal<>();

    private I18n() {
    }

    static boolean de() {
        Boolean de = REQUEST.get();
        return de != null ? de : "de".equals(Locale.getDefault().getLanguage());
    }

    static String t(String de, String en) {
        return de() ? de : en;
    }

    static void setRequest(String language) {
        if (language == null || language.isEmpty()) {
            REQUEST.remove();
        } else {
            REQUEST.set(language.toLowerCase(Locale.ROOT).startsWith("de"));
        }
    }
}
