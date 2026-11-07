/*
 * Main window: title with icon and version, test mode bar, tabs Notes, Reminders,
 * Contacts and a menu with Service, Help, Log. Shows the setup on first start and
 * forwards results of permission requests and contact picking.
 */

package de.uaparit.voicecommand;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.view.Gravity;
import android.text.style.UnderlineSpan;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final String STATE_TAB = "tab";
    private static final String STATE_SETUP = "setup";
    // Tabs at the top, then the pages in the menu
    private static final int TAB_NOTES = 0;
    private static final int TAB_SERVICE = 3;
    private static final int TAB_HELP = 4;
    private static final int TAB_COUNT = 3;

    private Prefs prefs;
    private ServiceTab serviceTab;
    private ContactsTab contactsTab;
    private NotesTab notesTab;
    private RemindersTab remindersTab;
    private LogTab logTab;
    private SetupGuide setup;
    private View mainView;
    private boolean inSetup;
    private TextView testBanner;
    private Button[] tabButtons;
    private Button menuButton;
    private View[] tabPages;
    private int currentTab;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String[] names;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        // Not static: the app language can change while the process lives
        names = I18n.de()
                ? new String[] {"Notizen", "Erinnerungen", "Kontakte", "Dienst", "Hilfe", "Log"}
                : new String[] {"Notes", "Reminders", "Contacts", "Service", "Help", "Log"};
        prefs = new Prefs(this);
        AlarmSound.restoreLeftover(this);
        serviceTab = new ServiceTab(this, prefs, this::refresh, () -> showSetup(0));
        contactsTab = new ContactsTab(this, prefs);
        notesTab = new NotesTab(this);
        remindersTab = new RemindersTab(this);
        logTab = new LogTab(this);
        setup = new SetupGuide(this, prefs, contactsTab, new SetupGuide.Host() {
            @Override public void finishSetup(boolean openSignal) { closeSetup(openSignal); }
            @Override public void settingsChanged() {
                serviceTab.reload();
                refresh();
            }
        });
        int start = prefs.enabled() ? TAB_NOTES : TAB_SERVICE;
        mainView = buildLayout(savedInstanceState == null ? start : savedInstanceState.getInt(STATE_TAB, start));
        int setupStep = savedInstanceState == null ? -1 : savedInstanceState.getInt(STATE_SETUP, -1);
        if (savedInstanceState == null) {
            if (SetupCheck.showOnStart(prefs.setupDone(), prefs.enabled())) {
                setupStep = 0;
            } else {
                prefs.setupDone(true);
            }
        }
        if (setupStep >= 0) {
            showSetup(setupStep);
        } else {
            setContentView(mainView);
        }
    }

    private void showSetup(int step) {
        if (currentTab == TAB_SERVICE && serviceTab.dirty()) {
            serviceTab.confirmLeave(() -> showSetup(step));
            return;
        }
        inSetup = true;
        setup.show(step);
        setContentView(setup.view());
    }

    private void closeSetup(boolean openSignal) {
        inSetup = false;
        prefs.setupDone(true);
        setContentView(mainView);
        selectTab(openSignal ? TAB_SERVICE : TAB_HELP);
        if (openSignal) {
            serviceTab.showSignal();
        }
        refresh();
    }

    private final Runnable autoRefresh = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(autoRefresh);
        setup.onResume();
    }

    @Override
    protected void onPause() {
        ui.removeCallbacks(autoRefresh);
        setup.onPause();
        super.onPause();
    }

    private View buildLayout(int tab) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 4));
        header.addView(Ui.appIcon(this, 48));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(Ui.dp(this, 10), 0, 0, 0);
        titles.addView(Ui.heading(this, getString(R.string.app_name), 22));
        TextView version = Ui.hint(this, "Version " + Ui.versionName(this));
        version.setPadding(0, 0, 0, 0);
        titles.addView(version);
        header.addView(titles);
        root.addView(header);

        String link = I18n.t("Hier deaktivieren", "Turn off here");
        SpannableString banner = new SpannableString(I18n.t("Testmodus: Befehle werden nur angezeigt, nicht ausgeführt. ",
                "Test mode: commands are only shown, not carried out. ") + link + " →");
        banner.setSpan(new UnderlineSpan(), banner.length() - link.length() - 2, banner.length() - 2, 0);
        testBanner = Ui.text(this, "", 14);
        testBanner.setText(banner);
        testBanner.setTypeface(Typeface.DEFAULT_BOLD);
        testBanner.setTextColor(0xFFFFFFFF);
        testBanner.setBackgroundColor(Ui.ORANGE);
        testBanner.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        testBanner.setOnClickListener(v -> {
            showTab(TAB_SERVICE);
            if (currentTab == TAB_SERVICE) {
                serviceTab.highlightTestMode();
            }
        });
        root.addView(testBanner);

        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
        tabPages = new View[] {notesTab.view(), remindersTab.view(), contactsTab.view(), serviceTab.view(),
                HelpTab.build(this), logTab.view()};
        tabButtons = new Button[TAB_COUNT];
        for (int i = 0; i < TAB_COUNT; i++) {
            final int index = i;
            tabButtons[i] = barButton(names[i], v -> showTab(index));
            bar.addView(tabButtons[i], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        menuButton = barButton("⋮", v -> showMenu());
        bar.addView(menuButton);
        root.addView(bar);
        View line = new View(this);
        line.setBackgroundColor(0x66888888);
        root.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        FrameLayout content = new FrameLayout(this);
        for (View page : tabPages) {
            content.addView(page);
        }
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        selectTab(tab);
        return root;
    }

    private Button barButton(String text, View.OnClickListener click) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Ui.headingColor(this));
        b.setTextSize(15);
        b.setSingleLine(true);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(Ui.dp(this, 8), b.getPaddingTop(), Ui.dp(this, 8), b.getPaddingBottom());
        b.setOnClickListener(click);
        return b;
    }

    private void showMenu() {
        PopupMenu menu = new PopupMenu(this, menuButton);
        for (int i = TAB_COUNT; i < names.length; i++) {
            menu.getMenu().add(0, i, 0, names[i]);
        }
        menu.setOnMenuItemClickListener(item -> {
            showTab(item.getItemId());
            return true;
        });
        menu.show();
    }

    private void showTab(int index) {
        if (currentTab == TAB_SERVICE && index != TAB_SERVICE) {
            serviceTab.confirmLeave(() -> selectTab(index));
        } else {
            selectTab(index);
        }
    }

    private void selectTab(int index) {
        currentTab = index;
        for (int i = 0; i < tabPages.length; i++) {
            tabPages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < TAB_COUNT; i++) {
            mark(tabButtons[i], i == index);
        }
        boolean inMenu = index >= TAB_COUNT;
        menuButton.setText(inMenu ? names[index] + " ⋮" : "⋮");
        mark(menuButton, inMenu);
    }

    private static void mark(Button b, boolean on) {
        b.setAlpha(on ? 1f : 0.55f);
        b.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (inSetup) {
            if (!setup.back()) {
                closeSetup(false);
            }
            return;
        }
        if (currentTab == TAB_NOTES && notesTab.back()) {
            return;
        }
        serviceTab.confirmLeave(MainActivity.super::onBackPressed);
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_TAB, currentTab);
        out.putInt(STATE_SETUP, inSetup ? setup.step() : -1);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ContactsTab.REQUEST_PICK && resultCode == RESULT_OK && data != null) {
            contactsTab.onPicked(data.getData());
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == PermissionRows.REQUEST_PERMISSION) {
            serviceTab.onPermissionResult(permissions, results);
            setup.refresh();
            return;
        }
        if (requestCode == SetupGuide.REQUEST_PERMISSIONS) {
            setup.onPermissionsResult();
            return;
        }
        if (requestCode != ContactsTab.REQUEST_PERMISSION) {
            return;
        }
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            contactsTab.importMany();
        } else {
            Toast.makeText(this, I18n.t("Ohne Kontakte-Berechtigung geht nur „Aus Telefonbuch wählen“ (einzeln)",
                    "Without the contacts permission only “Pick from phone book” (one at a time) works"),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void refresh() {
        testBanner.setVisibility(prefs.testMode() ? View.VISIBLE : View.GONE);
        serviceTab.refresh();
        notesTab.refresh();
        remindersTab.refresh();
        logTab.refresh();
        if (inSetup) {
            setup.refresh();
        }
    }
}
