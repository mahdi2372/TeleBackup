package com.antigem.telebackup;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class Scanner {
    public interface Log { void log(String s); }
    public interface Stop { boolean stopped(); }

    public static class Item {
        public String path;
        public Uri uri;
        public long size;
        public long date;
        public String label;

        public String key() {
            return path != null ? path : (uri == null ? "" : uri.toString());
        }
    }

    public static final String ROOT = Environment.getExternalStorageDirectory().getAbsolutePath();

    public static void collect(Context c, Prefs p, List<Item> out, Log log, Stop stop) {
        Set<String> seen = new HashSet<>();

        stopCheck(stop, log);
        Exporters.make(c, p, out, seen, log);

        if (p.sel("images")) media(c, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Photos", seen, out, log, stop);
        if (p.sel("videos")) media(c, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Videos", seen, out, log, stop);
        if (p.sel("audio")) media(c, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Audio", seen, out, log, stop);

        if (p.sel("whatsapp")) {
            String[] wa = {
                    ROOT + "/Android/media/com.whatsapp/WhatsApp",
                    ROOT + "/WhatsApp"
            };
            for (String w : wa) {
                File d = new File(w);
                if (d.exists()) {
                    long[] n = {0};
                    walk(d, seen, out, log, stop, n, 0);
                    log.log("WA " + w.replace(ROOT, "") + ": " + n[0] + " files");
                }
            }
        }

        if (p.sel("docs")) {
            String[] dirs = {"Download", "Documents", "Recordings", "Music", "Movies"};
            for (String d : dirs) {
                File dir = new File(ROOT, d);
                if (dir.exists()) {
                    long[] n = {0};
                    walk(dir, seen, out, log, stop, n, 0);
                    log.log(d + ": " + n[0] + " files");
                }
            }
        }

        if (p.sel("fullsd")) {
            log.log("Walking whole internal storage\u2026");
            long[] n = {0};
            walk(new File(ROOT), seen, out, log, stop, n, 0);
            log.log("Whole storage: " + n[0] + " files");
        }

        out.sort(new Comparator<Item>() {
            public int compare(Item a, Item b) {
                return Long.compare(a.date, b.date);
            }
        });
    }

    private static void stopCheck(Stop stop, Log log) {
        if (stop.stopped()) log.log("Scan stopped.");
    }

    static void add(List<Item> out, Set<String> seen, Item it) {
        if (it == null || it.size <= 0) return;
        String key = it.key() + "|" + it.size;
        if (!seen.add(key)) return;
        out.add(it);
    }

    @SuppressWarnings("deprecation")
    private static void media(Context c, Uri base, String tag, Set<String> seen, List<Item> out, Log log, Stop stop) {
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.DATA};
        Cursor cur = null;
        long n = 0;
        try {
            cur = c.getContentResolver().query(base, proj, null, null,
                    MediaStore.MediaColumns.DATE_MODIFIED + " ASC");
            if (cur != null) {
                int iId = cur.getColumnIndex(MediaStore.MediaColumns._ID);
                int iName = cur.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME);
                int iSize = cur.getColumnIndex(MediaStore.MediaColumns.SIZE);
                int iDate = cur.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED);
                int iData = cur.getColumnIndex(MediaStore.MediaColumns.DATA);
                while (cur.moveToNext() && !stop.stopped()) {
                    long size = iSize >= 0 ? cur.getLong(iSize) : 0;
                    if (size <= 0) continue;
                    long id = iId >= 0 ? cur.getLong(iId) : -1;
                    String name = iName >= 0 ? cur.getString(iName) : null;
                    long date = iDate >= 0 ? cur.getLong(iDate) * 1000L : 0;
                    String path = iData >= 0 ? cur.getString(iData) : null;

                    Item it = new Item();
                    it.size = size;
                    it.date = date;
                    if (path != null && new File(path).exists()) {
                        it.path = path;
                        it.label = Util.rel(path);
                    } else if (id > 0) {
                        it.uri = ContentUris.withAppendedId(base, id);
                        it.label = tag + "/" + (name == null ? ("item-" + id) : name);
                    } else {
                        continue;
                    }
                    add(out, seen, it);
                    n++;
                }
            }
        } catch (Exception e) {
            log.log("\u26a0 " + tag + ": " + e.getMessage());
        } finally {
            if (cur != null) try { cur.close(); } catch (Exception ignored) { }
        }
        log.log(tag + ": " + n + " files");
    }

    private static boolean skipDir(File dir) {
        String name = dir.getName();
        File parent = dir.getParentFile();
        String parentName = parent == null ? "" : parent.getName();
        if ("Android".equals(parentName) && ("data".equals(name) || "obb".equals(name) || "sdk".equals(name))) {
            // Android/data has app-private dirs; our own exports live there and would loop.
            return true;
        }
        if ("com.antigem.telebackup".equals(name)) return true;
        if (".thumbnails".equals(name) || ".Trash".equals(name)) return true;
        return false;
    }

    private static void walk(File dir, Set<String> seen, List<Item> out, Log log, Stop stop, long[] count, int depth) {
        if (depth > 16 || stop.stopped()) return;
        File[] files;
        try {
            files = dir.listFiles();
        } catch (Exception e) {
            return;
        }
        if (files == null) return;
        for (File f : files) {
            if (stop.stopped()) return;
            try {
                if (f.isDirectory()) {
                    if (!skipDir(f)) walk(f, seen, out, log, stop, count, depth + 1);
                } else {
                    long size = f.length();
                    if (size <= 0) continue;
                    if (count[0] % 1000 == 0) log.log("  \u2026 " + count[0] + " files scanned");
                    Item it = new Item();
                    it.path = f.getAbsolutePath();
                    it.size = size;
                    it.date = f.lastModified();
                    it.label = Util.rel(it.path);
                    add(out, seen, it);
                    count[0]++;
                }
            } catch (Exception ignored) { }
        }
    }

    public static List<Item> onlyFiles(List<Item> in) {
        List<Item> out = new ArrayList<>();
        for (Item it : in) if (it.path != null) out.add(it);
        return out;
    }

    public static boolean isBig(Item it) {
        return it.size > 50L * 1024 * 1024;
    }

    public static String androidVersion() {
        return "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
    }
}
