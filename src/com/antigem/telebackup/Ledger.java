package com.antigem.telebackup;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.HashSet;
import java.util.Set;

/** Append-only record of what has already been uploaded, so re-runs resume instead of duplicating. */
public class Ledger {
    private final File file;
    private final Set<String> keys = new HashSet<>();

    public Ledger(Context c) {
        file = new File(c.getFilesDir(), "ledger.jsonl");
        load();
    }

    private void load() {
        if (!file.exists()) return;
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader(file));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                try {
                    JSONObject o = new JSONObject(line);
                    keys.add(o.getString("k") + "|" + o.optLong("s"));
                } catch (Exception ignored) { }
            }
        } catch (Exception ignored) {
        } finally {
            try { if (r != null) r.close(); } catch (Exception ignored) { }
        }
    }

    public boolean has(String key, long size) {
        return keys.contains(key + "|" + size);
    }

    public void mark(String key, long size, String name) {
        keys.add(key + "|" + size);
        try (FileWriter w = new FileWriter(file, true)) {
            JSONObject o = new JSONObject();
            o.put("k", key);
            o.put("s", size);
            o.put("n", name);
            o.put("t", System.currentTimeMillis());
            w.write(o.toString());
            w.write("\n");
        } catch (Exception ignored) { }
    }

    public int size() { return keys.size(); }

    public void clear() {
        keys.clear();
        file.delete();
    }
}
