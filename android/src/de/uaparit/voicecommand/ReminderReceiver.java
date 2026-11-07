/*
 * Alarm events of reminders: due (notification and ringing on the phone, or silent
 * if they ring on the watch), stop and "In 10 minutes".
 */

package de.uaparit.voicecommand;

import android.app.ForegroundServiceStartNotAllowedException;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

public final class ReminderReceiver extends BroadcastReceiver {
    static final String ACTION_FIRE = "de.uaparit.voicecommand.REMINDER";
    static final String ACTION_DONE = "de.uaparit.voicecommand.REMINDER_DONE";
    static final String ACTION_SNOOZE = "de.uaparit.voicecommand.REMINDER_SNOOZE";
    static final String EXTRA_ID = "id";
    static final String EXTRA_TEXT = "text";
    private static final long SNOOZE_MS = 10 * 60_000;

    static void stop(Context context, int id) {
        Reminders.setDue(context, id, false);
        if (ReminderService.isRinging(id)) {
            context.stopService(new Intent(context, ReminderService.class));
        }
        context.getSystemService(NotificationManager.class).cancel(ReminderService.notificationId(id));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        int id = intent.getIntExtra(EXTRA_ID, 0);
        if (ACTION_FIRE.equals(action)) {
            Reminders.Entry entry = Reminders.remove(context, id);
            if (entry != null) {
                Reminders.setDue(context, entry.id, true);
                if (RequestOptions.SOUND_SILENT.equals(new Prefs(context).reminderSound())) {
                    return;  // rings on the watch
                }
                ReminderService.show(context, entry.id, entry.text);
                try {
                    context.startForegroundService(new Intent(context, ReminderService.class)
                            .putExtra(EXTRA_ID, entry.id).putExtra(EXTRA_TEXT, entry.text));
                } catch (ForegroundServiceStartNotAllowedException e) {
                    Log.w("VoiceCommandService", "Ringing not allowed", e);
                }
            }
            return;
        }
        stop(context, id);
        if (ACTION_SNOOZE.equals(action)) {
            Reminders.add(context, System.currentTimeMillis() + SNOOZE_MS, intent.getStringExtra(EXTRA_TEXT));
        }
    }
}
