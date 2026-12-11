package com.antigem.telebackup;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

public class BackupService extends Service {
    public static final String ACTION_START = "com.antigem.telebackup.START";
    public static final String ACTION_STOP = "com.antigem.telebackup.STOP";
    public static final String EXTRA_PREVIEW = "preview";
    public static final int NOTIF_ID = 42;
    static final long LIMIT = 50L * 1024 * 1024 - 1024 * 1024;

    private final BackupBus.S st = BackupBus.state;
    private volatile boolean stopped = false;
    private PowerManager.WakeLock wl;
    private long lastNotifAt = 0;
    private NotificationManager nm;
    private Prefs prefs;

    @Override
    public void onCreate() {
        super.onCreate();
        nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel("backup", "Backup", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopped = true;
            st.stop = true;
            st.addLog("\u23f9 Stop requested");
            return START_NOT_STICKY;
        }
        if (ACTION_START.equals(action)) {
            boolean preview = intent != null && intent.getBooleanExtra(EXTRA_PREVIEW, false);
            startForeground(NOTIF_ID, notif("Preparing\u2026", -1));
            if (!st.running) {
                stopped = false;
                new Thread(() -> runBackup(preview), "backup").start();
            }
        }
        return START_NOT_STICKY;
    }

    private void runBackup(boolean preview) {
        synchronized (st) {
            if (st.running) return;
            st.reset();
        }
        st.preview = preview;
        prefs = new Prefs(this);
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "telebackup:run");
        wl.setReferenceCounted(false);
        wl.acquire();

