package com.antigem.telebackup;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.provider.CallLog;
import android.provider.ContactsContract;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Builds small export files: contacts, call log, SMS, account list, device info. */
public class Exporters {

    static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        if (d == null) d = c.getFilesDir();
        File e = new File(d, "exports");
        e.mkdirs();
        return e;
    }

    private static PrintWriter w(File f) throws Exception {
        return new PrintWriter(new OutputStreamWriter(new FileOutputStream(f), "UTF-8"));
    }

    private static String q(String s) {
        if (s == null) s = "";
        return "\"" + s.replace("\"", "\"\"").replace("\r", " ").replace("\n", " ") + "\"";
    }

    private static String v(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", " ");
    }

    private static void addFile(List<Scanner.Item> out, Context c, File f, String label) {
        if (f == null || !f.exists() || f.length() == 0) return;
        Scanner.Item it = new Scanner.Item();
        it.path = f.getAbsolutePath();
        it.size = f.length();
        it.date = f.lastModified();
        it.label = label;
        out.add(it);
    }

    public static void make(Context c, Prefs p, List<Scanner.Item> out, Set<String> seen, Scanner.Log log) {
        File d = dir(c);

        File info = new File(d, "device-info.txt");
        try {
            PrintWriter w = w(info);
            w.println("TeleBackup device report");
            w.println("Date: " + Util.date(System.currentTimeMillis()));
            w.println("Device: " + Build.MANUFACTURER + " " + Build.MODEL);
            w.println("Android: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
            w.println("Build: " + Build.DISPLAY);
            try {
                StatFs s = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
                w.println("Storage total: " + Util.human(s.getTotalBytes()));
                w.println("Storage free: " + Util.human(s.getAvailableBytes()));
            } catch (Exception ignored) { }
            w.println("App: TeleBackup " + Updater.currentVersion(c));
            w.close();
            addFile(out, c, info, "TeleBackup/device-info.txt");
        } catch (Exception e) {
            log.log("\u26a0 device info: " + e.getMessage());
        }

        if (p.sel("contacts")) {
            try {
                File f = new File(d, "contacts.vcf");
                int n = contacts(c, f);
                addFile(out, c, f, "Contacts/contacts.vcf");
                addFile(out, c, new File(d, "contacts.csv"), "Contacts/contacts.csv");
                log.log("\ud83d\udc64 Contacts: " + n);
            } catch (Exception e) {
                log.log("\u26a0 Contacts: " + e.getMessage());
            }
        }

        if (p.sel("calls")) {
            try {
                File f = new File(d, "call-log.csv");
                int n = calls(c, f);
                addFile(out, c, f, "CallLog/call-log.csv");
                log.log("\ud83d\udcde Call log: " + n);
            } catch (Exception e) {
                log.log("\u26a0 Call log: " + e.getMessage());
            }
        }

        if (p.sel("sms")) {
            try {
                File f = new File(d, "sms.jsonl");
                int n = sms(c, f);
                addFile(out, c, f, "SMS/sms.jsonl");
                log.log("\u2709\ufe0f SMS: " + n);
            } catch (Exception e) {
                log.log("\u26a0 SMS: " + e.getMessage());
            }
        }

        if (p.sel("accounts")) {
            try {
                File f = new File(d, "accounts.csv");
                int n = accounts(c, f);
                addFile(out, c, f, "Accounts/accounts.csv");
                log.log("\ud83d\udd11 Accounts list: " + n);
            } catch (Exception e) {
                log.log("\u26a0 Accounts: " + e.getMessage());
            }
        }
    }

    private static int contacts(Context c, File vcf) throws Exception {
        ContentResolver cr = c.getContentResolver();
        PrintWriter w = w(vcf);
        PrintWriter csv = w(new File(vcf.getParentFile(), "contacts.csv"));
        csv.println("name,phones,emails");
        int n = 0;
        Cursor cur = cr.query(ContactsContract.Contacts.CONTENT_URI,
                new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME},
                null, null, ContactsContract.Contacts.DISPLAY_NAME + " ASC");
        if (cur != null) {
            while (cur.moveToNext()) {
                String id = cur.getString(0);
                String name = cur.getString(1);
                if (name == null) name = "";
                List<String> phones = new ArrayList<>();
                List<String> emails = new ArrayList<>();
                Cursor p2 = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                        ContactsContract.CommonDataKinds.Phone.CONTACT_ID + "=?", new String[]{id}, null);
                if (p2 != null) {
                    while (p2.moveToNext()) {
                        String v = p2.getString(0);
                        if (v != null && !v.trim().isEmpty()) phones.add(v);
                    }
                    p2.close();
                }
                Cursor e2 = cr.query(ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                        new String[]{ContactsContract.CommonDataKinds.Email.ADDRESS},
                        ContactsContract.CommonDataKinds.Email.CONTACT_ID + "=?", new String[]{id}, null);
                if (e2 != null) {
                    while (e2.moveToNext()) {
                        String v = e2.getString(0);
                        if (v != null && !v.trim().isEmpty()) emails.add(v);
                    }
                    e2.close();
                }
                if (phones.isEmpty() && emails.isEmpty()) continue;
                w.println("BEGIN:VCARD");
                w.println("VERSION:3.0");
                w.println("N:" + v(name));
                w.println("FN:" + v(name));
                for (String ph : phones) w.println("TEL;TYPE=CELL:" + v(ph));
                for (String em : emails) w.println("EMAIL:" + v(em));
                w.println("END:VCARD");
                csv.println(q(name) + "," + q(join(phones, " | ")) + "," + q(join(emails, " | ")));
                n++;
            }
            cur.close();
        }
        w.close();
        csv.close();
        return n;
    }

    private static String join(List<String> l, String sep) {
        StringBuilder b = new StringBuilder();
        for (String s : l) {
            if (b.length() > 0) b.append(sep);
            b.append(s);
        }
        return b.toString();
    }

    private static int calls(Context c, File f) throws Exception {
        PrintWriter w = w(f);
        w.println("number,name,type,date,duration_sec");
        int n = 0;
        Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
                        CallLog.Calls.DATE, CallLog.Calls.DURATION},
                null, null, CallLog.Calls.DATE + " DESC");
        if (cur != null) {
            while (cur.moveToNext()) {
                int type = cur.getInt(2);
                String ts = "MISSED";
                if (type == CallLog.Calls.INCOMING_TYPE) ts = "INCOMING";
                else if (type == CallLog.Calls.OUTGOING_TYPE) ts = "OUTGOING";
                else if (type == CallLog.Calls.REJECTED_TYPE) ts = "REJECTED";
                w.println(q(cur.getString(0)) + "," + q(cur.getString(1)) + "," + ts + ","
                        + q(Util.date(cur.getLong(3))) + "," + cur.getLong(4));
                n++;
            }
            cur.close();
        }
        w.close();
        return n;
    }

    @SuppressWarnings("deprecation")
    private static int sms(Context c, File f) throws Exception {
        PrintWriter w = w(f);
        int n = 0;
        Cursor cur = c.getContentResolver().query(Uri.parse("content://sms"),
                new String[]{"address", "date", "type", "body"},
                null, null, "date ASC");
        if (cur != null) {
            while (cur.moveToNext()) {
                JSONObject o = new JSONObject();
                o.put("address", cur.getString(0));
                o.put("date", cur.getLong(1));
                o.put("type", cur.getInt(2));
                o.put("body", cur.getString(3));
                w.println(o.toString());
                n++;
            }
            cur.close();
        }
        w.close();
        return n;
    }

    private static int accounts(Context c, File f) throws Exception {
        PrintWriter w = w(f);
        w.println("name,type");
        int n = 0;
        try {
            AccountManager am = AccountManager.get(c);
            Account[] as = am.getAccounts();
            for (Account a : as) {
                w.println(q(a.name) + "," + q(a.type));
                n++;
            }
        } catch (Exception ignored) { }
        w.close();
        return n;
    }
}
