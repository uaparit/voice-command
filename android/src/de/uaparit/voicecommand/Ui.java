/*
 * UI building blocks without XML layouts: texts, buttons, boxes, collapsible
 * sections, colors for light and dark.
 */

package de.uaparit.voicecommand;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.PersistableBundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

final class Ui {
    static final int GREEN = 0xFF43A047;
    static final int RED = 0xFFE53935;
    static final int ORANGE = 0xFFFB8C00;
    static final int BLUE = 0xFF2A7DE1;  // as in the app icon
    private static final int RIPPLE = 0x33888888;

    private Ui() {
    }

    private static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static int headingColor(Context c) {
        return night(c) ? 0xFFFFFFFF : 0xFF000000;
    }

    static int textColor(Context c) {
        return night(c) ? 0xFFE6E6E6 : 0xFF222222;
    }

    static int hintColor(Context c) {
        return night(c) ? 0xFFC8C8C8 : 0xFF505050;
    }

    static TextView text(Context c, String s, int sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(textColor(c));
        return t;
    }

    static TextView heading(Context c, String s, int sp) {
        TextView t = text(c, s, sp);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(headingColor(c));
        return t;
    }

    static TextView label(Context c, String s) {
        TextView t = heading(c, s, 15);
        t.setPadding(0, dp(c, 12), 0, 0);
        return t;
    }

    static TextView hint(Context c, String s) {
        TextView t = text(c, s, 13);
        t.setTextColor(hintColor(c));
        t.setPadding(0, dp(c, 4), 0, 0);
        return t;
    }

    static TextView paragraph(Context c, String s) {
        TextView t = text(c, s, 15);
        t.setPadding(0, dp(c, 6), 0, 0);
        return t;
    }

    static TextView bullets(Context c, String... items) {
        StringBuilder sb = new StringBuilder();
        for (String item : items) {
            sb.append(sb.length() > 0 ? "\n" : "").append("•  ").append(item);
        }
        TextView t = paragraph(c, sb.toString());
        t.setLineSpacing(dp(c, 4), 1f);
        return t;
    }

    static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        b.setLayoutParams(lp);
        return b;
    }

    /** Blue button for the main actions of the list tabs. */
    static Button primaryButton(Context c, String s, View.OnClickListener l) {
        Button b = button(c, s, l);
        b.setTextColor(0xFFFFFFFF);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(BLUE);
        shape.setCornerRadius(dp(c, 8));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE), shape, null));
        return b;
    }

    /** List entry with its own frame so entries stand apart. */
    static void card(Context c, LinearLayout row) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(c, 10));
        shape.setStroke(dp(c, 1), 0x66888888);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(RIPPLE), shape, null));
        row.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 8);
        row.setLayoutParams(lp);
    }

    /**
     * List page: content scrolls right below the tabs; fixed at the bottom the buttons (actions, may be empty)
     * and below them the orange, collapsed "Info" box.
     */
    static LinearLayout page(Context c, ScrollView scroll, View actions, String info) {
        LinearLayout box = collapsible(c, I18n.t("Info", "Info"));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ORANGE);
        bg.setCornerRadius(dp(c, 12));
        box.setBackground(bg);
        TextView text = hint(c, info);
        text.setTextColor(0xFFFFFFFF);
        box.addView(text);
        ((TextView) box.getChildAt(0)).setTextColor(0xFFFFFFFF);
        setOpen(box, false);
        ((LinearLayout.LayoutParams) box.getLayoutParams()).topMargin = dp(c, 8);
        LinearLayout bottom = new LinearLayout(c);
        bottom.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 16);
        bottom.setPadding(pad, 0, pad, dp(c, 8));
        bottom.addView(actions);
        bottom.addView(box);
        LinearLayout page = new LinearLayout(c);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(bottom);
        return page;
    }

    static LinearLayout actions(Context c) {
        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.VERTICAL);
        return actions;
    }

    static LinearLayout column(Context c) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(c, 16);
        col.setPadding(pad, 0, pad, pad);
        return col;
    }

    static ScrollView scroll(View content) {
        ScrollView scroll = new ScrollView(content.getContext());
        scroll.addView(content);
        return scroll;
    }

    static LinearLayout section(Context c, String title) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 12);
        box.setPadding(p, p, p, p);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 12));
        bg.setStroke(dp(c, 1), 0x66888888);
        box.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 12);
        box.setLayoutParams(lp);
        box.addView(heading(c, title, 18));
        return box;
    }

    static void copySecret(Context c, String label, String value) {
        ClipData clip = ClipData.newPlainText(label, value);
        // Do not show in the clipboard preview
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        c.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
        Toast.makeText(c, label + I18n.t(" kopiert", " copied"), Toast.LENGTH_SHORT).show();
    }

    /** Like section(), tapping the heading expands and collapses the content. Call setOpen() after filling it. */
    static LinearLayout collapsible(Context c, String title) {
        return foldable(section(c, title), title);
    }

    static LinearLayout subCollapsible(Context c, String title) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(label(c, title));
        return foldable(box, title);
    }

    private static LinearLayout foldable(LinearLayout box, String title) {
        TextView heading = (TextView) box.getChildAt(0);
        heading.setTag(title);
        heading.setPadding(0, heading.getPaddingTop(), 0, dp(box.getContext(), 4));
        heading.setOnClickListener(v -> setOpen(box, box.getChildAt(1) == null
                || box.getChildAt(1).getVisibility() != View.VISIBLE));
        return box;
    }

    static void setOpen(LinearLayout box, boolean open) {
        TextView heading = (TextView) box.getChildAt(0);
        heading.setText((open ? "▾  " : "▸  ") + heading.getTag());
        for (int i = 1; i < box.getChildCount(); i++) {
            box.getChildAt(i).setVisibility(open ? View.VISIBLE : View.GONE);
        }
    }

    static String versionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    static ImageView appIcon(Context c, int sizeDp) {
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
        return icon;
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
