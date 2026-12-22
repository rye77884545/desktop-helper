package com.xiao.guard;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

public class SettingsActivity extends Activity {

    private TextView status, apps;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Cfg.load(this);
        boolean configured = !Cfg.labels.isEmpty();
        if (configured && android.os.SystemClock.uptimeMillis() > GuardService.unlockedUntil) {
            // 平时点开只看到这句话；在屏幕上按住 1 秒，才打开收纳面板
            TextView t = new TextView(this);
            int pd = (int) (32 * getResources().getDisplayMetrics().density);
            t.setPadding(pd, pd * 3, pd, pd);
            t.setTextSize(16);
            t.setText("桌面助手正在运行\n\n正在为桌面文件夹优化翻页与动画体验，无需操作。");
            final android.os.Handler hd = new android.os.Handler();
            final Runnable open = new Runnable() {
                @Override public void run() {
                    try { ((android.os.Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(30); } catch (Throwable ignored) { }
                    startActivity(new Intent(SettingsActivity.this, PanelActivity.class));
                    overridePendingTransition(0, 0);
                    finish();
                }
            };
            t.setOnTouchListener(new View.OnTouchListener() {
                @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == android.view.MotionEvent.ACTION_DOWN) hd.postDelayed(open, 1000);
                    else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) hd.removeCallbacks(open);
                    return true;
                }
            });
            setContentView(t, new android.view.ViewGroup.LayoutParams(-1, -1));
            status = null;
            return;
        }

        int p = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(p, p, p, p);

        status = text(box, "", 16);
        button(box, "打开无障碍设置", new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable ignored) { }
            }
        });

        text(box, "\n文件夹名称（留空 = 不检查文件夹名）", 13);
        final EditText folder = edit(box, Cfg.folder);
        text(box, "暗门应用（长按它才能进第二页）", 13);
        final EditText trigger = edit(box, Cfg.trigger);
        text(box, "解锁后放行的秒数", 13);
        final EditText secs = edit(box, String.valueOf(Cfg.secs));
        secs.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        button(box, "保存", new View.OnClickListener() {
            @Override public void onClick(View v) {
                Cfg.folder = folder.getText().toString().trim();
                Cfg.trigger = trigger.getText().toString().trim();
                try { Cfg.secs = Math.max(5, Math.min(600, Integer.parseInt(secs.getText().toString().trim()))); }
                catch (Throwable t) { Cfg.secs = 60; }
                Cfg.save(SettingsActivity.this);
                secs.setText(String.valueOf(Cfg.secs));
                android.widget.Toast.makeText(SettingsActivity.this, "已保存", android.widget.Toast.LENGTH_SHORT).show();
            }
        });

        final android.widget.CheckBox g = new android.widget.CheckBox(this);
        g.setText("翻到文件夹第二页时自动关闭文件夹");
        g.setChecked(Cfg.guard);
        g.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                Cfg.guard = on;
                Cfg.save(SettingsActivity.this);
                GuardService.refresh();
            }
        });
        box.addView(g);
        final android.widget.CheckBox lk = new android.widget.CheckBox(this);
        lk.setText("面板里的应用只能从收纳面板打开（直接点图标打不开）");
        lk.setChecked(Cfg.lock);
        lk.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                Cfg.lock = on;
                Cfg.save(SettingsActivity.this);
                GuardService.refresh();
            }
        });
        box.addView(lk);

        text(box, "\n要放进面板的应用（长按“桌面助手”打开）", 13);
        apps = text(box, "", 15);
        button(box, "选择应用", new View.OnClickListener() {
            @Override public void onClick(View v) { pick(); }
        });
        button(box, "查看诊断记录", new View.OnClickListener() {
            @Override public void onClick(View v) {
                StringBuilder sb = new StringBuilder();
                synchronized (GuardService.log) {
                    if (GuardService.log.isEmpty()) sb.append("还没有记录。去桌面打开文件夹、翻页、长按暗门应用后再来看。");
                    for (String l : GuardService.log) sb.append(l).append("\n\n");
                }
                new AlertDialog.Builder(SettingsActivity.this).setTitle("诊断记录（最新在上）")
                        .setMessage(sb.toString()).setPositiveButton("好", null).show();
            }
        });

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (status == null) return;
        status.setText(GuardService.enabled(this) ? "状态：已开启 ✓" : "状态：未开启。点下面的按钮，在无障碍里打开“桌面助手”。");
        showApps();
    }

    private void showApps() {
        StringBuilder sb = new StringBuilder();
        for (String s : new TreeSet<String>(Cfg.labels)) sb.append(sb.length() > 0 ? "、" : "").append(s);
        apps.setText(sb.length() == 0 ? "（还没有选）" : sb.toString());
    }

    private void pick() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        TreeSet<String> set = new TreeSet<String>(Collator.getInstance(Locale.CHINA));
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            CharSequence l = r.loadLabel(pm);
            if (l != null && l.toString().trim().length() > 0) set.add(l.toString().trim());
        }
        set.addAll(Cfg.labels);
        final List<String> names = new ArrayList<String>(set);
        final boolean[] on = new boolean[names.size()];
        for (int k = 0; k < on.length; k++) on[k] = Cfg.labels.contains(names.get(k));
        new AlertDialog.Builder(this).setTitle("勾选要保护的应用")
                .setMultiChoiceItems(names.toArray(new String[0]), on, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override public void onClick(DialogInterface d, int w, boolean c) { on[w] = c; }
                })
                .setPositiveButton("确定", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        HashSet<String> s = new HashSet<String>();
                        for (int k = 0; k < on.length; k++) if (on[k]) s.add(names.get(k));
                        Cfg.labels = s;
                        Cfg.save(SettingsActivity.this);
                        GuardService.refresh();
                        showApps();
                    }
                })
                .setNegativeButton("取消", null).show();
    }

    private TextView text(LinearLayout box, String s, int sp) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        box.addView(t);
        return t;
    }

    private EditText edit(LinearLayout box, String s) {
        EditText e = new EditText(this);
        e.setText(s);
        e.setSingleLine(true);
        box.addView(e);
        return e;
    }

    private void button(LinearLayout box, String s, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(s);
        b.setOnClickListener(l);
        box.addView(b);
    }
}
