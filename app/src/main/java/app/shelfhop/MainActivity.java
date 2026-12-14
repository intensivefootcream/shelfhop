package app.shelfhop;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.GridView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;

/** The merged library. Built in code, no layout files. */
public class MainActivity extends Activity {
    static final int ACCENT = 0xFF7C5CFF;
    static final String WEB_VIEWER = "https://intensivefootcream.github.io/shelfhop/";
    private static final int REQ_SIGN_IN = 1;
    private static final int REQ_EXPORT = 2;
    private static final long AUTO_SYNC_MS = 12 * 3600_000L;

    private Vault vault;
    private Covers covers;
    private Library library = new Library();
    private final List<Library.Book> shown = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private float dp;

    private LinearLayout col;
    private View welcome;
    private View libraryPane;
    private TextView summary;
    private TextView status;
    private ProgressBar syncBar;
    private EditText search;
    private Spinner storeSpinner;
    private Spinner sortSpinner;
    private CheckBox hideFinished;
    private BookAdapter adapter;
    private GridView grid;
    private LinearLayout controls;
    private Boolean controlsWide;
    private int lastWidth;
    private final List<String> storeCodes = new ArrayList<>();
    private boolean syncing;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        dp = getResources().getDisplayMetrics().density;
        vault = new Vault(this);
        covers = new Covers(this);

