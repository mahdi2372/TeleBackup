package com.antigem.telebackup;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {
    static final int C_BG = 0xFF0E1621;
    static final int C_CARD = 0xFF182533;
    static final int C_SUB = 0xFF8FA6B8;
    static final int C_ACC = 0xFF2AABEE;
    static final int C_TXT = 0xFFE9EEF3;
    static final int C_RED = 0xFFE05C5C;
    static final int C_GREEN = 0xFF4CD07D;

    static final int REQ_PERMS = 71;

    Prefs p;
    EditText tokenIn, chatIn;
    TextView botStatus, runStatus, logView, accessStatus, statsView, updStatus;
    ScrollView logScroll;
    ProgressBar bar;
    Switch swPreview;
    Switch startSw;
    Switch autoUpd;
    File pendingApk;
    final LinkedHashMap<String, Switch> sels = new LinkedHashMap<>();

    Handler ui = new Handler(Looper.getMainLooper());
    boolean pendingStart = false;
    String lastLog = "";
    int ledgerCount = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = new Prefs(this);
        buildUi();
        ledgerCount = new Ledger(this).size();
        ui.post(tick);
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(C_CARD);
        g.setCornerRadius(dp(16));
        g.setStroke(dp(1), 0xFF233444);
        c.setBackground(g);
        c.setPadding(dp(14), dp(14), dp(14), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        c.setLayoutParams(lp);
        TextView t = text(title, 14, true, C_ACC);
        t.setPadding(0, 0, 0, dp(2));
        c.addView(t);
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        r.setLayoutParams(lp);
        return r;
    }

    private TextView btn(String label, int bg, View.OnClickListener l) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(13);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable g = new GradientDrawable();
        g.setColor(bg);
        g.setCornerRadius(dp(10));
        t.setBackground(g);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        t.setClickable(true);
        t.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(8);
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        t.setLayoutParams(lp);
        return t;
    }

    private EditText input(String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(13);
        e.setTextColor(C_TXT);
        e.setHintTextColor(C_SUB);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        GradientDrawable g = new GradientDrawable();
        g.setColor(C_BG);
        g.setCornerRadius(dp(10));
        g.setStroke(dp(1), 0xFF243444);
        e.setBackground(g);
        e.setPadding(dp(12), dp(9), dp(12), dp(9));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        e.setLayoutParams(lp);
        return e;
    }

    private Switch sw(String key, String label) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(13);
        s.setTextColor(C_TXT);
        s.setChecked(p.sel(key));
        s.setPadding(0, dp(6), 0, dp(6));
        s.setOnCheckedChangeListener((b, v) -> p.sel(key, v));
        sels.put(key, s);
        return s;
    }

    private void buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(C_BG);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(22), dp(16), dp(40));
        sv.addView(root, new ScrollView.LayoutParams(-1, -2));
        setContentView(sv);

        root.addView(text("TeleBackup", 26, true, C_TXT));
        TextView sub = text("Phone \u2192 Telegram backup \u00b7 photos, videos, WhatsApp, contacts, SMS", 12, false, C_SUB);
        sub.setPadding(0, dp(2), 0, dp(2));
        root.addView(sub);

        // ---------------- Card 1: bot ----------------
        LinearLayout c1 = card("1 \u00b7 Telegram bot");
        tokenIn = input("Bot token (BotFather theke nin)", p.token());
        c1.addView(tokenIn);

        LinearLayout r1 = row();
        r1.addView(btn("Connect", C_ACC, v -> connect()));
        r1.addView(btn("Open bot", 0xFF213547, v -> openBot()));
        r1.addView(btn("Detect chat", 0xFF213547, v -> detectChat()));
        c1.addView(r1);

        botStatus = text("Bot: \u2014", 12, false, C_SUB);
        botStatus.setPadding(0, dp(4), 0, 0);
        c1.addView(botStatus);

        chatIn = input("Chat ID (auto-detect hobe)", p.chat());
        c1.addView(chatIn);

        LinearLayout r1b = row();
        r1b.addView(btn("Send test message", 0xFF213547, v -> testMsg()));
        r1b.addView(btn("Save", 0xFF213547, v -> {
            p.token(tokenIn.getText().toString());
            p.chat(chatIn.getText().toString());
            toast("Saved");
        }));
        c1.addView(r1b);

        TextView hint1 = text("BotFather \u2192 /newbot \u2192 token copy. Bot ke /start pathale 'Detect chat' chat ID khuje nibe.", 11, false, C_SUB);
        hint1.setPadding(0, dp(6), 0, 0);
        c1.addView(hint1);
        root.addView(c1);

        // ---------------- Card 2: sources ----------------
        LinearLayout c2 = card("2 \u00b7 Ki backup korbo");
        c2.addView(sw("images", "Photos (camera, screenshots)"));
        c2.addView(sw("videos", "Videos"));
        c2.addView(sw("audio", "Music & voice recordings"));
        c2.addView(sw("whatsapp", "WhatsApp media + database"));
        c2.addView(sw("docs", "Downloads, Documents, Movies"));
        c2.addView(sw("fullsd", "Whole internal storage (sob folder)"));
        c2.addView(sw("contacts", "Contacts (vCard + CSV)"));
        c2.addView(sw("calls", "Call log (CSV)"));
        c2.addView(sw("sms", "SMS (JSON)"));
        c2.addView(sw("accounts", "Account list (naam, password na)"));

        accessStatus = text("", 11, false, C_SUB);
        accessStatus.setPadding(0, dp(8), 0, dp(2));
        c2.addView(accessStatus);
        c2.addView(btn("Grant all-files access", 0xFF213547, v -> allFiles()));
        root.addView(c2);

        // ---------------- Card 3: run ----------------
        LinearLayout c3 = card("3 \u00b7 Backup chalao");
        swPreview = new Switch(this);
        swPreview.setText("Preview only (shudhu count, upload na)");
        swPreview.setTextSize(13);
        swPreview.setTextColor(C_TXT);
        swPreview.setPadding(0, dp(6), 0, dp(6));
        c3.addView(swPreview);

        LinearLayout r3 = row();
        startSw = (Switch) null;
        TextView startBtn = btn("\u25b6  Start backup", C_ACC, v -> startBackup(swPreview.isChecked()));
        startBtn.setTextSize(14);
        r3.addView(startBtn);
        TextView stopBtn = btn("\u23f9  Stop", C_RED, v -> stopBackup());
        r3.addView(stopBtn);
        c3.addView(r3);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(8));
        blp.topMargin = dp(10);
        bar.setLayoutParams(blp);
        c3.addView(bar);

        runStatus = text("Ready.", 12, false, C_TXT);
        runStatus.setPadding(0, dp(8), 0, dp(4));
        c3.addView(runStatus);

        logScroll = new ScrollView(this);
        logView = text("", 10, false, 0xFFB9C7D4);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable lg = new GradientDrawable();
        lg.setColor(0xFF0B1117);
        lg.setCornerRadius(dp(10));
        logScroll.setBackground(lg);
        logScroll.addView(logView);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(-1, dp(180));
        llp.topMargin = dp(6);
        logScroll.setLayoutParams(llp);
        c3.addView(logScroll);

        statsView = text("", 11, false, C_SUB);
        statsView.setPadding(0, dp(8), 0, 0);
        c3.addView(statsView);
        root.addView(c3);

        // ---------------- Card 4: update ----------------
        LinearLayout cUpd = card("4 \u00b7 App update");
        updStatus = text("Installed: v" + Updater.currentVersion(this), 12, false, C_SUB);
        updStatus.setPadding(0, dp(6), 0, 0);
        cUpd.addView(updStatus);
        LinearLayout rUpd = row();
        rUpd.addView(btn("Check update", C_ACC, v -> checkUpdate(true)));
        cUpd.addView(rUpd);

        autoUpd = new Switch(this);
        autoUpd.setText("Auto check on app open");
        autoUpd.setTextSize(13);
        autoUpd.setTextColor(C_TXT);
        autoUpd.setChecked(p.autoUpdate());
        autoUpd.setPadding(0, dp(6), 0, dp(6));
        autoUpd.setOnCheckedChangeListener((b, v) -> p.autoUpdate(v));
        cUpd.addView(autoUpd);

        TextView updHint = text("GitHub e notun release dile app khullei update offer korbe. Download kora APK er signature verify kore tarpor install hoy \u2014 fake APK install hobe na.", 11, false, C_SUB);
        updHint.setPadding(0, dp(4), 0, 0);
        cUpd.addView(updHint);
        root.addView(cUpd);

        // ---------------- Card 5: info ----------------
        LinearLayout c4 = card("5 \u00b7 Notes");
        TextView note = text(
                "\u2022 File gulo bot er songe chat e jome thake (Saved Messages er moto).\n"
                        + "\u2022 Telegram bot limit 50MB/file \u2014 tar cheye boro file 45MB part kore pathano hoy, sesh e merge instruction ashe.\n"
                        + "\u2022 Bot er rate limit ~1 file/second, tai onek file e somoy lagbe. Screen off holeo cholbe.\n"
                        + "\u2022 Abar chalale age pathano file/part skip hobe (resume). 'Reset history' dile abar sob pathabe.\n"
                        + "\u2022 Email/account password backup hoy na \u2014 Android ta dey na, ar deya uchit o na. Account er naam list hoy.",
                11, false, C_SUB);
        note.setLineSpacing(dp(2), 1f);
        c4.addView(note);
        LinearLayout r4 = row();
        r4.addView(btn("Reset history", 0xFF213547, v -> resetHistory()));
        r4.addView(btn("Exports folder info", 0xFF213547, v -> toast("Exports: " + Exporters.dir(this))));
        c4.addView(r4);
        root.addView(c4);
    }

    // ------------------------------------------------------------------

    private void connect() {
        final String t = tokenIn.getText().toString().trim();
        if (t.isEmpty()) { toast("Ag e bot token din"); return; }
        botStatus.setText("Connecting\u2026");
        new Thread(() -> {
            try {
                JSONObject me = new Tg(t).getMe();
                String u = me == null ? "" : me.optString("username", "");
                String n = me == null ? "" : me.optString("first_name", "");
                p.token(t);
                p.botUser(u);
                ui.post(() -> botStatus.setText("\u2705 " + n + " (@" + u + ")"));
            } catch (Exception e) {
                ui.post(() -> botStatus.setText("\u274c " + e.getMessage()));
            }
        }).start();
    }

    private void openBot() {
        final String user = p.botUser();
        if (user == null || user.isEmpty()) { toast("Age Connect chapun"); return; }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + user)));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + user)));
            } catch (Exception e2) {
                toast("Telegram app nei");
            }
        }
    }

    private void detectChat() {
        final String t = tokenIn.getText().toString().trim();
        if (t.isEmpty()) { toast("Age bot token din"); return; }
        botStatus.setText("Detecting chat\u2026");
        new Thread(() -> {
            try {
                Tg tg = new Tg(t);
                String u = "";
                try {
                    JSONObject me = tg.getMe();
                    u = me == null ? "" : me.optString("username", "");
                    if (!u.isEmpty()) p.botUser(u);
                } catch (Exception ignored) { }
                JSONObject res = tg.getUpdates();
                JSONArray arr = res.optJSONArray("result");
                String chat = "";
                String who = "";
                if (arr != null) {
                    for (int i = arr.length() - 1; i >= 0; i--) {
                        JSONObject up = arr.optJSONObject(i);
                        if (up == null) continue;
                        JSONObject msg = up.optJSONObject("message");
                        if (msg == null) msg = up.optJSONObject("channel_post");
                        if (msg == null) continue;
                        JSONObject ch = msg.optJSONObject("chat");
                        if (ch == null) continue;
                        chat = String.valueOf(ch.optLong("id"));
                        who = ch.optString("first_name", ch.optString("title", ""));
                        break;
                    }
                }
                final String fChat = chat, fWho = who, fU = u;
                ui.post(() -> {
                    if (fChat.isEmpty()) {
                        botStatus.setText("\u274c Chat pai ni \u2014 bot ke /start pathan, tarpor abar Detect chapun");
                    } else {
                        chatIn.setText(fChat);
                        p.chat(fChat);
                        botStatus.setText("\u2705 Chat: " + fWho + " (" + fChat + ")");
                        toast("Chat ID saved");
                    }
                });
            } catch (Exception e) {
                ui.post(() -> botStatus.setText("\u274c " + e.getMessage()));
            }
        }).start();
    }

    private void testMsg() {
        p.token(tokenIn.getText().toString());
        p.chat(chatIn.getText().toString());
        final String t = p.token(), ch = p.chat();
        if (t.isEmpty() || ch.isEmpty()) { toast("Token + chat ID din"); return; }
        new Thread(() -> {
            try {
                new Tg(t).withChat(ch).sendMessage("\u2705 <b>TeleBackup</b> test \u2014 connection thik ache.\nChat ID: <code>" + ch + "</code>");
                ui.post(() -> toast("Test message pathano hoyeche"));
            } catch (Exception e) {
                ui.post(() -> toast("Fail: " + e.getMessage()));
            }
        }).start();
    }

    private void allFiles() {
        if (Build.VERSION.SDK_INT < 30) { toast("Android 11+ e lage"); return; }
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            } catch (Exception e2) {
                toast("Settings theke manual grant korte hobe");
            }
        }
    }

    private List<String> neededPerms() {
        List<String> l = new ArrayList<>();
        boolean media = sel("images") || sel("videos") || sel("audio") || sel("whatsapp") || sel("docs") || sel("fullsd");
        if (Build.VERSION.SDK_INT >= 33) {
            if (sel("images")) l.add(Manifest.permission.READ_MEDIA_IMAGES);
            if (sel("videos")) l.add(Manifest.permission.READ_MEDIA_VIDEO);
            if (sel("audio")) l.add(Manifest.permission.READ_MEDIA_AUDIO);
        } else if (media) {
            l.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (sel("contacts")) l.add(Manifest.permission.READ_CONTACTS);
        if (sel("calls")) l.add(Manifest.permission.READ_CALL_LOG);
        if (sel("sms")) l.add(Manifest.permission.READ_SMS);
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS);
        return l;
    }

    private boolean sel(String key) {
        Switch s = sels.get(key);
        return s == null ? p.sel(key) : s.isChecked();
    }

    private boolean hasPerms() {
        for (String perm : neededPerms()) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    private void requestPerms() {
        List<String> need = new ArrayList<>();
        for (String perm : neededPerms()) {
            if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) need.add(perm);
        }
        if (need.isEmpty()) { startNow(); return; }
        requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_PERMS && pendingStart) {
            pendingStart = false;
            startNow();
        }
    }

    private void startBackup(boolean preview) {
        if (BackupBus.state.running) { toast("Backup cholche"); return; }
        String t = tokenIn.getText().toString().trim();
        String ch = chatIn.getText().toString().trim();
        if (t.isEmpty()) { toast("Bot token din (BotFather)"); return; }
        if (ch.isEmpty()) { toast("Chat ID din \u2014 'Detect chat' chapun"); return; }
        p.token(t);
        p.chat(ch);
        if (!preview && !hasPerms()) {
            pendingStart = true;
            requestPerms();
            return;
        }
        startNow();
    }

    private void startNow() {
        boolean preview = swPreview.isChecked();
        Intent i = new Intent(this, BackupService.class)
                .setAction(BackupService.ACTION_START)
                .putExtra(BackupService.EXTRA_PREVIEW, preview);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
        toast(preview ? "Scan shuru\u2026" : "Backup shuru\u2026");
    }

    private void stopBackup() {
        Intent i = new Intent(this, BackupService.class).setAction(BackupService.ACTION_STOP);
        startService(i);
        toast("Stop request pathano hoyeche");
    }

    private void resetHistory() {
        new AlertDialog.Builder(this)
                .setTitle("Reset history")
                .setMessage("Telegram e ja pathano hoyeche tar record muchhe jabe. Porer backup e abar sob file pathabe.")
                .setPositiveButton("Reset", (d, w) -> {
                    new Ledger(this).clear();
                    ledgerCount = 0;
                    p.lastResult("");
                    toast("History reset hoyeche");
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void checkUpdate(boolean manual) {
        if (updStatus == null) return;
        updStatus.setText("Checking GitHub\u2026");
        Updater.check(this, (info, err) -> ui.post(() -> {
            p.lastUpdateCheck(System.currentTimeMillis());
            if (err != null) {
                updStatus.setText("\u26a0 " + err);
                if (manual) toast("Check fail: " + err);
                return;
            }
            String cur = Updater.currentVersion(this);
            if (Updater.newer(info.version, cur)) {
                updStatus.setText("New version: v" + info.version);
                showUpdateDialog(info);
            } else {
                updStatus.setText("\u2705 Latest (v" + cur + ")");
                if (manual) toast("Latest version e achen");
            }
        }));
    }

    private void showUpdateDialog(Updater.Info info) {
        String notes = info.notes == null ? "" : info.notes.trim();
        if (notes.length() > 1500) notes = notes.substring(0, 1500) + "\u2026";
        String size = info.size > 0 ? "\n\nSize: " + Util.human(info.size) : "";
        new AlertDialog.Builder(this)
                .setTitle("Update v" + info.version)
                .setMessage(notes + size)
                .setPositiveButton("Download & install", (d, w) -> downloadUpdate(info))
                .setNegativeButton("Later", null)
                .show();
    }

    private void downloadUpdate(Updater.Info info) {
        updStatus.setText("Downloading v" + info.version + "\u2026");
        Updater.download(this, info,
                (done, total) -> ui.post(() -> updStatus.setText("Downloading\u2026 " + Util.human(done)
                        + (total > 0 ? " / " + Util.human(total) : ""))),
                (apk, err) -> ui.post(() -> {
                    if (err != null) {
                        updStatus.setText("\u274c " + err);
                        toast("Update fail: " + err);
                        return;
                    }
                    updStatus.setText("\u2705 v" + info.version + " downloaded");
                    pendingApk = apk;
                    tryInstall();
                }));
    }

    private void tryInstall() {
        if (pendingApk == null || !pendingApk.exists()) return;
        if (!Updater.canInstall(this)) {
            toast("Install permission din");
            Updater.openInstallSettings(this);
            return;
        }
        try {
            Updater.install(this, pendingApk);
            pendingApk = null;
        } catch (Exception e) {
            updStatus.setText("\u274c Install fail: " + e.getMessage());
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (accessStatus != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                boolean ok = Environment.isExternalStorageManager();
                accessStatus.setText(ok
                        ? "\u2705 All-files access: granted"
                        : "\u26a0\ufe0f All-files access nei \u2014 WhatsApp / whole storage er jonno dorkar");
                accessStatus.setTextColor(ok ? C_GREEN : C_RED);
            } else {
                accessStatus.setText("Android " + Build.VERSION.RELEASE + " \u2014 storage permission diye cholbe");
                accessStatus.setTextColor(C_SUB);
            }
        }
        if (botStatus != null && !p.botUser().isEmpty() && p.token().isEmpty()) {
            botStatus.setText("Bot: @" + p.botUser());
        }
        if (updStatus != null) {
            String last = p.lastUpdateCheck() > 0 ? " \u00b7 checked " + Util.date(p.lastUpdateCheck()) : "";
            updStatus.setText("Installed: v" + Updater.currentVersion(this) + last);
        }
        if (pendingApk != null) tryInstall();
        long now = System.currentTimeMillis();
        if (p.autoUpdate() && now - p.lastUpdateCheck() > 3 * 60 * 60 * 1000L) {
            checkUpdate(false);
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(tick);
        super.onDestroy();
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            BackupBus.S s = BackupBus.state;
            int pct = s.bytesTotal > 0 ? (int) Math.min(100, s.bytesDone * 100 / s.bytesTotal) : 0;
            bar.setProgress(pct);

            if (s.running) {
                bar.setVisibility(View.VISIBLE);
                runStatus.setText(s.phase + " \u2014 " + s.sent + "/" + s.total
                        + " \u00b7 " + Util.human(s.bytesDone) + " / " + Util.human(s.bytesTotal)
                        + "\n" + s.current);
            } else if (s.finished) {
                runStatus.setText("\u2705 Shesh \u2014 " + s.sent + " files (" + s.split + " split), "
                        + s.skipped + " skipped, " + s.failed + " failed \u00b7 " + Util.human(s.bytesDone)
                        + "\nLast run: " + Util.date(s.finishedAt));
            } else {
                String last = p.lastResult();
                runStatus.setText(last.isEmpty() ? "Ready." : "Last backup: " + last + " \u00b7 " + Util.date(p.lastRun()));
            }

            String lt = s.logText();
            if (!lt.equals(lastLog)) {
                lastLog = lt;
                logView.setText(lt);
                logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
            }

            statsView.setText("Already in Telegram: " + ledgerCount + " items"
                    + (s.split > 0 ? " \u00b7 " + s.split + " files split" : ""));

            ui.postDelayed(this, 700);
        }
    };
}
