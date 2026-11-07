/*
 * Sends messages to the Signal bridge (https only). Blocking: do not call on the
 * UI thread.
 */

package de.uaparit.voicecommand;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;

final class SignalClient {
    private static final String TAG = "VoiceCommandService";

    private SignalClient() {
    }

    /** Empty (not set up) or https; over http token and message would be readable. */
    static boolean allowedUrl(String url) {
        String u = url.trim();
        return u.isEmpty() || u.regionMatches(true, 0, "https://", 0, 8);
    }

    static String send(String url, String token, String countryCode, String number, String message) {
        if (url.isEmpty() || token.isEmpty()) {
            return I18n.t("nicht eingerichtet", "not set up");
        }
        if (!allowedUrl(url)) {
            return I18n.t("nur https", "https only");
        }
        String recipient = CommandHandler.toE164(number, countryCode);
        if (recipient == null) {
            return I18n.t("Nummer ungültig", "invalid number");
        }
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            // A redirect could send the token to another server
            c.setInstanceFollowRedirects(false);
            // Together below the PKJS time limit (20 s)
            c.setConnectTimeout(5000);
            c.setReadTimeout(14000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            JSONObject body = new JSONObject();
            body.put("recipient", recipient);
            body.put("message", message);
            try (OutputStream o = c.getOutputStream()) {
                o.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            if (code == 200) {
                return null;
            }
            if (code == 401) {
                return I18n.t("Token falsch", "wrong token");
            }
            if (code == 504) {
                return I18n.t("evtl. gesendet", "maybe sent");
            }
            InputStream err = c.getErrorStream();
            String text = err == null ? "" : new String(LocalHttpServer.readAll(err), StandardCharsets.UTF_8);
            try {
                return new JSONObject(text).optString("error", I18n.t("Fehler ", "error ") + code);
            } catch (JSONException e) {
                return I18n.t("Fehler ", "error ") + code;
            }
        } catch (SocketTimeoutException e) {
            // The message may have gone out anyway: do not simply send again
            Log.w(TAG, "Signal bridge does not answer", e);
            return I18n.t("evtl. gesendet", "maybe sent");
        } catch (IOException | JSONException | IllegalArgumentException e) {
            Log.w(TAG, "Signal bridge not reachable", e);
            return I18n.t("Brücke nicht erreichbar", "bridge not reachable");
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }
}
