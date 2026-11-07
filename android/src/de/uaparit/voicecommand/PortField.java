/*
 * Input field for the port: checks the range while typing and whether the port is free
 * (or used by the service itself).
 */

package de.uaparit.voicecommand;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

final class PortField {
    private final Activity activity;
    private final EditText input;
    private final TextView state;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int generation;
    private int busyPort = -1;

    PortField(Activity activity, LinearLayout box) {
        this.activity = activity;
        box.addView(Ui.label(activity, "Port"));
        input = new EditText(activity);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(input);
        state = Ui.hint(activity, "");
        box.addView(state);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { check(); }
        });
    }

    EditText input() {
        return input;
    }

    void setValue(int port) {
        input.setText(String.valueOf(port));
    }

    int value() {
        return LocalHttpServer.parsePort(input.getText().toString());
    }

    private static String range() {
        return I18n.t("Port von ", "Port from ") + LocalHttpServer.MIN_PORT + I18n.t(" bis ", " to ")
                + LocalHttpServer.MAX_PORT;
    }

    boolean validate() {
        int p = value();
        String error = p < 0 ? range() : p == busyPort ? busy() : null;
        if (error != null) {
            input.setError(error);
            input.requestFocus();
        }
        return error == null;
    }

    private static String busy() {
        return I18n.t("Belegt: Eine andere App benutzt diesen Port. Einen anderen wählen.",
                "In use: another app uses this port. Choose another one.");
    }

    void check() {
        final int p = value();
        final int gen = ++generation;
        if (p < 0) {
            busyPort = -1;
            show("✗  " + range(), Ui.RED);
            return;
        }
        show(I18n.t("Prüfe …", "Checking …"), Ui.hintColor(activity));
        new Thread(() -> {
            boolean own = p == CommandService.boundPort();
            boolean free = own || LocalHttpServer.isFree(p);
            ui.post(() -> {
                if (gen != generation) {
                    return;
                }
                busyPort = free ? -1 : p;
                if (own) {
                    show(I18n.t("✓  Vom Dienst benutzt", "✓  Used by the service"), Ui.GREEN);
                } else if (free) {
                    show(I18n.t("✓  Frei", "✓  Free"), Ui.GREEN);
                } else {
                    show("✗  " + busy(), Ui.RED);
                }
            });
        }, "voicecommand-port").start();
    }

    private void show(String text, int color) {
        state.setText(text);
        state.setTextColor(color);
    }
}