        try {
            String token = prefs.token();
            String chat = prefs.chat();
            if (token.isEmpty()) { st.addLog("\u274c Bot token nei. Setup kore nin."); return; }
            if (chat.isEmpty()) { st.addLog("\u274c Chat ID nei. 'Detect chat' chapun (bot ke /start pathate hobe)."); return; }
            if (!Util.online(this)) { st.addLog("\u274c Internet connection nei."); return; }

            Tg tg = new Tg(token).withChat(chat);
            JSONObject me = tg.getMe();
            String uname = me == null ? "?" : me.optString("username", "?");
            st.addLog("\ud83e\udd16 Bot ready: @" + uname);

            if (!preview) {
                try {
                    tg.sendMessage("\ud83d\ude80 <b>TeleBackup</b> shuru hoyeche\n" + Util.date(System.currentTimeMillis())
                            + "\nFile ashte thakbe\u2026");
                } catch (Exception ignored) { }
            }

            st.phase = "Scanning";
            st.addLog("\ud83d\udd0d Scanning phone\u2026");
            List<Scanner.Item> items = new ArrayList<>();
            Scanner.Log scanLog = s -> {
                st.addLog(s);
                long now = System.currentTimeMillis();
                if (now - lastNotifAt > 2500) {
                    lastNotifAt = now;
                    nm.notify(NOTIF_ID, notif("Scanning \u00b7 " + Util.shorten(s, 30), -1));
                }
            };
            Scanner.collect(this, prefs, items, scanLog, () -> stopped || st.stop);

            long totalBytes = 0;
            for (Scanner.Item it : items) totalBytes += it.size;
            st.total = items.size();
            st.bytesTotal = totalBytes;
            st.addLog("\ud83d\udce6 " + items.size() + " files \u00b7 " + Util.human(totalBytes));

            if (preview) {
                st.addLog("\ud83d\udc40 Preview only \u2014 kichu upload hoyni.");
                return;
            }

            Ledger ledger = new Ledger(this);
            st.addLog("\u2705 Already in Telegram: " + ledger.size() + " files");

            File skipFile = new File(Exporters.dir(this), "skipped-oversize.txt");
            PrintWriter skip = null;
            try {
                skip = new PrintWriter(new OutputStreamWriter(new FileOutputStream(skipFile), "UTF-8"));
                skip.println("Files larger than 50 MB (Telegram Bot API limit)");
            } catch (Exception ignored) { }

            st.phase = "Uploading";
            for (Scanner.Item it : items) {
                if (stopped || st.stop) { st.addLog("\u23f9 Stopped by user."); break; }
                if (it.size >= LIMIT) {
                    st.oversize++;
                    st.skipped++;
                    if (skip != null) skip.println(it.size + "\t" + it.label);
                    continue;
                }
                if (ledger.has(it.key(), it.size)) {
                    st.skipped++;
                    continue;
                }

                st.current = it.label == null ? "" : it.label;
                File src = it.path == null ? null : new File(it.path);
                File tmp = null;
                if (src == null || !src.exists() || !src.canRead() || src.length() != it.size) {
                    if (it.uri != null) {
                        tmp = copyUri(it.uri);
                        if (tmp == null) {
                            st.failed++;
                            st.addLog("\u26a0 Cannot read: " + it.label);
                            continue;
                        }
                        src = tmp;
                    } else {
                        st.failed++;
                        continue;
                    }
                }
                boolean ok = upload(tg, src, it, ledger);
                if (tmp != null) tmp.delete();
                if (ok) {
                    st.sent++;
                    st.bytesDone += it.size;
                } else {
                    st.failed++;
                }
                notifyProgress();
                Util.sleep(900);
            }

            if (skip != null) {
                skip.close();
                if (st.oversize > 0) {
                    st.addLog("\u26a0 " + st.oversize + " files > 50MB \u2014 skip list pathachhi");
                    try {
                        tg.sendDocument(skipFile, "<b>\u26a0\ufe0f Skipped \u2014 bot 50MB limit</b>\nBoro video gulo Telegram bot diye pathano jay na.", null);
                    } catch (Exception e) {
                        st.addLog("skip list upload fail: " + e.getMessage());
                    }
                } else {
                    skipFile.delete();
                }
            }

            String summary = "\u2705 <b>TeleBackup shesh</b>\n"
                    + "\ud83d\udce4 Sent: " + st.sent + "\n"
                    + "\u23ed Skipped (already/size): " + st.skipped + "\n"
                    + "\u26a0\ufe0f Failed: " + st.failed + "\n"
                    + "\ud83d\udcbe " + Util.human(st.bytesDone) + "\n"
                    + "\ud83d\udd52 " + Util.date(System.currentTimeMillis());
            st.phase = "Done";
            if (st.sent > 0 || st.failed > 0) {
                try { tg.sendMessage(summary); } catch (Exception ignored) { }
            }
            st.addLog("\u2705 Done \u2014 " + st.sent + " uploaded, " + st.failed + " failed");
            prefs.lastRun(System.currentTimeMillis());
            prefs.lastResult(st.sent + " files \u00b7 " + Util.human(st.bytesDone));

            writeReport();
        } catch (Exception e) {
            String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            st.addLog("\u274c " + m);
        } finally {
            if (wl != null && wl.isHeld()) wl.release();
            st.running = false;
            st.finished = true;
            st.finishedAt = System.currentTimeMillis();
            stopForeground(true);
            if (!preview && !stopped) {
                Notification.Builder nb;
                if (Build.VERSION.SDK_INT >= 26) nb = new Notification.Builder(this, "backup");
                else nb = new Notification.Builder(this);
                Notification n = nb.setContentTitle("TeleBackup")
                        .setContentText(st.sent + " files uploaded \u00b7 " + Util.human(st.bytesDone))
                        .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                        .setContentIntent(openIntent())
                        .setAutoCancel(true)
                        .build();
                nm.notify(43, n);
            }
            stopSelf();
        }
    }

    private PendingIntent openIntent() {
        Intent i = new Intent(this, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private boolean upload(Tg tg, File f, Scanner.Item it, Ledger ledger) {
        long size = f.length();
        String label = Util.shorten(it.label == null ? f.getName() : it.label, 600);
        String cap = "\ud83d\udcc1 <b>" + Util.html(label) + "</b>\n"
                + "\ud83d\udcc5 " + Util.date(it.date) + " \u00b7 " + Util.human(size);
        final long baseBytes = st.bytesDone;

        for (int attempt = 1; attempt <= 6; attempt++) {
            if (stopped || st.stop) return false;
            try {
                tg.sendDocument(f, cap, (sent, total) -> {
                    st.bytesDone = baseBytes + sent;
                    long now = System.currentTimeMillis();
                    if (now - lastNotifAt > 1200) notifyProgress();
                });
                st.bytesDone = baseBytes + size;
                ledger.mark(it.key(), it.size, f.getName());
                return true;
            } catch (Tg.Err e) {
                if (e.code == 429) {
                    int wait = (e.retry > 0 ? e.retry : 20) + 2;
                    st.addLog("\u23f3 Rate limit \u2014 wait " + wait + "s");
                    Util.sleep(wait * 1000L);
                    continue;
                }
                if (e.code == 400) {
                    st.addLog("\u26a0 Rejected " + f.getName() + ": " + e.getMessage());
                    return false;
                }
                st.addLog("\u26a0 " + e.code + " " + e.getMessage() + " (try " + attempt + ")");
                Util.sleep(4000L * attempt);
            } catch (Exception e) {
                String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                st.addLog("\u26a0 " + m + " (try " + attempt + ")");
                if (!Util.online(this)) {
                    st.addLog("\ud83d\udcf5 No internet \u2014 waiting");
                    Util.sleep(20000);
                } else {
                    Util.sleep(5000L * attempt);
                }
            }
        }
        return false;
    }

    private File copyUri(Uri uri) {
        File tmp = new File(getCacheDir(), "up_" + System.nanoTime() + ".bin");
        InputStream in = null;
        OutputStream out = null;
        try {
            in = getContentResolver().openInputStream(uri);
            if (in == null) return null;
            out = new FileOutputStream(tmp);
            byte[] b = new byte[64 * 1024];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            out.close();
            out = null;
            in.close();
            in = null;
            return tmp;
        } catch (Exception e) {
            tmp.delete();
            return null;
        } finally {
            try { if (in != null) in.close(); } catch (Exception ignored) { }
            try { if (out != null) out.close(); } catch (Exception ignored) { }
        }
    }

    private Notification notif(String text, int pct) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(this, "backup");
        else b = new Notification.Builder(this);
        b.setContentTitle("TeleBackup")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentIntent(openIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (pct >= 0) b.setProgress(100, pct, false);
        else b.setProgress(0, 0, true);
        if (Build.VERSION.SDK_INT >= 24) b.setSubText(Util.human(st.bytesDone) + " / " + Util.human(st.bytesTotal));
        Intent stop = new Intent(this, BackupService.class).setAction(ACTION_STOP);
        b.addAction(new Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel, "Stop",
                PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_IMMUTABLE)).build());
        return b.build();
    }

    private void notifyProgress() {
        lastNotifAt = System.currentTimeMillis();
        int pct = st.total > 0 ? (int) Math.min(100, st.sent * 100 / st.total) : 0;
        String cur = Util.shorten(st.current, 34);
        String line = st.sent + "/" + st.total + " \u00b7 " + Util.human(st.bytesDone) + " \u00b7 " + cur;
        nm.notify(NOTIF_ID, notif(line, pct));
    }

    private void writeReport() {
        try {
            File f = new File(Exporters.dir(this), "backup-report.txt");
            PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(f), "UTF-8"));
            w.println("TeleBackup run report");
            w.println("Started : " + Util.date(st.startedAt));
            w.println("Finished: " + Util.date(System.currentTimeMillis()));
            w.println("Uploaded: " + st.sent);
            w.println("Skipped : " + st.skipped + " (of which " + st.oversize + " over 50MB)");
            w.println("Failed  : " + st.failed);
            w.println("Bytes   : " + Util.human(st.bytesDone) + " / " + Util.human(st.bytesTotal));
            w.close();
        } catch (Exception ignored) { }
    }
}
