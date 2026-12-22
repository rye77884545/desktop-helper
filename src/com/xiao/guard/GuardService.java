package com.xiao.guard;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.graphics.Rect;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * 文件夹第二页守卫：系统桌面上，文件夹打开且露出被保护的应用图标时，自动按“返回”关掉文件夹。
 * 先长按暗门应用（如“微信读书”）则放行一段时间；锁屏后重新上锁。
 */
public class GuardService extends AccessibilityService {

    static final List<String> log = new ArrayList<String>();
    static volatile long unlockedUntil;
    static volatile long panelRequestedAt;
    /** 收纳面板即将打开的应用：几秒内出现在前台就放行。 */
    static volatile String allowPkg;
    static volatile long allowUntil;
    private static GuardService inst;
    private String sessionPkg;                       // 当前放行中的应用，离开它就失效
    private final java.util.Set<String> lockPkgs = new java.util.HashSet<String>();

    private final Handler h = new Handler();
    private String homePkg = "com.huawei.android.launcher";
    private long lastScan, lastAct;
    private String lastNote = "";
    private int W, H;

    static boolean enabled(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(c.getPackageName() + "/");
    }

    private final BroadcastReceiver off = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { unlockedUntil = 0; sessionPkg = null; }
    };

    private final Runnable scanRun = new Runnable() {
        @Override public void run() { scan(false); }
    };

    @Override
    protected void onServiceConnected() {
        Cfg.load(this);
        try {
            ResolveInfo r = getPackageManager().resolveActivity(
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0);
            if (r != null && r.activityInfo != null && !"android".equals(r.activityInfo.packageName))
                homePkg = r.activityInfo.packageName;
        } catch (Throwable ignored) { }
        inst = this;
        apply();
        W = getResources().getDisplayMetrics().widthPixels;
        H = getResources().getDisplayMetrics().heightPixels;
        try { registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF)); } catch (Throwable ignored) { }
        note("服务已启动，桌面：" + homePkg);
    }

    /** 设置改了以后调用：更新监听范围和锁定名单。 */
    static void refresh() { if (inst != null) inst.apply(); }

    private void apply() {
        lockPkgs.clear();
        try {
            android.content.pm.PackageManager pm = getPackageManager();
            String me = getString(R.string.app_name);
            for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                CharSequence l = r.loadLabel(pm);
                if (l != null && Cfg.labels.contains(l.toString().trim()) && !l.toString().trim().equals(me))
                    lockPkgs.add(r.activityInfo.packageName);
            }
            AccessibilityServiceInfo info = getServiceInfo();
            if (info != null) {
                int types = AccessibilityEvent.TYPE_VIEW_LONG_CLICKED | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
                if (Cfg.guard) types |= AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED | AccessibilityEvent.TYPE_VIEW_SCROLLED;
                info.eventTypes = types;
                // 锁定开着时要看所有应用；否则只看桌面
                info.packageNames = Cfg.lock ? null : new String[]{homePkg};
                setServiceInfo(info);
            }
        } catch (Throwable ignored) { }
    }

    /** 锁定：名单里的应用不是从收纳面板打开的，就送回桌面。 */
    private void checkLock(String pkg) {
        if (!Cfg.lock || lockPkgs.isEmpty()) return;
        if (lockPkgs.contains(pkg)) {
            if (pkg.equals(sessionPkg)) return;
            if (pkg.equals(allowPkg) && SystemClock.uptimeMillis() < allowUntil) {
                sessionPkg = pkg;
                allowPkg = null;
                return;
            }
            // 按“返回”退掉刚打开的应用，回到点它之前的地方（桌面或文件夹），而不是跳回主桌面
            performGlobalAction(GLOBAL_ACTION_BACK);
            final String fp = pkg;
            h.postDelayed(new Runnable() {
                @Override public void run() {
                    // 如果应用没被“返回”退掉（有的应用会拦返回键），再退一次
                    try {
                        AccessibilityNodeInfo r = getRootInActiveWindow();
                        if (r != null && fp.contentEquals(String.valueOf(r.getPackageName())) && !fp.equals(sessionPkg)) {
                            performGlobalAction(GLOBAL_ACTION_BACK);
                            note("再按一次返回：" + fp);
                        }
                    } catch (Throwable ignored) { }
                }
            }, 400);
            note("★已拦下直接打开：" + pkg);
            return;
        }
        // 输入法、通知栏、系统弹窗、自己的界面，不算“离开”
        if (pkg.equals(getPackageName()) || pkg.equals("com.android.systemui") || pkg.equals("android")
                || pkg.contains("inputmethod") || pkg.contains("permissioncontroller") || pkg.contains(".ime")
                || pkg.equals("com.baidu.input_huawei") || pkg.startsWith("com.baidu.input")) return;
        if (sessionPkg != null) sessionPkg = null;   // 去了别的应用或回到桌面：放行结束
    }

    @Override
    public void onDestroy() {
        if (inst == this) inst = null;
        try { unregisterReceiver(off); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) checkLock(e.getPackageName().toString());
        if (!homePkg.contentEquals(e.getPackageName())) return;
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) PanelActivity.closeIfHidden();  // 回到华为桌面：收起面板
        if (e.getEventType() == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            StringBuilder sb = new StringBuilder();
            for (CharSequence t : e.getText()) if (t != null) sb.append(t).append(' ');
            if (e.getContentDescription() != null) sb.append(e.getContentDescription()).append(' ');
            try {
                AccessibilityNodeInfo s = e.getSource();
                if (s != null) {
                    if (s.getText() != null) sb.append(s.getText()).append(' ');
                    if (s.getContentDescription() != null) sb.append(s.getContentDescription());
                }
            } catch (Throwable ignored) { }
            String t = sb.toString().trim();
            String me = getString(R.string.app_name);
            boolean ok = Cfg.trigger.length() > 0 && t.contains(Cfg.trigger);
            if (ok) unlockedUntil = SystemClock.uptimeMillis() + Cfg.secs * 1000L;
            note((ok ? "★解锁 " + Cfg.secs + " 秒，长按了：" : "长按了：") + (t.length() == 0 ? "（系统没给出名字）" : t));
            return;
        }
        if (!Cfg.guard || SystemClock.uptimeMillis() < unlockedUntil) return;   // 自动关文件夹已关闭
        long now = SystemClock.uptimeMillis();
        h.removeCallbacks(scanRun);
        if (now - lastScan >= 16) scan(false); else h.postDelayed(scanRun, 16);   // 约一帧，尽快发现
    }

    private void scan(boolean second) {
        long now = SystemClock.uptimeMillis();
        lastScan = now;
        if (now < unlockedUntil || Cfg.labels.isEmpty()) return;
        AccessibilityNodeInfo root;
        try { root = getRootInActiveWindow(); } catch (Throwable t) { return; }
        if (root == null || root.getPackageName() == null || !homePkg.contentEquals(root.getPackageName())) return;
        hitNode = null;
        String[] res = new String[2];           // [0] 露出的被保护应用  [1] 是否看到文件夹名
        walk(root, res, 0);
        if (res[0] == null) return;
        if (Cfg.folder.length() > 0 && res[1] == null) {
            note("看到“" + res[0] + "”，但没看到文件夹名“" + Cfg.folder + "”，未拦截");
            return;
        }
        if (now - lastAct < 200) return;
        lastAct = now;
        boolean ok = performGlobalAction(GLOBAL_ACTION_BACK);   // 关掉文件夹
        note("★拦截：" + res[0] + (ok ? "" : "  [动作失败]"));
    }

    private final Rect rc = new Rect();
    private AccessibilityNodeInfo hitNode;

    private void walk(AccessibilityNodeInfo n, String[] res, int depth) {
        if (n == null || depth > 40) return;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if ((t != null || d != null) && n.isVisibleToUser()) {
            n.getBoundsInScreen(rc);
            boolean on = rc.width() > 0 && rc.height() > 0 && rc.right > 0 && rc.left < W && rc.bottom > 0 && rc.top < H;
            if (on) {
                String ts = t == null ? "" : t.toString().trim(), ds = d == null ? "" : d.toString().trim();
                if (res[1] == null && Cfg.folder.length() > 0 && (ts.equals(Cfg.folder) || ds.startsWith(Cfg.folder))) res[1] = "y";
                if (res[0] == null) {
                    for (String l : Cfg.labels) {
                        if (ts.equals(l) || (ds.length() > 0 && ds.startsWith(l))) { res[0] = l; hitNode = n; break; }
                    }
                }
            }
        }
        if (res[0] != null && (res[1] != null || Cfg.folder.length() == 0)) return;
        int c = n.getChildCount();
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo k = null;
            try { k = n.getChild(i); } catch (Throwable ignored) { }
            if (k != null) walk(k, res, depth + 1);
        }
    }

    /** 从节点往上找，逐个执行“点击”；返回说明文字（给诊断看）。 */
    private String clickUp(AccessibilityNodeInfo n) {
        if (n == null) return "没有图标节点";
        try {
            boolean fresh = n.refresh();
            for (int i = 0; n != null && i < 6; i++) {
                if (n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return "成功（第" + (i + 1) + "层）";
                n = n.getParent();
            }
            return fresh ? "失败（节点有效但不响应）" : "失败（节点已失效）";
        } catch (Throwable t) {
            return "出错 " + t.getClass().getSimpleName();
        }
    }

    private AccessibilityNodeInfo findText(AccessibilityNodeInfo n, String txt, int depth) {
        if (n == null || depth > 40) return null;
        CharSequence t = n.getText(), d = n.getContentDescription();
        if (n.isVisibleToUser() && ((t != null && t.toString().trim().equals(txt))
                || (d != null && d.toString().trim().startsWith(txt)))) return n;
        int c = n.getChildCount();
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo k = null;
            try { k = n.getChild(i); } catch (Throwable ignored) { }
            AccessibilityNodeInfo r = findText(k, txt, depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private void note(String s) {
        synchronized (log) {
            if (s.equals(lastNote)) return;      // 连续相同的不重复记
            lastNote = s;
            log.add(0, new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            while (log.size() > 20) log.remove(log.size() - 1);
        }
    }

    @Override
    public void onInterrupt() { }
}
