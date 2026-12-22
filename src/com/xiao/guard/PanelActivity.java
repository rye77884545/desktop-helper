package com.xiao.guard;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 收纳面板：一张刚好装下这些应用的小卡片，浮在华为桌面上。
 * 点卡片外面 = 关闭；从这里打开的应用按返回会回到卡片；
 * 回到华为桌面（按 Home）或锁屏，卡片自动关闭。
 */
public class PanelActivity extends Activity {

    static volatile long shownAt;
    static volatile PanelActivity inst;
    static volatile boolean resumed;

    private final Handler hd = new Handler();

    private final BroadcastReceiver off = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { finish(); }
    };

    /** 由无障碍服务调用：发现回到了华为桌面，而卡片不在前台，就关掉卡片。 */
    static void closeIfHidden() {
        final PanelActivity p = inst;
        if (p == null) return;
        p.hd.postDelayed(new Runnable() {
            @Override public void run() { if (!resumed && inst == p) p.finish(); }
        }, 350);
    }

    /** 把后台的面板拉回前台。返回用了哪种办法（给诊断看）。 */
    static String bringBack(Context c) {
        PanelActivity p = inst;
        if (p == null) return "面板已不在";
        StringBuilder sb = new StringBuilder();
        try {   // 办法一：系统的“移到前台”（需要 REORDER_TASKS 权限）
            android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            am.moveTaskToFront(p.getTaskId(), 0);
            sb.append("办法一已调用 ");
        } catch (Throwable t) { sb.append("办法一出错 "); }
        try {   // 办法二：自己的任务移到前台
            for (android.app.ActivityManager.AppTask t : ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getAppTasks()) {
                if (t.getTaskInfo().id == p.getTaskId()) { t.moveToFront(); sb.append("办法二已调用 "); }
            }
        } catch (Throwable t) { sb.append("办法二出错 "); }
        final PanelActivity fp = p;
        p.hd.postDelayed(new Runnable() {
            @Override public void run() {
                if (!resumed && inst == fp) {   // 都没拉回来：收起面板，免得别人点开直接看到
                    fp.finish();
                    GuardService.noteStatic("面板没被拉回，已收起");
                } else if (resumed) {
                    GuardService.noteStatic("面板已回到前台");
                }
            }
        }, 900);
        return sb.toString().trim();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        inst = this;
        shownAt = SystemClock.uptimeMillis();
        Cfg.load(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);

        final float den = getResources().getDisplayMetrics().density;

        // 全屏透明底：只做“点外面关闭”，看得到后面的华为桌面
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x40000000);
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        // 卡片
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (18 * den);
        card.setPadding(pad, (int) (16 * den), pad, (int) (10 * den));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE62B2F36);
        bg.setCornerRadius(28 * den);
        card.setBackground(bg);
        card.setClickable(true);          // 点卡片里的空白不关闭

        TextView title = new TextView(this);
        title.setText("收纳");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setGravity(Gravity.CENTER);
        title.setPadding((int) (24 * den), (int) (2 * den), (int) (24 * den), (int) (12 * den));
        // 按住标题 1 秒：进入设置
        final Runnable toSettings = new Runnable() {
            @Override public void run() {
                GuardService.unlockedUntil = SystemClock.uptimeMillis() + Cfg.secs * 1000L;
                startActivity(new Intent(PanelActivity.this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }
        };
        title.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) hd.postDelayed(toSettings, 1000);
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) hd.removeCallbacks(toSettings);
                return true;
            }
        });
        card.addView(title);

        PackageManager pm = getPackageManager();
        final List<ResolveInfo> list = new ArrayList<ResolveInfo>();
        String me = getString(R.string.app_name);
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            CharSequence l = r.loadLabel(pm);
            if (l == null) continue;
            String ls = l.toString().trim();
            if (Cfg.labels.contains(ls) && !ls.equals(me)) list.add(r);
        }
        final Collator col = Collator.getInstance(Locale.CHINA);
        final PackageManager fpm = pm;
        Collections.sort(list, new Comparator<ResolveInfo>() {
            @Override public int compare(ResolveInfo a, ResolveInfo c) {
                return col.compare(String.valueOf(a.loadLabel(fpm)), String.valueOf(c.loadLabel(fpm)));
            }
        });

        int cols = list.size() <= 4 ? Math.max(1, list.size()) : (list.size() <= 9 ? 3 : 4);
        int cell = (int) (80 * den), icon = (int) (54 * den);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(cols);
        for (final ResolveInfo r : list) {
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER_HORIZONTAL);
            it.setPadding(0, (int) (6 * den), 0, (int) (10 * den));
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(r.loadIcon(pm));
            it.addView(iv, new LinearLayout.LayoutParams(icon, icon));
            TextView tv = new TextView(this);
            tv.setText(r.loadLabel(pm));
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(12);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding((int) (2 * den), (int) (5 * den), (int) (2 * den), 0);
            it.addView(tv, new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT));
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setClassName(r.activityInfo.packageName, r.activityInfo.name)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    GuardService.allowPkg = r.activityInfo.packageName;
                    GuardService.allowUntil = SystemClock.uptimeMillis() + 6000;
                    try { startActivity(i); } catch (Throwable ignored) { }
                }
            });
            grid.addView(it, new GridLayout.LayoutParams());
        }

        if (list.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("还没有要显示的应用\n按住上面的“收纳”1 秒进入设置选择");
            e.setTextColor(0xCCFFFFFF);
            e.setGravity(Gravity.CENTER);
            e.setPadding(0, (int) (8 * den), 0, (int) (12 * den));
            card.addView(e);
        } else {
            // 应用多时卡片内部滚动，最高占屏幕 65%
            ScrollView sv = new ScrollView(this) {
                @Override protected void onMeasure(int w, int h) {
                    int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.65f);
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
                }
            };
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(grid);
            card.addView(sv);
        }

        root.addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);
        try { registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF)); } catch (Throwable ignored) { }
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        try { unregisterReceiver(off); } catch (Throwable ignored) { }
        if (inst == this) { inst = null; resumed = false; }
        super.onDestroy();
    }
}
