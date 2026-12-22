package com.xiao.guard;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

final class Cfg {
    static volatile String folder = "华为应用", trigger = "微信读书";
    static volatile Set<String> labels = new HashSet<String>();
    static volatile int secs = 60;
    static volatile boolean guard = false;   // 翻到第二页自动关文件夹（默认关）
    static volatile boolean lock = true;     // 名单里的应用只能从收纳面板打开

    static void load(Context c) {
        SharedPreferences sp = c.getSharedPreferences("cfg", 0);
        folder = sp.getString("folder", "华为应用").trim();
        trigger = sp.getString("trigger", "微信读书").trim();
        labels = new HashSet<String>(sp.getStringSet("labels", new HashSet<String>()));
        if (labels.remove(c.getString(R.string.app_name))) {      // 旧版本会自动把“桌面助手”加进名单，这里去掉
            sp.edit().putStringSet("labels", new HashSet<String>(labels)).apply();
        }
        secs = sp.getInt("secs", 60);
        guard = sp.getBoolean("guard", false);
        lock = sp.getBoolean("lock", true);
    }

    static void save(Context c) {
        c.getSharedPreferences("cfg", 0).edit().putString("folder", folder).putString("trigger", trigger)
                .putStringSet("labels", new HashSet<String>(labels)).putInt("secs", secs).putBoolean("guard", guard).putBoolean("lock", lock).apply();
    }
}
