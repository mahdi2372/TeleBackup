package com.antigem.telebackup;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** GitHub Releases based updater: check latest, download, verify signer, install. */
public class Updater {
    public static final String REPO = "mahdi2372/TeleBackup";
    public static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";

    public static class Info {
        public String tag = "";
        public String version = "";
        public String notes = "";
        public String url = "";
        public long size = 0;
    }

    public interface CheckCb { void done(Info info, String error); }
    public interface ProgressCb { void on(long done, long total); }
    public interface DoneCb { void done(File apk, String error); }

    private static String msg(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    public static String currentVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    public static int[] nums(String v) {
        if (v == null) v = "";
        List<Integer> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if (ch >= '0' && ch <= '9') cur.append(ch);
            else if (cur.length() > 0) {
                out.add(Integer.parseInt(cur.toString()));
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) out.add(Integer.parseInt(cur.toString()));
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    public static boolean newer(String latest, String current) {
        int[] a = nums(latest), b = nums(current);
        int n = Math.max(a.length, b.length);
        for (int i = 0; i < n; i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static HttpURLConnection open(String url) throws IOException {
        String cur = url;
        for (int i = 0; i < 8; i++) {
            HttpURLConnection c = (HttpURLConnection) new URL(cur).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", "TeleBackup");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            int code = c.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("Redirect without location");
                cur = loc.startsWith("http") ? loc : new URL(new URL(cur), loc).toString();
                continue;
            }
            return c;
        }
        throw new IOException("Too many redirects");
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    public static void check(final Context c, final CheckCb cb) {
        new Thread(() -> {
            Info info;
            try {
                info = fromApi();
            } catch (Exception apiErr) {
                try {
                    info = fromRedirect();
                } catch (Exception e2) {
                    cb.done(null, msg(apiErr));
                    return;
                }
            }
            if (info == null || info.url.isEmpty()) { cb.done(null, "Release e APK nei"); return; }
            cb.done(info, null);
        }, "tb-update-check").start();
    }

    /** API path: gives notes + exact asset. Rate limited to 60/h per IP, so we fall back. */
    private static Info fromApi() throws Exception {
        HttpURLConnection con = open(API);
        int code = con.getResponseCode();
        if (code != 200) throw new IOException("GitHub API HTTP " + code);
        JSONObject j = new JSONObject(readAll(con.getInputStream()));
        Info info = new Info();
        info.tag = j.optString("tag_name", "");
        info.version = info.tag.startsWith("v") || info.tag.startsWith("V") ? info.tag.substring(1) : info.tag;
        info.notes = j.optString("body", "");
        JSONArray assets = j.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String name = a.optString("name", "");
                if (name.toLowerCase(Locale.US).endsWith(".apk")) {
                    info.url = a.optString("browser_download_url", "");
                    info.size = a.optLong("size", 0);
                    break;
                }
            }
        }
        if (info.url.isEmpty()) throw new IOException("API release e APK nei");
        return info;
    }

    /** No-API path: /releases/latest redirects to /releases/tag/<tag>, asset name is fixed. */
    private static Info fromRedirect() throws Exception {
        String tag = latestTag();
        Info info = new Info();
        info.tag = tag;
        info.version = tag.startsWith("v") || tag.startsWith("V") ? tag.substring(1) : tag;
        info.url = "https://github.com/" + REPO + "/releases/download/" + tag + "/TeleBackup.apk";
        info.notes = "Release: https://github.com/" + REPO + "/releases/tag/" + tag;
        return info;
    }

    private static String latestTag() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL("https://github.com/" + REPO + "/releases/latest").openConnection();
        con.setInstanceFollowRedirects(false);
        con.setConnectTimeout(20000);
        con.setReadTimeout(30000);
        con.setRequestProperty("User-Agent", "TeleBackup");
        int code = con.getResponseCode();
        String loc = con.getHeaderField("Location");
        if (code >= 300 && code < 400 && loc != null) {
            int i = loc.lastIndexOf("/tag/");
            String tag = i >= 0 ? loc.substring(i + 5) : loc.substring(loc.lastIndexOf('/') + 1);
            tag = tag.split("[?#]")[0];
            if (!tag.isEmpty()) return tag;
        }
        if (code == 200) {
            String html = readAll(con.getInputStream());
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("/releases/tag/([^\"?#]+)").matcher(html);
            if (m.find()) return m.group(1);
        }
        throw new IOException("Latest release khuje pai ni (HTTP " + code + ")");
    }

    public static void download(final Context c, final Info info, final ProgressCb p, final DoneCb cb) {
        new Thread(() -> {
            File dir = new File(c.getExternalFilesDir(null), "update");
            dir.mkdirs();
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) f.delete();

            File out = new File(dir, "TeleBackup-" + info.version.replaceAll("[^0-9A-Za-z._-]", "_") + ".apk");
            File part = new File(dir, out.getName() + ".part");
            try {
                HttpURLConnection con = open(info.url);
                int code = con.getResponseCode();
                if (code != 200) throw new IOException("HTTP " + code);
                long total = info.size;
                String cl = con.getHeaderField("Content-Length");
                try { if (cl != null) total = Long.parseLong(cl.trim()); } catch (Exception ignored) { }

                InputStream in = con.getInputStream();
                FileOutputStream fos = new FileOutputStream(part);
                byte[] buf = new byte[64 * 1024];
                long done = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    fos.write(buf, 0, n);
                    done += n;
                    if (p != null) p.on(done, total);
                }
                fos.close();
                in.close();
                if (info.size > 0 && part.length() != info.size)
                    throw new IOException("Size mismatch (" + part.length() + " != " + info.size + ")");
                if (!part.renameTo(out)) throw new IOException("Cannot rename download");
                if (!sameSigner(c, out)) {
                    out.delete();
                    throw new IOException("Signature mismatch \u2014 APK ta amader signed na, install korbo na");
                }
                cb.done(out, null);
            } catch (Exception e) {
                part.delete();
                cb.done(null, msg(e));
            }
        }, "tb-update-download").start();
    }

    private static boolean sameSigner(Context c, File apk) {
        try {
            PackageManager pm = c.getPackageManager();
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo me = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
                PackageInfo arch = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
                if (me == null || arch == null || me.signingInfo == null || arch.signingInfo == null) return false;
                if (!c.getPackageName().equals(arch.packageName)) return false;
                return same(hashes(me.signingInfo.getApkContentsSigners()),
                            hashes(arch.signingInfo.getApkContentsSigners()));
            } else {
                PackageInfo me = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
                PackageInfo arch = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
                if (me == null || arch == null) return false;
                if (!c.getPackageName().equals(arch.packageName)) return false;
                return same(hashes(me.signatures), hashes(arch.signatures));
            }
        } catch (Exception e) {
            return false;
        }
    }

    private static List<String> hashes(Signature[] sigs) throws Exception {
        List<String> out = new ArrayList<>();
        if (sigs == null) return out;
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (Signature s : sigs) {
            md.reset();
            byte[] d = md.digest(s.toByteArray());
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format(Locale.US, "%02x", x));
            out.add(b.toString());
        }
        return out;
    }

    private static boolean same(List<String> a, List<String> b) {
        return a != null && b != null && !a.isEmpty() && a.equals(b);
    }

    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT >= 26) return c.getPackageManager().canRequestPackageInstalls();
        return true;
    }

    public static void openInstallSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + c.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Exception e) {
            try {
                c.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) { }
        }
    }

    public static void install(Context c, File apk) {
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(ApkProvider.uriFor(apk), "application/vnd.android.package-archive");
        i.setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }
}
