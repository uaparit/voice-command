/*
 * After a phone restart or an update: restore the alarm volume if ringing was
 * interrupted, reschedule all reminders and start the service if it is switched on.
 */

package de.uaparit.voicecommand;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            return;
        }
        AlarmSound.restoreLeftover(context);
        Reminders.scheduleAll(context);  // Missed ones fire right away
        if (new Prefs(context).enabled()) {
            CommandService.start(context);
        }
    }
}
