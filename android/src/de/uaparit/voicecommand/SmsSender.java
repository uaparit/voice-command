/*
 * Sends an SMS and waits for the result from the mobile network. Blocking: do not
 * call on the UI thread.
 */

package de.uaparit.voicecommand;

import android.Manifest;
import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.telephony.SmsManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

final class SmsSender {
    private static final String TAG = "VoiceCommandService";
    private static final String ACTION = "de.uaparit.voicecommand.SMS_SENT.";
    private static final long TIMEOUT_S = 15;  // below the PKJS time limit (20 s)
    private static final AtomicInteger NEXT = new AtomicInteger();

    private SmsSender() {
    }

    static String send(Context context, String number, String message) {
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "SEND_SMS not granted");
            return I18n.t("SMS fehlgeschlagen", "SMS failed");
        }
        String action = ACTION + NEXT.incrementAndGet();
        AtomicInteger failure = new AtomicInteger(Activity.RESULT_OK);
        BroadcastReceiver receiver = null;
        try {
            SmsManager sm = context.getSystemService(SmsManager.class);
            ArrayList<String> parts = sm.divideMessage(message);
            CountDownLatch pending = new CountDownLatch(parts.size());
            receiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    if (getResultCode() != Activity.RESULT_OK) {
                        failure.set(getResultCode());
                    }
                    pending.countDown();
                }
            };
            context.registerReceiver(receiver, new IntentFilter(action), Context.RECEIVER_NOT_EXPORTED);
            ArrayList<PendingIntent> sent = new ArrayList<>();
            for (int i = 0; i < parts.size(); i++) {
                sent.add(PendingIntent.getBroadcast(context, i, new Intent(action).setPackage(context.getPackageName()),
                        PendingIntent.FLAG_IMMUTABLE));
            }
            sm.sendMultipartTextMessage(number, null, parts, sent, null);
            if (!pending.await(TIMEOUT_S, TimeUnit.SECONDS)) {
                return I18n.t("SMS evtl. gesendet", "SMS maybe sent");
            }
            return error(failure.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return I18n.t("SMS evtl. gesendet", "SMS maybe sent");
        } catch (RuntimeException e) {
            Log.w(TAG, I18n.t("SMS fehlgeschlagen", "SMS failed"), e);
            return I18n.t("SMS fehlgeschlagen", "SMS failed");
        } finally {
            if (receiver != null) {
                context.unregisterReceiver(receiver);
            }
        }
    }

    private static String error(int code) {
        switch (code) {
            case Activity.RESULT_OK:
                return null;
            case SmsManager.RESULT_ERROR_NO_SERVICE:
            case SmsManager.RESULT_ERROR_RADIO_OFF:
                return I18n.t("Kein Netz, nicht gesendet", "No network, not sent");
            default:
                return I18n.t("SMS fehlgeschlagen", "SMS failed");
        }
    }
}
