/*
 * Rings for a due reminder; a separate service because reminders also come without
 * "service active". The reminder is its own notification that stays after ringing.
 * Both on the phone only: on the watch the watch app rings.
 */

package de.uaparit.voicecommand;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

public final class ReminderService extends Service {
    private static final String CHANNEL = "reminders";
    private static final String RINGING_CHANNEL = "reminder_ringing";
    private static final int NOTIFICATION_BASE = 1000;
    private static final int RINGING_NOTIFICATION = 999;

    private static volatile int ringingId;

    private AlarmSound sound;

    static boolean isRinging(int reminderId) {
        return ringingId == reminderId;
    }

    static int notificationId(int reminderId) {
        return NOTIFICATION_BASE + reminderId;
    }

    static void show(Context context, int id, String text) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, I18n.t("Erinnerungen", "Reminders"), NotificationManager.IMPORTANCE_HIGH));
        nm.notify(notificationId(id), notification(context, id, text));
    }

    private static Notification notification(Context context, int id, String text) {
        PendingIntent done = action(context, ReminderReceiver.ACTION_DONE, id, text);
        return new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(I18n.t("Erinnerung", "Reminder"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(done)
                .setDeleteIntent(done)
                .addAction(new Notification.Action.Builder(null, I18n.t("Stopp", "Stop"), done).build())
                .addAction(new Notification.Action.Builder(null, I18n.t("In 10 Minuten", "In 10 minutes"),
                        action(context, ReminderReceiver.ACTION_SNOOZE, id, text)).build())
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setLocalOnly(true)
                .build();
    }

    private static Notification ringing(Context context, int id, String text) {
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(RINGING_CHANNEL,
                I18n.t("Erinnerung klingelt", "Reminder ringing"), NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(context, RINGING_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(I18n.t("Erinnerung klingelt", "Reminder ringing"))
                .setContentText(text)
                .setContentIntent(action(context, ReminderReceiver.ACTION_DONE, id, text))
                .addAction(new Notification.Action.Builder(null, I18n.t("Stopp", "Stop"),
                        action(context, ReminderReceiver.ACTION_DONE, id, text)).build())
                .setLocalOnly(true)
                .build();
    }

    private static PendingIntent action(Context context, String action, int id, String text) {
        return PendingIntent.getBroadcast(context, id, new Intent(context, ReminderReceiver.class)
                .setAction(action)
                .putExtra(ReminderReceiver.EXTRA_ID, id)
                .putExtra(ReminderReceiver.EXTRA_TEXT, text),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        AlarmSound.restoreLeftover(this);
        sound = new AlarmSound(this, this::finish);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        int id = intent.getIntExtra(ReminderReceiver.EXTRA_ID, 0);
        String text = intent.getStringExtra(ReminderReceiver.EXTRA_TEXT);
        startForeground(RINGING_NOTIFICATION, ringing(this, id, text), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        ringingId = id;
        if (!sound.start(RequestOptions.SOUND_RINGTONE.equals(new Prefs(this).reminderSound()))) {
            finish();
        }
        return START_NOT_STICKY;
    }

    private void finish() {
        ringingId = 0;
        sound.stop();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        ringingId = 0;
        sound.stop();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
