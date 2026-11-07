/* Menu "Log": the latest commands and events of the service, newest first. */

package de.uaparit.voicecommand;

import android.content.Context;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

final class LogTab {
    private final Context context;
    private final LinearLayout list;
    private final View view;
    private List<String> shown = new ArrayList<>();

    LogTab(Context context) {
        this.context = context;
        LinearLayout col = Ui.column(context);
        LinearLayout actions = Ui.actions(context);
        actions.addView(Ui.primaryButton(context, I18n.t("Leeren", "Clear"), v -> {
            CommandService.clearLog();
            refresh();
        }));
        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        view = Ui.page(context, Ui.scroll(col), actions, I18n.t("Ergebnisse der letzten 50 Befehle, neueste oben. "
                + "Was du gesagt hast, steht nur bei abgelehnten Befehlen dabei. Ein Neustart des Dienstes leert die "
                + "Liste.", "Results of the last 50 commands, newest first. What you said is only shown for rejected "
                + "commands. Restarting the service clears the list."));
        render(shown);
    }

    View view() {
        return view;
    }

    void refresh() {
        List<String> lines = CommandService.log();
        if (!lines.equals(shown)) {
            shown = lines;
            render(lines);
        }
    }

    private void render(List<String> lines) {
        list.removeAllViews();
        if (lines.isEmpty()) {
            list.addView(Ui.hint(context, I18n.t("Noch keine Befehle.", "No commands yet.")));
            return;
        }
        for (String line : lines) {
            LinearLayout row = new LinearLayout(context);
            Ui.card(context, row);
            TextView t = Ui.text(context, "", 15);
            t.setText(colored(line));
            row.addView(t);
            list.addView(row);
        }
    }

    private static CharSequence colored(String line) {
        int i = line.indexOf("  ");
        if (i < 0 || i + 2 >= line.length()) {
            return line;
        }
        int color;
        switch (line.charAt(i + 2)) {
            case '✓': color = Ui.GREEN; break;
            case '✗': color = Ui.RED; break;
            case '?': color = Ui.ORANGE; break;
            default: return line;
        }
        SpannableString s = new SpannableString(line);
        s.setSpan(new ForegroundColorSpan(color), i + 2, i + 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }
}
