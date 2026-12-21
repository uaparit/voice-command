/*
 * Foreground service: starts the HTTP server on 127.0.0.1 and executes the watch app's
 * commands (call, SMS, Signal, reminder, note, find my phone, flashlight). Also answers the watch
 * app's requests without a voice command: version, reminders for the watch, status and
 * stop of a reminder. Keeps the log.
 */

package de.uaparit.voicecommand;

import android.Manifest;
import android.app.ForegroundServiceStartNotAllowedException;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.IBinder;
import android.telecom.TelecomManager;
import android.util.Log;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

public final class CommandService extends Service {
    private static final String TAG = "VoiceCommandService";
    private static final String CHANNEL = "service";
    private static final int NOTIFICATION_ID = 1;
    private static final int MAX_LOG = 50;

    private static final ArrayDeque<String> LOG = new ArrayDeque<>();
    // Text only when shown: the app language can change while the service runs
    private static volatile Supplier<String> status = CommandService::stopped;
    private static volatile boolean running;
    private static volatile int boundPort;

    private Prefs prefs;
    private CommandProcessor processor;
    private LocalHttpServer server;
    private PhoneRinger ringer;

    static void start(Context context) {
        context.startForegroundService(new Intent(context, CommandService.class));
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, CommandService.class));
    }

    static void restart(Context context, boolean enabled) {
        stop(context);
        if (enabled) {
            start(context);
        }
    }

    static String status() {
        return status.get();
    }

    static boolean running() {
        return running;
    }

    static int boundPort() {
        return boundPort;
    }

    static synchronized List<String> log() {
        return new ArrayList<>(LOG);
    }

    static synchronized void clearLog() {
        LOG.clear();
    }

    private static synchronized void addLog(String line) {
        String time = new SimpleDateFormat("HH:mm", Locale.GERMAN).format(new Date());
        LOG.addFirst(time + "  " + line);
        while (LOG.size() > MAX_LOG) {
            LOG.removeLast();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = new Prefs(this);
        AlarmSound.restoreLeftover(this);
        ringer = new PhoneRinger(this);
        processor = new CommandProcessor(new CommandProcessor.Config() {
            @Override public Map<String, String> contacts() {
                return CommandHandler.parseContacts(prefs.contacts());
            }
            @Override public List<String> noteLists() { return Notes.listNames(CommandService.this); }
            @Override public boolean testMode() { return prefs.testMode(); }
            @Override public List<Long> watchReminderTimes() {
                if (!RequestOptions.SOUND_SILENT.equals(prefs.reminderSound())) {
                    return null;
                }
                List<Long> times = new ArrayList<>();
                for (Reminders.Entry e : Reminders.list(CommandService.this)) {
                    times.add(e.at);
                }
                return times;
            }
        }, new CommandProcessor.Actions() {
            @Override public boolean call(String number) { return CommandService.this.call(number); }
            @Override public String sms(String number, String message) {
                return SmsSender.send(CommandService.this, number, message);
            }
            @Override public String signal(String number, String message) { return CommandService.this.signal(number, message); }
            @Override public String hangup() { return CommandService.this.hangup(); }
            @Override public String ring() { return ringer.start(); }
            @Override public boolean stopRing() { return ringer.stop(); }
            @Override public String flashlight(boolean on) { return CommandService.this.flashlight(on); }
            @Override public String remind(long atMillis, String text) {
                return Reminders.add(CommandService.this, atMillis, text);
            }
            @Override public String note(String list, String text) { return Notes.add(CommandService.this, list, text); }
            @Override public String newList(String name) { return Notes.addList(CommandService.this, name); }
        }, System::currentTimeMillis);
        server = new LocalHttpServer(this::handle, new RequestAuth(prefs::key, System::currentTimeMillis),
                this::onHello);
        createChannel();
    }

    private void createChannel() {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, I18n.t("Dienst", "Service"), NotificationManager.IMPORTANCE_LOW));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && PhoneRinger.ACTION_STOP.equals(intent.getAction())) {
            ringer.stop();
            if (server.isRunning()) {
                return START_STICKY;
            }
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        try {
            startForeground(NOTIFICATION_ID, notification(I18n.t("Startet ...", "Starting ...")),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } catch (ForegroundServiceStartNotAllowedException e) {
            status = () -> I18n.t("Android lässt den Start im Hintergrund nicht zu: App öffnen und speichern",
                    "Android does not allow starting in the background: open the app and save");
            Log.w(TAG, "Background start not allowed", e);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        int port = prefs.port();
        try {
            server.start(port);
            boundPort = port;
            running = true;
            boolean test = prefs.testMode();
            status = () -> I18n.t("Läuft auf 127.0.0.1:", "Running on 127.0.0.1:") + port
                    + (test ? I18n.t(" (Testmodus)", " (test mode)") : "");
        } catch (IOException e) {
            boundPort = 0;
            running = false;
            String reason = e.getMessage();
            status = () -> "Port " + port + I18n.t(" belegt oder gesperrt: ", " in use or blocked: ") + reason;
            Log.w(TAG, "Port " + port + ": " + reason);
        }
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification(status()));
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // App language changed: notification and channel name in the new one
        createChannel();
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification(status()));
    }

    @Override
    public void onDestroy() {
        server.stop();
        ringer.stop();
        boundPort = 0;
        running = false;
        status = CommandService::stopped;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }

    private static String stopped() {
        return I18n.t("Dienst gestoppt", "Service stopped");
    }

    private void onHello(String watchPrefix) {
        SetupCheck.hello(System.currentTimeMillis(), watchPrefix);
        String key = prefs.key();
        if (SetupCheck.keyMismatch(watchPrefix, key)) {
            addLog(watchPrefix.isEmpty()
                    ? I18n.t("✗ Uhr-App ohne Schlüssel", "✗ Watch app has no key")
                    : I18n.t("✗ Uhr-App mit anderem Schlüssel: „", "✗ Watch app has a different key: “") + watchPrefix
                    + I18n.t("…“ statt „", "…” instead of “") + key.substring(0, RequestAuth.KEY_PREFIX)
                    + I18n.t("…“", "…”"));
        }
    }

    private LocalHttpServer.Response handle(String path, String body) {
        String sound = RequestOptions.current().reminderSound;
        if (sound != null) {
            prefs.saveReminderSound(sound);
        }
        LocalHttpServer.Response watch = watchRequest(path, body);
        if (watch != null) {
            SetupCheck.ignoreHello();
            return watch;
        }
        LocalHttpServer.Response r = processor.handle(path, body);
        if (path.equals(CommandProcessor.PATH + CommandProcessor.SELF_TEST_SUFFIX)) {
            SetupCheck.ignoreHello();
        } else if (r.status != 404) {
            SetupCheck.command();
        }
        if (r.status != 404) {
            addLog(processor.lastLog());
        }
        return r;
    }

    private LocalHttpServer.Response watchRequest(String path, String body) {
        String suffix = path.startsWith(CommandProcessor.PATH) ? path.substring(CommandProcessor.PATH.length()) : "";
        switch (suffix) {
            case CommandProcessor.VERSION_SUFFIX:
                return new LocalHttpServer.Response(200, Ui.versionName(this));
            case CommandProcessor.REMINDERS_SUFFIX: {
                StringBuilder sb = new StringBuilder();
                for (Reminders.Entry e : Reminders.list(this)) {
                    sb.append(e.id).append('\t').append(e.at / 1000).append('\t').append(e.text).append('\n');
                }
                return new LocalHttpServer.Response(200, sb.toString());
            }
            case CommandProcessor.REMINDER_STATUS_SUFFIX:
            case CommandProcessor.REMINDER_STOP_SUFFIX: {
                int id;
                try {
                    id = Integer.parseInt(body.trim());
                } catch (NumberFormatException e) {
                    return new LocalHttpServer.Response(400, "Bad id");
                }
                if (suffix.equals(CommandProcessor.REMINDER_STATUS_SUFFIX)) {
                    return new LocalHttpServer.Response(200, Reminders.status(this, id));
                }
                ReminderReceiver.stop(this, id);
                addLog(I18n.t("✓ Erinnerung auf der Uhr gestoppt", "✓ Reminder stopped on the watch"));
                return new LocalHttpServer.Response(200, "OK");
            }
            default:
                return null;
        }
    }

    private String signal(String number, String message) {
        return SignalClient.send(prefs.signalUrl(), prefs.signalToken(), prefs.countryCode(), number, message);
    }

    @SuppressWarnings("deprecation")  // endCall still works with ANSWER_PHONE_CALLS
    private String hangup() {
        if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            return I18n.t("Auflegen nicht erlaubt", "Hanging up not allowed");
        }
        try {
            return getSystemService(TelecomManager.class).endCall() ? null : CommandProcessor.NO_CALL;
        } catch (SecurityException e) {
            Log.w(TAG, "endCall denied", e);
            return I18n.t("Auflegen nicht erlaubt", "Hanging up not allowed");
        }
    }

    // setTorchMode needs no CAMERA permission; use the back camera that has a flash
    private String flashlight(boolean on) {
        CameraManager cm = getSystemService(CameraManager.class);
        if (cm == null) {
            return I18n.t("Keine Taschenlampe", "No flashlight");
        }
        try {
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics ch = cm.getCameraCharacteristics(id);
                Boolean hasFlash = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing = ch.get(CameraCharacteristics.LENS_FACING);
                if (Boolean.TRUE.equals(hasFlash)
                        && (facing == null || facing == CameraCharacteristics.LENS_FACING_BACK)) {
                    cm.setTorchMode(id, on);
                    return null;
                }
            }
            return I18n.t("Keine Taschenlampe", "No flashlight");
        } catch (CameraAccessException | IllegalArgumentException | IllegalStateException e) {
            Log.w(TAG, "setTorchMode failed", e);
            return I18n.t("Taschenlampe nicht möglich", "Flashlight not available");
        }
    }

    private boolean call(String number) {
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "CALL_PHONE not granted");
            return false;
        }
        Uri uri = Uri.fromParts("tel", number, null);
        try {
            getSystemService(TelecomManager.class).placeCall(uri, new Bundle());
            return true;
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "placeCall failed, trying ACTION_CALL", e);
        }
        try {
            startActivity(new Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "ACTION_CALL failed", e);
            return false;
        }
    }
}
