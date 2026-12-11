package com.antigem.telebackup;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    private final SharedPreferences sp;

    public Prefs(Context c) {
        sp = c.getSharedPreferences("telebackup", Context.MODE_PRIVATE);
    }

    public String token() { return sp.getString("token", ""); }
    public void token(String v) { sp.edit().putString("token", v.trim()).apply(); }

    public String chat() { return sp.getString("chat", ""); }
    public void chat(String v) { sp.edit().putString("chat", v.trim()).apply(); }

    public String botUser() { return sp.getString("botuser", ""); }
    public void botUser(String v) { sp.edit().putString("botuser", v).apply(); }

    public boolean sel(String k) { return sp.getBoolean("sel_" + k, true); }
    public void sel(String k, boolean v) { sp.edit().putBoolean("sel_" + k, v).apply(); }

    public long lastRun() { return sp.getLong("lastrun", 0L); }
    public void lastRun(long v) { sp.edit().putLong("lastrun", v).apply(); }

    public String lastResult() { return sp.getString("lastresult", ""); }
    public void lastResult(String v) { sp.edit().putString("lastresult", v).apply(); }

    public boolean autoUpdate() { return sp.getBoolean("autoupdate", true); }
    public void autoUpdate(boolean v) { sp.edit().putBoolean("autoupdate", v).apply(); }

    public long lastUpdateCheck() { return sp.getLong("lastupdcheck", 0L); }
    public void lastUpdateCheck(long v) { sp.edit().putLong("lastupdcheck", v).apply(); }
}
