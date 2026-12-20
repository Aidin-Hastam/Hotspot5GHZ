package com.aydin.hotspot5gfix;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;


/**
 * Hotspot5G Fix v1.0. MainActivity references only framework-public types
 * and zero Shizuku types;
 * all stub-typed hidden-API code lives in Engine, loaded reflectively
 * after the UI is up so it can never block startup.
 */
public class MainActivity extends Activity implements Work.Host {
    private static final int REQ_SHIZUKU = 1001;
    private static final int REQ_PERMS = 1002;

    private TextView statusView;
    private View statusDot;
    private TextView logView;
    private final StringBuilder logBuf = new StringBuilder();
    private final SimpleDateFormat ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    private Work work;
    private volatile boolean busy;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        App.breadcrumb(this, "activity_onCreate");
        try {
            buildUi();
        } catch (Throwable t) {
            // Last-resort static UI so the user always sees something.
            try {
                TextView tv = new TextView(this);
                tv.setText("Hotspot5G Fix v1.0\nUI build failed: " + t);
                setContentView(tv);
            } catch (Throwable ignored) { }
            return;
        }
        App.breadcrumb(this, "ui_shown");
        step("showPreviousCrash", this::showPreviousCrash);
        step("loadEngine", () -> {
            Class<?> cls = Class.forName("com.aydin.hotspot5gfix.Engine");
            work = (Work) cls.getConstructor(Work.Host.class).newInstance(this);
            work.init(this);
            log("Engine loaded");
        });
        step("registerCallback", () -> { if (work != null) work.registerCallback(); });
        step("Shizuku listeners", () -> {
            if (work == null) return;
            work.setShizukuListener(new Work.ShizukuListener() {
                @Override public void onPermissionResult(boolean granted) {
                    log("Shizuku permission: " + (granted ? "granted" : "DENIED"));
                    refreshStatus();
                }
                @Override public void onBinderChanged() { refreshStatus(); }
            });
        });
        step("requestRuntimePerms", this::requestRuntimePerms);
        step("refreshStatus", this::refreshStatus);
        App.breadcrumb(this, "init_done");
        log("Hotspot5GHZ v1.0 ready. Start Shizuku, grant permission, then tap Force 5 GHz.");
    }

    private interface Step { void run() throws Exception; }

    private void step(String name, Step s) {
        try { s.run(); } catch (Throwable t) { log("step " + name + " failed: " + t); }
    }

    private void showPreviousCrash() {
        showFile("crash.txt", "previous crash");
        showFile("breadcrumbs_prev.txt", "previous run breadcrumbs");
    }

    private void showFile(String name, String label) {
        try {
            File f = new File(getFilesDir(), name);
            if (f.exists()) {
                String txt = new String(Files.readAllBytes(f.toPath()), "UTF-8");
                if (!txt.trim().isEmpty())
                    log("=== " + label + " ===\n" + txt + "=== end " + label + " ===");
                f.delete();
            }
        } catch (Throwable t) {
            log("reading " + name + " failed: " + t);
        }
    }

    private boolean shizukuRunning() {
        return work != null && work.shizukuRunning();
    }

    private boolean shizukuGranted() {
        return work != null && work.shizukuGranted();
    }

    @Override
    protected void onDestroy() {
        try { if (work != null) work.detachShizukuListeners(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    // ---------- UI ----------

    // ---------- UI (v1.0 redesign: dark, cards, no external resources) ----------

    private static final int C_BG = 0xFF0F1115;
    private static final int C_CARD = 0xFF1A1E26;
    private static final int C_CARD2 = 0xFF12151C;
    private static final int C_TEXT = 0xFFECEFF4;
    private static final int C_MUTED = 0xFF9AA4B2;
    private static final int C_ACCENT = 0xFF35C759;
    private static final int C_BLUE = 0xFF4FC3F7;
    private static final int C_RED = 0xFFFF5252;
    private static final int C_AMBER = 0xFFFFB300;

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable rounded(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable outlined(float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(C_CARD);
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), 0xFF2A3040);
        return g;
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(C_CARD, 16));
        c.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private Button primaryButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(18);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(0xFF06280F);
        b.setAllCaps(false);
        b.setBackground(rounded(C_ACCENT, 16));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
        lp.bottomMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private Button secondaryButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setTextColor(C_TEXT);
        b.setAllCaps(false);
        b.setBackground(outlined(14));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(52), 1f);
        lp.setMargins(dp(4), 0, dp(4), dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private LinearLayout buttonRow(Button a, Button b) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(a);
        row.addView(b);
        return row;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        root.setPadding(dp(16), dp(20), dp(16), dp(16));

        // Header
        root.addView(text("Hotspot5GHZ", 28, C_TEXT, true));
        TextView sub = text("v1.0  •  5 GHz mobile hotspot for One UI 9", 13, C_MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = dp(16);
        sub.setLayoutParams(subLp);
        root.addView(sub);

        // Status card
        LinearLayout statusCard = card();
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(C_RED);
        statusDot.setBackground(dot);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(14), dp(14));
        dotLp.rightMargin = dp(10);
        statusDot.setLayoutParams(dotLp);
        statusRow.addView(statusDot);
        statusRow.addView(text("Shizuku", 16, C_TEXT, true));
        statusCard.addView(statusRow);
        statusView = text("Checking…", 13, C_MUTED, false);
        statusView.setPadding(dp(24), dp(6), 0, 0);
        statusCard.addView(statusView);
        root.addView(statusCard);

        // Primary action
        root.addView(primaryButton("⚡  Force 5 GHz",
                v -> runAsync(() -> { if (work != null) work.force5GHz(); })));

        // Secondary actions
        root.addView(buttonRow(
                secondaryButton("Grant Shizuku permission", v -> {
                    if (!shizukuRunning()) { toast("Shizuku is not running"); refreshStatus(); return; }
                    if (shizukuGranted()) {
                        toast("Already granted");
                    } else {
                        step("Shizuku.requestPermission", () -> { if (work != null) work.requestShizukuPermission(REQ_SHIZUKU); });
                    }
                }),
                secondaryButton("Diagnostics",
                        v -> runAsync(() -> { if (work != null) work.diagnostics(); }))));
        root.addView(buttonRow(
                secondaryButton("Back to 2.4 GHz",
                        v -> runAsync(() -> { if (work != null) work.backTo24(); })),
                secondaryButton("Copy log", v -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Hotspot5GFix log", logBuf.toString()));
                    toast("Log copied");
                })));

        // Help card
        LinearLayout helpCard = card();
        TextView helpTitle = text("HOW TO USE", 11, C_BLUE, true);
        helpCard.addView(helpTitle);
        TextView help = text(
                "1. Start Shizuku (Wireless debugging) and grant permission.\n"
                + "2. Tap \u201CForce 5 GHz\u201D. The hotspot restarts on the 5 GHz band "
                + "(channels 36\u201348 are tried automatically).\n"
                + "3. Connect your other device \u2014 it should now see the hotspot on 5 GHz.\n\n"
                + "Use \u201CBack to 2.4 GHz\u201D to restore the default band. "
                + "Your hotspot name and password are kept unchanged.", 13, C_MUTED, false);
        help.setLineSpacing(0, 1.25f);
        helpCard.addView(help);
        root.addView(helpCard);

        // Log card
        LinearLayout logCard = card();
        logCard.setBackground(rounded(C_CARD2, 16));
        LinearLayout.LayoutParams logCardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        logCard.setLayoutParams(logCardLp);
        TextView logTitle = text("LOG", 11, C_BLUE, true);
        logCard.addView(logTitle);
        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTextColor(0xFFC9D4E3);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setLineSpacing(0, 1.2f);
        ScrollView sv = new ScrollView(this);
        sv.addView(logView);
        logCard.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(logCard);

        setContentView(root);
    }

    public void toast(String s) {
        runOnUiThread(() -> {
            try { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
            catch (Throwable ignored) { }
        });
    }

    public synchronized void log(String s) {
        String line = ts.format(new Date()) + " " + s + "\n";
        logBuf.append(line);
        runOnUiThread(() -> {
            try {
                if (logView == null) return;
                logView.setText(logBuf.toString());
                if (logView.getParent() instanceof ScrollView)
                    ((ScrollView) logView.getParent()).fullScroll(android.view.View.FOCUS_DOWN);
            } catch (Throwable ignored) { }
        });
    }

    private void refreshStatus() {
        runOnUiThread(() -> {
          try {
            String s;
            if (!shizukuRunning()) {
                s = "Shizuku: NOT running. Open Shizuku and start it via wireless debugging "
                        + "(Developer options -> Wireless debugging -> Pair device with pairing code).";
            } else if (!shizukuGranted()) {
                s = "Shizuku: running, permission not granted yet.";
            } else {
                s = "Shizuku: connected (uid=" + (work != null ? work.shizukuUid() : -1) + "). Ready.";
            }
            if (statusView != null) statusView.setText(s);
            if (statusDot != null) {
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(!shizukuRunning() ? C_RED
                        : !shizukuGranted() ? C_AMBER : C_ACCENT);
                statusDot.setBackground(dot);
            }
          } catch (Throwable t) { log("refreshStatus failed: " + t); }
        });
    }

    private void requestRuntimePerms() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED)
            need.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED)
            need.add(android.Manifest.permission.NEARBY_WIFI_DEVICES);
        if (!need.isEmpty()) requestPermissions(need.toArray(new String[0]), REQ_PERMS);
    }

    // ---------- work dispatch ----------

    private interface Task { void run() throws Exception; }

    private void runAsync(Task t) {
        if (work == null) { toast("Engine failed to load — copy log"); return; }
        if (busy) { toast("Already running…"); return; }
        if (!shizukuRunning()) { toast("Shizuku is not running"); refreshStatus(); return; }
        if (!shizukuGranted()) {
            toast("Grant Shizuku permission first");
            step("Shizuku.requestPermission", () -> { if (work != null) work.requestShizukuPermission(REQ_SHIZUKU); });
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                t.run();
            } catch (Throwable e) {
                log("ERROR: " + e);
                for (StackTraceElement el : e.getStackTrace()) log("  at " + el);
            } finally {
                busy = false;
                refreshStatus();
            }
        }, "hotspot5g").start();
    }
}
