/* Tab "Reminders": scheduled reminders with their time, tap to delete. */

package de.uaparit.voicecommand;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

final class RemindersTab {
    private final Context context;
    private final LinearLayout list;
    private final View view;
    private String shown;

    RemindersTab(Context context) {
        this.context = context;
        LinearLayout col = Ui.column(context);
        String info = I18n.t("Geplant per Sprache, z. B. „Erinnere mich um 18 Uhr, die Wäsche zu holen“. "
                + "Sie klingeln wie ein Wecker, auch im Lautlos-Modus. Gespeichert nur in dieser App. "
                + "Antippen zum Löschen.",
                "Set by voice, e.g. “Remind me at 6 pm to get the laundry”. They ring like an alarm, even in "
                + "silent mode. Stored only in this app. Tap to delete.");
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        view = Ui.page(context, Ui.scroll(col), Ui.actions(context), info);
        refresh();
    }

    View view() {
        return view;
    }

    void refresh() {
        List<Reminders.Entry> entries = Reminders.list(context);
        StringBuilder key = new StringBuilder();
        for (Reminders.Entry e : entries) {
            key.append(e.id).append(' ').append(e.at).append('\n');
        }
        LocalDateTime now = LocalDateTime.now();
        key.append(now.toLocalDate());  // "tomorrow" is no longer right after midnight
        if (key.toString().equals(shown)) {
            return;
        }
        shown = key.toString();
        list.removeAllViews();
        if (entries.isEmpty()) {
            list.addView(Ui.hint(context, I18n.t("Keine geplant.", "None planned.")));
        }
        for (Reminders.Entry e : entries) {
            list.addView(row(e, ReminderParser.describe(
                    LocalDateTime.ofInstant(Instant.ofEpochMilli(e.at), ZoneId.systemDefault()), now)));
        }
    }

    private View row(Reminders.Entry e, String time) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        Ui.card(context, row);
        row.addView(Ui.heading(context, time, 17));
        TextView text = Ui.text(context, e.text, 15);
        row.addView(text);
        row.setOnClickListener(v -> new AlertDialog.Builder(context)
                .setMessage(I18n.t("Erinnerung löschen?", "Delete reminder?") + "\n\n" + time + ": " + e.text)
                .setPositiveButton(I18n.t("Löschen", "Delete"), (d, w) -> {
                    Reminders.remove(context, e.id);
                    refresh();
                })
                .setNegativeButton(I18n.t("Abbrechen", "Cancel"), null)
                .show());
        return row;
    }
}