        FrameLayout frame = new FrameLayout(this);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(px(16), px(20), px(16), 0);
        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL));
        frame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> limitWidth(r - l));
        setContentView(frame);

        buildHeader();
        welcome = buildWelcome();
        col.addView(welcome, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        libraryPane = buildLibraryPane();
        col.addView(libraryPane, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        new Thread(() -> {
            Library lib = vault.loadLibrary();
            ui.post(() -> {
                library = lib;
                refresh();
                maybeAutoSync();
            });
        }).start();
    }

    // ================================================================ layout

    private void buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText(R.string.app_name);
        title.setTextSize(28);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(ACCENT);
        row.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        syncBar = new ProgressBar(this);
        syncBar.setVisibility(View.GONE);
        row.addView(syncBar, new LinearLayout.LayoutParams(px(32), px(32)));

        Button menu = flatButton("⋮");
        menu.setContentDescription(getString(R.string.menu));
        menu.setTextSize(24);
        menu.setOnClickListener(this::showMenu);
        row.addView(menu, new LinearLayout.LayoutParams(px(52), px(52)));
        col.addView(row);
    }

    private View buildWelcome() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, px(8), 0, px(32));
        scroll.addView(box);

        TextView promise = text(getString(R.string.promise), 18, false);
        box.addView(promise);
        box.addView(card(getString(R.string.how_title), getString(R.string.how_body)));
        box.addView(card(getString(R.string.privacy_title), getString(R.string.privacy_short)));

        Button signIn = primaryButton(getString(R.string.sign_in));
        signIn.setOnClickListener(v -> chooseCountryAndSignIn());
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = px(20);
        box.addView(signIn, lp);
        return scroll;
    }

    private View buildLibraryPane() {
        LinearLayout pane = new LinearLayout(this);
        pane.setOrientation(LinearLayout.VERTICAL);

        summary = text("", 14, false);
        summary.setAlpha(0.8f);
        pane.addView(summary);

        search = new EditText(this);
        search.setHint(R.string.search_hint);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setMinHeight(px(52));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                applyFilter();
            }
        });

        storeSpinner = new Spinner(this);
        sortSpinner = new Spinner(this);
        ArrayAdapter<String> sorts = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                new String[]{getString(R.string.sort_recent), getString(R.string.sort_title),
                        getString(R.string.sort_author), getString(R.string.sort_length)});
        sorts.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sortSpinner.setAdapter(sorts);
        sortSpinner.setSelection(vault.getInt("sort", 0));

        AdapterView.OnItemSelectedListener onPick = new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                vault.putInt("sort", sortSpinner.getSelectedItemPosition());
                applyFilter();
            }
            public void onNothingSelected(AdapterView<?> p) {}
        };
        storeSpinner.setOnItemSelectedListener(onPick);
        sortSpinner.setOnItemSelectedListener(onPick);

        hideFinished = new CheckBox(this);
        hideFinished.setText(R.string.hide_finished);
        hideFinished.setMinHeight(px(48));
        hideFinished.setChecked(vault.getBool("hideFinished", false));
        hideFinished.setOnCheckedChangeListener((b, on) -> {
            vault.putBool("hideFinished", on);
            applyFilter();
        });
        controls = new LinearLayout(this);
        pane.addView(controls, matchWrap());
        arrangeControls(false);

        status = text("", 13, false);
        status.setAlpha(0.75f);
        status.setVisibility(View.GONE);
        pane.addView(status);

        grid = new GridView(this);
        grid.setNumColumns(1);
        grid.setHorizontalSpacing(px(16));
        grid.setVerticalSpacing(0);
        grid.setClipToPadding(false);
        grid.setPadding(0, px(4), 0, px(24));
        grid.setSelector(android.R.color.transparent);
        grid.setDrawSelectorOnTop(false);
        adapter = new BookAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> showBook(shown.get(pos)));
        pane.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        return pane;
    }

    /**
     * Fits the screen in any size and orientation: one column of books on a phone,
     * two or three on a tablet or in DeX, and search and filters on one row when
     * there's room (which also saves height on a phone held sideways).
     */
    private void limitWidth(int width) {
        if (width <= 0) return;
        lastWidth = width;
        boolean showingLibrary = libraryPane.getVisibility() == View.VISIBLE;
        int max = px(showingLibrary ? 1280 : 680);
        int side = Math.max(px(16), (width - max) / 2);
        int content = width - 2 * side;
        int cols = Math.max(1, Math.min(3, content / px(380)));
        boolean wide = content >= px(600);
        col.post(() -> {
            if (col.getPaddingLeft() != side) col.setPadding(side, col.getPaddingTop(), side, 0);
            if (grid.getNumColumns() != cols) grid.setNumColumns(cols);
            arrangeControls(wide);
        });
    }

    private void arrangeControls(boolean wide) {
        if (controlsWide != null && controlsWide == wide) return;
        controlsWide = wide;
        View[] views = {search, storeSpinner, sortSpinner, hideFinished};
        for (View v : views) {
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
        }
        controls.removeAllViews();
        controls.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        if (wide) {
            controls.addView(search, new LinearLayout.LayoutParams(0, px(52), 2f));
            controls.addView(storeSpinner, new LinearLayout.LayoutParams(0, px(52), 1.3f));
            controls.addView(sortSpinner, new LinearLayout.LayoutParams(0, px(52), 1.1f));
            controls.addView(hideFinished, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            controls.addView(search, matchWrap());
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.addView(storeSpinner, new LinearLayout.LayoutParams(0, px(52), 1.2f));
            row.addView(sortSpinner, new LinearLayout.LayoutParams(0, px(52), 1f));
            controls.addView(row, matchWrap());
            controls.addView(hideFinished, matchWrap());
        }
    }

    // ================================================================ state

    private void refresh() {
        boolean signedIn = !vault.accounts().isEmpty();
        boolean hasBooks = !library.books.isEmpty();
        welcome.setVisibility(signedIn || hasBooks ? View.GONE : View.VISIBLE);
        libraryPane.setVisibility(signedIn || hasBooks ? View.VISIBLE : View.GONE);
        limitWidth(lastWidth);

        // Store filter: all, in several stores, then every store that has books.
        String previous = storeSpinner.getSelectedItemPosition() >= 0
                && storeSpinner.getSelectedItemPosition() < storeCodes.size()
                ? storeCodes.get(storeSpinner.getSelectedItemPosition()) : vault.getString("store", "");
        storeCodes.clear();
        List<String> labels = new ArrayList<>();
        storeCodes.add("");
        labels.add(getString(R.string.all_stores, library.books.size()));
        int multi = library.multiStoreCount();
        if (multi > 0) {
            storeCodes.add("multi");
            labels.add(getString(R.string.multi_stores, multi));
        }
        for (Market m : Market.ALL) {
            Integer n = library.perStore.get(m.code);
            if (n == null || n == 0) continue;
            storeCodes.add(m.code);
            labels.add(m.flag + " " + m.name + " (" + n + ")");
        }
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        storeSpinner.setAdapter(a);
        int idx = storeCodes.indexOf(previous);
        storeSpinner.setSelection(Math.max(0, idx));

        StringBuilder sb = new StringBuilder();
        for (Market m : Market.ALL) {
            Integer n = library.perStore.get(m.code);
            if (n != null && n > 0) sb.append(sb.length() > 0 ? "  ·  " : "").append(m.flag).append(' ').append(n);
        }
        String when = library.synced.isEmpty() ? getString(R.string.never_synced)
                : getString(R.string.synced_at, prettyTime(library.synced));
        summary.setText(hasBooks
                ? getString(R.string.summary, library.books.size(), sb.toString(), when)
                : getString(R.string.summary_empty));
        applyFilter();
    }

    private void applyFilter() {
        if (adapter == null) return;
        int pos = storeSpinner.getSelectedItemPosition();
        String code = pos >= 0 && pos < storeCodes.size() ? storeCodes.get(pos) : "";
        vault.putString("store", code);
        shown.clear();
        shown.addAll(library.view(search.getText().toString(), code, hideFinished.isChecked(),
                sortSpinner.getSelectedItemPosition()));
        adapter.notifyDataSetChanged();
    }

    private void setStatus(String s) {
        status.setText(s);
        status.setVisibility(s == null || s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    // ================================================================ sync

    private void maybeAutoSync() {
        if (vault.accounts().isEmpty()) return;
        long last = Long.parseLong(vault.getString("lastSyncMs", "0"));
        if (library.books.isEmpty() || System.currentTimeMillis() - last > AUTO_SYNC_MS) sync();
    }

    private void sync() {
        if (syncing) return;
        List<Audible.Account> accounts = vault.accounts();
        if (accounts.isEmpty()) {
            chooseCountryAndSignIn();
            return;
        }
        syncing = true;
        syncBar.setVisibility(View.VISIBLE);
        setStatus(getString(R.string.syncing));
        Set<String> skip = skippedStores();
        Set<String> hadBooks = new HashSet<>(library.perStore.keySet());
        new Thread(() -> {
            Library fresh = new Library();
            List<String> problems = new ArrayList<>();
            int reached = 0;
            boolean accountsChanged = false;
            for (Audible.Account acct : accounts) {
                for (Market m : Market.ALL) {
                    if (skip.contains(m.code)) continue;
                    ui.post(() -> setStatus(getString(R.string.syncing_store, m.label())));
                    try {
                        List<org.json.JSONObject> items = Audible.library(acct, m);
                        fresh.addItems(m.code, acct.serial, items);
                        reached++;
                    } catch (Exception e) {
                        // A store where this account has never shopped can refuse; only
                        // report stores that used to have books.
                        if (hadBooks.contains(m.code)) problems.add(m.flag + " " + e.getMessage());
                    }
                }
                accountsChanged = true;   // tokens may have been refreshed
            }
            if (accountsChanged) vault.saveAccounts(accounts);
            final int ok = reached;
            final boolean keepOld = fresh.books.isEmpty() && !library.books.isEmpty();
            if (!keepOld) {
                fresh.synced = isoNow();
                try {
                    vault.saveLibrary(fresh);
                } catch (Exception e) {
                    problems.add(e.getMessage());
                }
                vault.putString("lastSyncMs", String.valueOf(System.currentTimeMillis()));
            }
            ui.post(() -> {
                syncing = false;
                syncBar.setVisibility(View.GONE);
                if (!keepOld) library = fresh;
                refresh();
                if (ok == 0) {
                    setStatus(getString(R.string.sync_failed));
                } else if (!problems.isEmpty()) {
                    setStatus(getString(R.string.sync_partial, TextUtils.join("\n", problems)));
                } else {
                    setStatus("");
                }
            });
        }).start();
    }

    private Set<String> skippedStores() {
        Set<String> s = new HashSet<>();
        String raw = vault.getString("skipStores", "");
        for (String c : raw.split(",")) if (!c.isEmpty()) s.add(c);
        return s;
    }

    // ================================================================ sign-in

    private void chooseCountryAndSignIn() {
        String[] labels = new String[Market.ALL.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Market.ALL[i].label() + "  ·  amazon." + Market.ALL[i].domain;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.choose_country)
                .setItems(labels, (d, which) -> {
                    Intent i = new Intent(this, SignInActivity.class)
                            .putExtra(SignInActivity.EXTRA_MARKET, Market.ALL[which].code);
                    startActivityForResult(i, REQ_SIGN_IN);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    @Override
    protected void onActivityResult(int req, int result, Intent data) {
        super.onActivityResult(req, result, data);
        if (req == REQ_SIGN_IN && result == RESULT_OK) {
            vault.putString("cookies_reset", "1");
            for (Market m : Market.ALL) vault.putString("cookies_" + m.code, "0");
            refresh();
            sync();
        } else if (req == REQ_EXPORT && result == RESULT_OK && data != null && data.getData() != null) {
            writeExport(data.getData());
        }
    }

    // ================================================================ menu

    private void showMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        pm.getMenu().add(0, 1, 0, R.string.menu_sync);
        pm.getMenu().add(0, 2, 0, R.string.menu_accounts);
        pm.getMenu().add(0, 3, 0, R.string.menu_stores);
        pm.getMenu().add(0, 4, 0, R.string.menu_export);
        pm.getMenu().add(0, 5, 0, R.string.menu_web);
        pm.getMenu().add(0, 6, 0, vault.getBool("playInBrowser", false)
                ? R.string.menu_play_in_app : R.string.menu_play_in_browser);
        pm.getMenu().add(0, 7, 0, R.string.menu_about);
        pm.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: sync(); break;
                case 2: showAccounts(); break;
                case 3: chooseStores(); break;
                case 4: startExport(); break;
                case 5: openUrl(WEB_VIEWER); break;
                case 6:
                    boolean now = !vault.getBool("playInBrowser", false);
                    vault.putBool("playInBrowser", now);
                    toast(now ? R.string.now_browser : R.string.now_in_app);
                    break;
                case 7: showAbout(); break;
            }
            return true;
        });
        pm.show();
    }

    private void showAccounts() {
        List<Audible.Account> accounts = vault.accounts();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), 0);
        if (accounts.isEmpty()) box.addView(text(getString(R.string.no_accounts), 15, false));
        AlertDialog[] holder = new AlertDialog[1];
        for (Audible.Account a : accounts) {
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView t = text(a.label(), 15, false);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Button remove = flatButton(getString(R.string.sign_out));
            remove.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                confirmSignOut(a);
            });
            row.addView(remove);
            box.addView(row);
        }
        box.addView(text(getString(R.string.accounts_note), 13, false));
        holder[0] = new AlertDialog.Builder(this)
                .setTitle(R.string.menu_accounts)
                .setView(box)
                .setPositiveButton(R.string.add_account, (d, w) -> chooseCountryAndSignIn())
                .setNegativeButton(R.string.close, null)
                .show();
    }

    private void confirmSignOut(Audible.Account a) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.sign_out_title)
                .setMessage(R.string.sign_out_body)
                .setPositiveButton(R.string.sign_out, (d, w) -> new Thread(() -> {
                    String err = null;
                    try {
                        Audible.deregister(a);
                    } catch (Exception e) {
                        err = e.getMessage();
                    }
                    List<Audible.Account> list = vault.accounts();
                    list.removeIf(x -> x.serial.equals(a.serial));
                    vault.saveAccounts(list);
                    if (list.isEmpty()) {
                        vault.deleteLibrary();
                        covers.clearDisk();
                        android.webkit.CookieManager.getInstance().removeAllCookies(null);
                    }
                    final String error = err;
                    ui.post(() -> {
                        if (list.isEmpty()) library = new Library();
                        refresh();
                        Toast.makeText(this, error == null ? getString(R.string.signed_out)
                                : getString(R.string.signed_out_local, error), Toast.LENGTH_LONG).show();
                    });
                }).start())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void chooseStores() {
        Set<String> skip = skippedStores();
        String[] labels = new String[Market.ALL.length];
        boolean[] on = new boolean[Market.ALL.length];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = Market.ALL[i].label();
            on[i] = !skip.contains(Market.ALL[i].code);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.stores_title)
                .setMultiChoiceItems(labels, on, (d, which, checked) -> on[which] = checked)
                .setPositiveButton(R.string.save_and_sync, (d, w) -> {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < on.length; i++) if (!on[i]) sb.append(Market.ALL[i].code).append(',');
                    vault.putString("skipStores", sb.toString());
                    sync();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void startExport() {
        if (library.books.isEmpty()) {
            toast(R.string.nothing_to_export);
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "ShelfHop-library.json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_file_picker);
        }
    }

    private void writeExport(Uri uri) {
        new Thread(() -> {
            String msg;
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IllegalStateException("no stream");
                out.write(library.toJson(true).getBytes(StandardCharsets.UTF_8));
                msg = getString(R.string.exported, library.books.size());
            } catch (Exception e) {
                msg = getString(R.string.export_failed, String.valueOf(e.getMessage()));
            }
            final String m = msg;
            ui.post(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        }).start();
    }

    private void showAbout() {
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        ScrollView scroll = new ScrollView(this);
        TextView t = text(getString(R.string.about_body, version), 15, false);
        t.setPadding(px(22), px(8), px(22), px(8));
        t.setTextIsSelectable(true);
        scroll.addView(t);
        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_about)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.source_code, (d, w) -> openUrl("https://github.com/intensivefootcream/shelfhop"))
                .show();
    }

    // ================================================================ book details

    private void showBook(Library.Book b) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(16), px(20), px(8));
        scroll.addView(box);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        ImageView cover = coverView(px(104));
        covers.load(cover, Library.coverSized(b.cover, 300));
        top.addView(cover, new LinearLayout.LayoutParams(px(104), px(104)));
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(px(14), 0, 0, 0);
        TextView title = text(b.title, 18, true);
        info.addView(title);
        if (!b.subtitle.isEmpty()) info.addView(dim(text(b.subtitle, 14, false)));
        if (!b.authors.isEmpty()) info.addView(text(getString(R.string.by, b.authors), 14, false));
        top.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        box.addView(top);

        StringBuilder facts = new StringBuilder();
        if (!b.narrators.isEmpty()) facts.append(getString(R.string.narrated_by, b.narrators)).append('\n');
        if (!b.series.isEmpty()) {
            facts.append(b.seriesPos.isEmpty() ? b.series : getString(R.string.series_book, b.series, b.seriesPos))
                    .append('\n');
        }
        if (b.minutes > 0) facts.append(Library.length(b.minutes)).append('\n');
        if (facts.length() > 0) {
            TextView f = dim(text(facts.toString().trim(), 14, false));
            f.setPadding(0, px(12), 0, 0);
            box.addView(f);
        }

        TextView where = text(getString(R.string.in_your_stores), 15, true);
        where.setPadding(0, px(18), 0, px(4));
        box.addView(where);

        AlertDialog[] holder = new AlertDialog[1];
        for (Library.Copy c : b.copies) {
            Market m = Market.byCode(c.market);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(px(56));
            String progress = c.finished ? getString(R.string.finished)
                    : c.percent > 0 ? getString(R.string.percent_done, c.percent) : getString(R.string.not_started);
            TextView label = text(m.flag + " " + m.name + "\n" + progress, 14, false);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (!c.finished) showLastPosition(label, c, m.flag + " " + m.name + "\n" + progress);
            Button store = flatButton(getString(R.string.store_page));
            store.setOnClickListener(v -> openUrl(m.storePage(c.asin)));
            row.addView(store);
            Button play = primaryButton(getString(R.string.play));
            play.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                play(b, c);
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, px(48));
            plp.leftMargin = px(8);
            row.addView(play, plp);
            box.addView(row);
        }

        TextView note = dim(text(getString(R.string.play_note), 13, false));
        note.setPadding(0, px(10), 0, 0);
        box.addView(note);

        holder[0] = new AlertDialog.Builder(this)
                .setView(scroll)
                .setPositiveButton(R.string.close, null)
                .setNeutralButton(R.string.open_audible_app, (d, w) -> openAudibleApp())
                .show();
    }

    /** Adds "left off at 3:12:04" from Audible, which knows the spot from every device. */
    private void showLastPosition(TextView label, Library.Copy c, String base) {
        new Thread(() -> {
            try {
                Audible.Account a = Audible.accountFor(vault.accounts(), c.account);
                if (a == null) return;
                Audible.Position p = Audible.lastPositions(a, Market.byCode(c.market),
                        java.util.Collections.singletonList(c.asin)).get(c.asin);
                if (p == null || p.ms < 5000) return;
                ui.post(() -> label.setText(base + "\n" + getString(R.string.left_off_at, Audible.clock(p.ms))));
            } catch (Exception ignored) {
                // Offline or no saved spot: keep the percentage only.
            }
        }).start();
    }

    private void play(Library.Book b, Library.Copy c) {
        Market m = Market.byCode(c.market);
        if (vault.getBool("playInBrowser", false)) {
            openUrl(m.playerUrl(c.asin, c.delivery));
            return;
        }
        startActivity(new Intent(this, PlayerActivity.class)
                .putExtra(PlayerActivity.EXTRA_MARKET, c.market)
                .putExtra(PlayerActivity.EXTRA_ASIN, c.asin)
                .putExtra(PlayerActivity.EXTRA_DELIVERY, c.delivery)
                .putExtra(PlayerActivity.EXTRA_TITLE, b.title)
                .putExtra(PlayerActivity.EXTRA_ACCOUNT, c.account));
    }

    private void openAudibleApp() {
        Intent i = getPackageManager().getLaunchIntentForPackage("com.audible.application");
        if (i != null) {
            startActivity(i);
        } else {
            openUrl("https://play.google.com/store/apps/details?id=com.audible.application");
        }
    }

    // ================================================================ list

    private final class BookAdapter extends BaseAdapter {
        public int getCount() {
            return shown.size();
        }

        public Object getItem(int p) {
            return shown.get(p);
        }

        public long getItemId(int p) {
            return p;
        }

        public View getView(int p, View convert, ViewGroup parent) {
            Holder h;
            if (convert == null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, px(8), 0, px(8));
                row.setMinimumHeight(px(80));
                h = new Holder();
                h.cover = coverView(px(64));
                row.addView(h.cover, new LinearLayout.LayoutParams(px(64), px(64)));
                LinearLayout texts = new LinearLayout(MainActivity.this);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(px(14), 0, 0, 0);
                h.title = text("", 16, true);
                h.title.setMaxLines(2);
                h.title.setEllipsize(TextUtils.TruncateAt.END);
                h.line2 = dim(text("", 13, false));
                h.line2.setSingleLine(true);
                h.line2.setEllipsize(TextUtils.TruncateAt.END);
                h.line3 = text("", 13, false);
                texts.addView(h.title);
                texts.addView(h.line2);
                texts.addView(h.line3);
                row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                row.setTag(h);
                convert = row;
            } else {
                h = (Holder) convert.getTag();
            }
            Library.Book b = shown.get(p);
            h.title.setText(b.series.isEmpty() || b.seriesPos.isEmpty() ? b.title
                    : b.title + "  ·  #" + b.seriesPos);
            String len = Library.length(b.minutes);
            h.line2.setText(b.authors + (len.isEmpty() ? "" : "  ·  " + len));
            int pct = b.bestPercent();
            String prog = b.finished() ? getString(R.string.finished)
                    : pct > 0 ? getString(R.string.percent_done, pct) : "";
            h.line3.setText(b.flags() + (prog.isEmpty() ? "" : "   " + prog));
            covers.load(h.cover, Library.coverSized(b.cover, 160));
            return convert;
        }
    }

    private static final class Holder {
        ImageView cover;
        TextView title, line2, line3;
    }

    // ================================================================ helpers

    private ImageView coverView(int size) {
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x337C5CFF);
        bg.setCornerRadius(px(8));
        iv.setBackground(bg);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), px(8));
            }
        });
        iv.setClipToOutline(true);
        iv.setMinimumWidth(size);
        return iv;
    }

    private View card(String head, String body) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(px(16), px(14), px(16), px(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x1A7C5CFF);
        bg.setCornerRadius(px(14));
        c.setBackground(bg);
        c.addView(text(head, 16, true));
        TextView b = text(body, 15, false);
        b.setPadding(0, px(6), 0, 0);
        c.addView(b);
        LinearLayout.LayoutParams lp = matchWrap();
        lp.topMargin = px(16);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    private static TextView dim(TextView t) {
        t.setAlpha(0.72f);
        return t;
    }

    private Button primaryButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(16);
        b.setMinHeight(px(52));
        b.setPadding(px(18), 0, px(18), 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ACCENT);
        bg.setCornerRadius(px(26));
        b.setBackground(bg);
        return b;
    }

    private Button flatButton(String s) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextColor(ACCENT);
        b.setMinHeight(px(48));
        return b;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_browser);
        }
    }

    private void toast(int res) {
        Toast.makeText(this, res, Toast.LENGTH_LONG).show();
    }

    private int px(int v) {
        return Math.round(v * dp);
    }

    static String isoNow() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    private static String prettyTime(String iso) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(iso);
            return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(d);
        } catch (Exception e) {
            return iso;
        }
    }
}
