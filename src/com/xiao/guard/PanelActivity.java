package com.xiao.guard;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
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

/** 隐藏应用面板：长按“桌面助手”打开，点图标直接启动原来的应用。离开就自动关掉。 */
public class PanelActivity extends Activity {

    static volatile long shownAt;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        shownAt = android.os.SystemClock.uptimeMillis();
        Cfg.load(this);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_SECURE);
        w.setDimAmount(0.75f);
        w.setStatusBarColor(Color.TRANSPARENT);

        final float den = getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, (int) (90 * den), 0, (int) (40 * den));

        TextView title = new TextView(this);
        title.setText("收纳");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setPadding((int) (24 * den), 0, (int) (24 * den), (int) (36 * den));
        // 按住标题 1 秒：进入设置
        final android.os.Handler hd = new android.os.Handler();
        final Runnable toSettings = new Runnable() {
            @Override public void run() {
                GuardService.unlockedUntil = android.os.SystemClock.uptimeMillis() + Cfg.secs * 1000L;
                startActivity(new Intent(PanelActivity.this, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }
        };
        title.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, android.view.MotionEvent e) {
                int a = e.getActionMasked();
                if (a == android.view.MotionEvent.ACTION_DOWN) hd.postDelayed(toSettings, 1000);
                else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) hd.removeCallbacks(toSettings);
                return true;
            }
        });
        box.addView(title);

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

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        int cell = (int) (100 * den), icon = (int) (56 * den);
        for (final ResolveInfo r : list) {
            LinearLayout it = new LinearLayout(this);
            it.setOrientation(LinearLayout.VERTICAL);
            it.setGravity(Gravity.CENTER_HORIZONTAL);
            it.setPadding(0, (int) (8 * den), 0, (int) (14 * den));
            ImageView iv = new ImageView(this);
            Drawable d = r.loadIcon(pm);
            iv.setImageDrawable(d);
            it.addView(iv, new LinearLayout.LayoutParams(icon, icon));
            TextView tv = new TextView(this);
            tv.setText(r.loadLabel(pm));
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(12);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding((int) (4 * den), (int) (6 * den), (int) (4 * den), 0);
            it.addView(tv, new LinearLayout.LayoutParams(cell, LinearLayout.LayoutParams.WRAP_CONTENT));
            it.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setClassName(r.activityInfo.packageName, r.activityInfo.name)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    GuardService.allowPkg = r.activityInfo.packageName;
                    GuardService.allowUntil = android.os.SystemClock.uptimeMillis() + 6000;
                    try { startActivity(i); } catch (Throwable ignored) { }
                    finish();
                }
            });
            grid.addView(it, new GridLayout.LayoutParams());
        }
        box.addView(grid);
        if (list.isEmpty()) {
            TextView e = new TextView(this);
            e.setText("还没有要显示的应用\n（在“桌面助手”里选择要保护的应用）");
            e.setTextColor(0xCCFFFFFF);
            e.setGravity(Gravity.CENTER);
            box.addView(e);
        }

        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        sv.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        box.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        setContentView(sv);
    }

    @Override
    protected void onStop() {
        super.onStop();
        finish();     // 切走就关，不留在最近任务里
    }
}
