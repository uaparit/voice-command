/* "Find my phone": alarm sound with a notification to stop it. */

package de.uaparit.voicecommand;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

final class PhoneRinger {
    static final String ACTION_STOP = "de.uaparit.voicecommand.STOP_RINGING";
    private static final String CHANNEL = "find_phone";
    private static final int NOTIFICATION_ID = 2;

    private final Context context;
    private final AlarmSound sound;

    PhoneRinger(Context context) {
        this.context = context;
        sound = new AlarmSound(context, this::stop);
        context.getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, I18n.t("Handy suchen", "Find phone"), NotificationManager.IMPORTANCE_HIGH));
    }

    synchronized String start() {
        if (!sound.start()) {
            return I18n.t("Klingeln nicht möglich", "Cannot ring");
        }
        context.getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        return null;
    }

    synchronized boolean stop() {
        context.getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        return sound.stop();
    }

    private Notification notification() {
        PendingIntent stop = PendingIntent.getService(context, 1,
                new Intent(context, CommandService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(I18n.t("Handy gefunden?", "Found your phone?"))
                .setContentText(I18n.t("Antippen stoppt das Klingeln", "Tap to stop ringing"))
                .setContentIntent(stop)
                .setDeleteIntent(stop)
                .addAction(new Notification.Action.Builder(null, I18n.t("Stopp", "Stop"), stop).build())
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .build();
    }
}
