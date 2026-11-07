/*
 * Reminders: one line each with id, time, text. setAlarmClock fires on time even in
 * deep sleep. For the watch also the status per id: open (scheduled), due (fired,
 * not stopped) or off (done or deleted).
 */

package de.uaparit.voicecommand;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class Reminders {
    private static final String TAG = "VoiceCommandService";

    static final class Entry {
        final int id;
        final long at;
        final String text;

        Entry(int id, long at, String text) {
            this.id = id;
            this.at = at;
            this.text = text;
        }
    }

    private Reminders() {
    }

    static synchronized List<Entry> list(Context context) {
        List<Entry> result = new ArrayList<>();
        for (String line : new Prefs(context).reminders().split("\n")) {
            String[] parts = line.split("\t", 3);
            if (parts.length == 3) {
                try {
                    result.add(new Entry(Integer.parseInt(parts[0]), Long.parseLong(parts[1]), parts[2]));
                } catch (NumberFormatException e) {
                    Log.w(TAG, "Reminder not readable", e);
                }
            }
        }
        result.sort(Comparator.comparingLong(e -> e.at));
        return result;
    }

    private static void store(Context context, List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : entries) {
            sb.append(e.id).append('\t').append(e.at).append('\t').append(e.text).append('\n');
        }
        new Prefs(context).saveReminders(sb.toString());
    }

    static synchronized String add(Context context, long at, String text) {
        List<Entry> entries = list(context);
        // Never reuse ids: the watch asks by id
        Prefs prefs = new Prefs(context);
        int id = prefs.nextReminderId();
        for (Entry e : entries) {
            id = Math.max(id, e.id + 1);
        }
        prefs.saveNextReminderId(id + 1);
        Entry entry = new Entry(id, at, text.replaceAll("\\s+", " ").trim());
        if (!schedule(context, entry)) {
            return I18n.t("Erinnerung nicht erlaubt", "Reminder not allowed");
        }
        entries.add(entry);
        store(context, entries);
        return null;
    }

    static synchronized Entry remove(Context context, int id) {
        List<Entry> entries = list(context);
        for (Entry e : entries) {
            if (e.id == id) {
                entries.remove(e);
                store(context, entries);
                context.getSystemService(AlarmManager.class).cancel(fireIntent(context, id));
                return e;
            }
        }
        return null;
    }

    static final String STATUS_PENDING = "open";
    static final String STATUS_DUE = "due";
    static final String STATUS_DONE = "off";
    private static final int MAX_DUE = 20;

    static synchronized String status(Context context, int id) {
        for (Entry e : list(context)) {
            if (e.id == id) {
                return STATUS_PENDING;
            }
        }
        return dueIds(context).contains(String.valueOf(id)) ? STATUS_DUE : STATUS_DONE;
    }

    static synchronized void setDue(Context context, int id, boolean due) {
        List<String> ids = dueIds(context);
        ids.remove(String.valueOf(id));
        if (due) {
            ids.add(String.valueOf(id));
        }
        // Otherwise ones not stopped on the watch stay forever
        while (ids.size() > MAX_DUE) {
            ids.remove(0);
        }
        new Prefs(context).saveDueReminders(String.join(",", ids));
    }

    private static List<String> dueIds(Context context) {
        List<String> ids = new ArrayList<>();
        for (String id : new Prefs(context).dueReminders().split(",")) {
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }
        return ids;
    }

    static synchronized void scheduleAll(Context context) {
        for (Entry e : list(context)) {
            schedule(context, e);
        }
    }

    private static boolean schedule(Context context, Entry e) {
        PendingIntent show = PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        try {
            context.getSystemService(AlarmManager.class)
                    .setAlarmClock(new AlarmManager.AlarmClockInfo(e.at, show), fireIntent(context, e.id));
            return true;
        } catch (SecurityException ex) {
            Log.w(TAG, "Alarms not allowed", ex);
            return false;
        }
    }

    private static PendingIntent fireIntent(Context context, int id) {
        return PendingIntent.getBroadcast(context, id, new Intent(context, ReminderReceiver.class)
                .setAction(ReminderReceiver.ACTION_FIRE).putExtra(ReminderReceiver.EXTRA_ID, id),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
