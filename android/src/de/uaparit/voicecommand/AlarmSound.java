/*
 * Alarm sound for reminders and "Find my phone", at most 60 s with vibration.
 * As an alarm at full alarm volume, even in silent mode; afterwards the old volume
 * applies again. The old one is also saved in the settings: if Android kills the app
 * while ringing, restoreLeftover() restores it on the next start.
 * As a ringtone at ringer volume, silent in silent mode.
 */

package de.uaparit.voicecommand;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.util.Log;

import java.io.IOException;

final class AlarmSound {
    private static final String TAG = "VoiceCommandService";
    private static final long MAX_MS = 60_000;
    // Several at once: the volume from before stays remembered
    private static int playing;
    private static int savedVolume = -1;

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable timeout;
    private MediaPlayer player;
    private boolean counted;

    AlarmSound(Context context, Runnable onTimeout) {
        this.context = context;
        this.timeout = onTimeout;
    }

    synchronized boolean start() {
        return start(false);
    }

    synchronized boolean start(boolean ringtone) {
        stop();
        if (!ringtone) {
            raiseVolume();
        }
        int usage = ringtone ? AudioAttributes.USAGE_NOTIFICATION_RINGTONE : AudioAttributes.USAGE_ALARM;
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(usage)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build());
            player.setDataSource(context, sound(ringtone));
            player.setLooping(true);
            player.prepare();
            player.start();
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Ringing failed", e);
            stop();
            return false;
        }
        vibrate(usage);
        main.postDelayed(timeout, MAX_MS);
        return true;
    }

    synchronized boolean stop() {
        main.removeCallbacks(timeout);
        restoreVolume();
        if (player == null) {
            return false;
        }
        try {
            player.stop();
        } catch (IllegalStateException ignored) {
        }
        player.release();
        player = null;
        vibrator().cancel();
        return true;
    }

    private void raiseVolume() {
        synchronized (AlarmSound.class) {
            counted = true;
            if (playing++ > 0) {
                return;
            }
            AudioManager am = context.getSystemService(AudioManager.class);
            try {
                savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM);
                new Prefs(context).saveAlarmVolume(savedVolume);
                am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            } catch (SecurityException e) {
                Log.w(TAG, "Alarm volume not changeable", e);
                savedVolume = -1;
                new Prefs(context).saveAlarmVolume(-1);
            }
        }
    }

    private void restoreVolume() {
        synchronized (AlarmSound.class) {
            if (!counted) {
                return;
            }
            counted = false;
            if (--playing > 0 || savedVolume < 0) {
                return;
            }
            setAlarmVolume(context, savedVolume);
            savedVolume = -1;
        }
    }

    /** After an abort while ringing: restore the old alarm volume. */
    static void restoreLeftover(Context context) {
        synchronized (AlarmSound.class) {
            if (playing > 0) {
                return;
            }
            int volume = new Prefs(context).alarmVolume();
            if (volume >= 0) {
                setAlarmVolume(context, volume);
            }
        }
    }

    private static void setAlarmVolume(Context context, int volume) {
        try {
            context.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, volume, 0);
        } catch (SecurityException e) {
            Log.w(TAG, "Alarm volume not restored", e);
        }
        new Prefs(context).saveAlarmVolume(-1);
    }

    private Uri sound(boolean ringtone) {
        int first = ringtone ? RingtoneManager.TYPE_RINGTONE : RingtoneManager.TYPE_ALARM;
        for (int type : new int[] {first, RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE,
                RingtoneManager.TYPE_NOTIFICATION}) {
            Uri uri = RingtoneManager.getActualDefaultRingtoneUri(context, type);
            if (uri != null) {
                return uri;
            }
        }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
    }

    /** As an alarm, vibrate even in silent mode; as a ringtone, follow the settings for calls. */
    @SuppressWarnings("deprecation")
    private void vibrate(int usage) {
        VibrationEffect pattern = VibrationEffect.createWaveform(new long[] {0, 800, 400}, 0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator().vibrate(pattern, VibrationAttributes.createForUsage(usage == AudioAttributes.USAGE_ALARM
                    ? VibrationAttributes.USAGE_ALARM : VibrationAttributes.USAGE_RINGTONE));
        } else {
            vibrator().vibrate(pattern, new AudioAttributes.Builder().setUsage(usage).build());
        }
    }

    private Vibrator vibrator() {
        return context.getSystemService(VibratorManager.class).getDefaultVibrator();
    }
}
