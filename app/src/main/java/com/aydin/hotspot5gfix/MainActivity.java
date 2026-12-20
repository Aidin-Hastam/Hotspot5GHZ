/*
 * Hotspot5GHZ — MIT License, Copyright (c) 2026 Aidin-Hastam.
 * Original code. The frosted-glass rendering in this file was
 * written from scratch for this project.
 */
package com.aydin.hotspot5gfix;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.view.HapticFeedbackConstants;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.PathInterpolator;
import android.view.animation.Interpolator;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.widget.FrameLayout;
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
 * Hotspot5GHZ v1.1. MainActivity references only framework-public types
 * and zero Shizuku types;
 * all stub-typed hidden-API code lives in Engine, loaded reflectively
 * after the UI is up so it can never block startup.
 */
public class MainActivity extends Activity implements Work.Host {
    private static final int REQ_SHIZUKU = 1001;
    private static final int REQ_PERMS = 1002;

    private TextView statusView;
    private View statusDot;
    private TextView bandView;
    private View bandDot;
    private final Handler bandHandler = new Handler(Looper.getMainLooper());
    private volatile boolean bandCheckInFlight;
    private final Runnable bandPoll = new Runnable() {
        @Override public void run() {
            refreshBandStatus();
            pollTick++;
            if (pollTick % 2 == 0) refreshClients(); // ~every 6s
            bandHandler.postDelayed(this, 3000);
        }
    };
    private TextView clientsView;
    private Button segOff;
    private Button seg24;
    private Button seg5;
    private TextView heroBandView;
    private TextView heroSubView;
    private volatile String currentBand = "unknown"; // "5", "2", "off", "unknown"
    private volatile String currentChannel = "";
    private volatile int connectedCount = -1;
    private final java.util.List<Button> channelChips = new ArrayList<>();
    private final java.util.List<GlassDrawable> chipGlass = new ArrayList<>();
    private final java.util.Map<Button, ValueAnimator> chipAnims = new java.util.HashMap<>();
    /** iOS-like ease-out (FastOutSlowIn family): fast start, long gentle settle. */
    private static final Interpolator EASE =
            new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    /** Gentle spring: barely-there overshoot, no harsh bounce. */
    private static final Interpolator SOFT_SPRING = new OvershootInterpolator(0.7f);
    private int pollTick;
    private TextView logView;
    private final StringBuilder logBuf = new StringBuilder();
    private final SimpleDateFormat ts = new SimpleDateFormat("HH:mm:ss.SSS", Locale.US);

    private LinearLayout heroCard;
    private String displayedBand = "";
    private int indicatorColor = 0xFF30D158; // matches initial indicator background
    private float lastIndicatorTarget = -1f;
    private ValueAnimator indicatorColorAnim;
    private final java.util.Map<Button, ValueAnimator> segColorAnims =
            new java.util.HashMap<>();
    private ValueAnimator heroPulseAnim;
    private boolean entranceDone;
    private static boolean splashShown;
    private Work work;
    private AuroraView auroraView;
    private volatile boolean busy;
    private LinearLayout guideCard;
    private TextView guideSubView;
    private TextView monitorView;
    private Boolean prevShizukuReady;
    private Boolean guideTargetVisible;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000));
        App.breadcrumb(this, "activity_onCreate");
        try {
            buildUi();
        } catch (Throwable t) {
            // Last-resort static UI so the user always sees something.
            try {
                TextView tv = new TextView(this);
                tv.setText("Hotspot5GHZ v1.1\nUI build failed: " + t);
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
        log("Hotspot5GHZ v1.1 ready. Start Shizuku, grant permission, then tap Force 5 GHz.");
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
    protected void onResume() {
        super.onResume();
        if (auroraView != null) auroraView.start();
        bandHandler.removeCallbacks(bandPoll);
        bandHandler.post(bandPoll);
    }

    @Override
    protected void onPause() {
        if (auroraView != null) auroraView.stop();
        bandHandler.removeCallbacks(bandPoll);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (indicatorColorAnim != null) indicatorColorAnim.cancel();
        for (ValueAnimator a : segColorAnims.values()) a.cancel();
        if (heroPulseAnim != null) heroPulseAnim.cancel();
        if (guideCard != null) guideCard.animate().cancel();
        try { if (work != null) work.detachShizukuListeners(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    // ---------- UI ----------

    // ---------- UI (v1.0 redesign: dark, cards, no external resources) ----------

    private static final int C_BG = 0xFF000000;
    private static final int C_CARD = 0x2EFFFFFF;
    private static final int C_CARD2 = 0x1F000000;
    private static final int C_TEXT = 0xFFFFFFFF;
    private static final int C_MUTED = 0xFFA8B8D8;
    private static final int C_ACCENT = 0xFF30D158;
    private static final int C_BLUE = 0xFF64A8FF;
    private static final int C_RED = 0xFFFF453A;
    private static final int C_AMBER = 0xFFFF9F0A;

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
        g.setStroke(dp(1), 0xFF3A3A3C);
        return g;
    }


    /**
     * Frosted pane background, drawn from scratch: a translucent
     * vertical wash, an optional colour tint blended by its own
     * alpha, a soft diagonal light band, a pooled highlight along
     * the top, light gathering near the bottom edge, and a thin
     * edge line that is brightest at the upper-left corner.
     */
    private class GlassDrawable extends android.graphics.drawable.Drawable {
        private final float corner;
        private int tint;        // alpha doubles as blend amount; 0 = untinted
        private final int wash;  // faint colour wash for untinted panes

        GlassDrawable(float radiusDp, int tint) { this(radiusDp, tint, 0); }
        GlassDrawable(float radiusDp, int tint, int wash) {
            this.corner = dp(radiusDp);
            this.tint = tint;
            this.wash = wash;
        }

        void setGlassTint(int color) { tint = color; invalidateSelf(); }
        int getGlassTint() { return tint; }
        void setGlassTintRaw(int t) { tint = t; invalidateSelf(); }

        private int withAlpha(int rgb, float fraction) {
            int a = Math.round(255f * Math.max(0f, Math.min(1f, fraction)));
            return (a << 24) | (rgb & 0x00FFFFFF);
        }

        private int blendToward(int rgb, int target, float amount) {
            int r = Color.red(rgb)   + Math.round((Color.red(target)   - Color.red(rgb))   * amount);
            int g = Color.green(rgb) + Math.round((Color.green(target) - Color.green(rgb)) * amount);
            int b = Color.blue(rgb)  + Math.round((Color.blue(target)  - Color.blue(rgb))  * amount);
            return Color.rgb(r, g, b);
        }

        @Override public void draw(Canvas c) {
            RectF box = new RectF(getBounds());
            float r = Math.min(corner, Math.min(box.width(), box.height()) * 0.5f);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            // Base wash: brighter near the top, settling in the middle,
            // lifting again where light collects at the bottom.
            paint.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                    new int[]{0x38FFFFFF, 0x12FFFFFF, 0x0AFFFFFF, 0x20FFFFFF},
                    new float[]{0f, 0.30f, 0.72f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, paint);

            // Colour tint, faded in proportion to its alpha so animated
            // colour changes stay continuous.
            float tintAmount = Color.alpha(tint) / 255f;
            if (tintAmount > 0f) {
                int solid = tint | 0xFF000000;
                paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                        new int[]{withAlpha(blendToward(solid, 0xFFFFFF, 0.48f), 0.82f * tintAmount),
                                  withAlpha(solid, 0.68f * tintAmount),
                                  withAlpha(blendToward(solid, 0x000000, 0.30f), 0.82f * tintAmount)},
                        new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
                c.drawRoundRect(box, r, r, paint);
            }

            // Everything below is clipped to the rounded shape.
            c.save();
            android.graphics.Path shape = new android.graphics.Path();
            shape.addRoundRect(box, r, r, android.graphics.Path.Direction.CW);
            c.clipPath(shape);

            if (wash != 0) {
                paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                        new int[]{withAlpha(wash, 0.20f), withAlpha(wash, 0.03f),
                                  withAlpha(wash, 0.16f)},
                        new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(box, paint);
            }

            // A single soft band of light crossing the pane diagonally.
            float diag = box.width() + box.height();
            paint.setShader(new LinearGradient(box.left, box.top,
                    box.left + diag * 0.72f, box.top + diag * 0.72f,
                    new int[]{0x00FFFFFF, 0x10FFFFFF, 0x22FFFFFF, 0x00FFFFFF},
                    new float[]{0.10f, 0.34f, 0.46f, 0.66f}, Shader.TileMode.CLAMP));
            c.drawRect(box, paint);

            // Highlight pooled under the top edge.
            paint.setShader(new LinearGradient(0, box.top, 0, box.top + box.height() * 0.55f,
                    new int[]{0x2EFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
            c.drawRect(box, paint);

            // Light gathering along the bottom edge.
            int pool = tintAmount > 0f
                    ? withAlpha(tint, 0.36f * tintAmount)
                    : wash != 0 ? withAlpha(wash, 0.26f) : 0x2AFFFFFF;
            float poolH = Math.min(dp(26), box.height() * 0.4f);
            paint.setShader(new LinearGradient(0, box.bottom - poolH, 0, box.bottom,
                    new int[]{0x00000000, pool}, null, Shader.TileMode.CLAMP));
            c.drawRect(box.left, box.bottom - poolH, box.right, box.bottom, paint);
            c.restore();

            // Edge line: hairline, translucent, fading from the
            // upper-left toward the lower-right.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(Math.max(1f, dp(0.7f)));
            paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                    new int[]{0x8CFFFFFF, 0x42FFFFFF, 0x14FFFFFF, 0x2AFFFFFF},
                    new float[]{0f, 0.38f, 0.74f, 1f}, Shader.TileMode.CLAMP));
            float inset = paint.getStrokeWidth() * 0.5f;
            RectF edge = new RectF(box.left + inset, box.top + inset,
                    box.right - inset, box.bottom - inset);
            c.drawRoundRect(edge, Math.max(0f, r - inset), Math.max(0f, r - inset), paint);
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /**
     * Opening intro: a rounded glass shape grows from a small
     * capsule, a band of light crosses it, then it dissolves
     * while the main UI rises underneath. Driven by progress t.
     */
    private class SplashView extends View {
        float t = 0f;
        SplashView(Context ctx) { super(ctx); }

        private float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            float cx = w * 0.5f, cy = h * 0.5f;

            float fade = t < 0.10f ? t / 0.10f
                    : t > 0.80f ? clamp01(1f - (t - 0.80f) / 0.20f) : 1f;

            // Dim layer that lifts as the shape appears.
            paint.setColor(((int) (0xA6 * (1f - t * 0.8f)) << 24));
            c.drawRect(0, 0, w, h, paint);

            // Soft blue halo swelling behind the shape.
            float haloR = dp(110) + dp(170) * clamp01(t / 0.6f);
            paint.setShader(new RadialGradient(cx, cy, haloR,
                    new int[]{(int) (0x7A * fade) << 24 | 0x2E6BFF,
                              (int) (0x2B * fade) << 24 | 0x2E6BFF,
                              0x002E6BFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(cx, cy, haloR, paint);
            paint.setShader(null);

            // Capsule widening from a compact pill to a broad panel.
            float widen = clamp01((t - 0.06f) / 0.52f);
            float pillW = dp(132) + (Math.min(w * 0.84f, dp(352)) - dp(132)) * widen;
            float pillH = dp(132) + (dp(176) - dp(132)) * widen;
            float scale = 0.88f + 0.12f * clamp01(t / 0.42f)
                    + (t > 0.80f ? (t - 0.80f) * 0.45f : 0f);
            RectF box = new RectF(cx - pillW * scale / 2f, cy - pillH * scale / 2f,
                    cx + pillW * scale / 2f, cy + pillH * scale / 2f);
            float r = Math.min(box.width(), box.height()) * 0.5f;

            paint.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                    new int[]{(int) (0x38 * fade) << 24 | 0xFFFFFF,
                              (int) (0x12 * fade) << 24 | 0xFFFFFF,
                              (int) (0x20 * fade) << 24 | 0xFFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, paint);

            // Light band travelling across the shape.
            c.save();
            android.graphics.Path shape = new android.graphics.Path();
            shape.addRoundRect(box, r, r, android.graphics.Path.Direction.CW);
            c.clipPath(shape);
            float travel = (t - 0.16f) / 0.58f;
            if (travel > 0f && travel < 1f) {
                float bandX = box.left - box.width() * 0.35f + travel * box.width() * 1.7f;
                int peak = (int) (0x4D * fade * Math.sin(travel * Math.PI));
                paint.setShader(new LinearGradient(bandX - dp(64), box.top,
                        bandX + dp(64), box.bottom,
                        new int[]{0x00FFFFFF, peak << 24 | 0xFFFFFF, 0x00FFFFFF},
                        new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
                c.drawRect(box, paint);
            }
            c.restore();

            // Thin bright edge, strongest at the upper-left.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, dp(0.7f)));
            paint.setShader(new LinearGradient(box.left, box.top, box.right, box.bottom,
                    new int[]{(int) (0x8C * fade) << 24 | 0xFFFFFF,
                              (int) (0x2E * fade) << 24 | 0xFFFFFF,
                              (int) (0x14 * fade) << 24 | 0xFFFFFF},
                    new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP));
            float inset = paint.getStrokeWidth() * 0.5f;
            RectF edge = new RectF(box.left + inset, box.top + inset,
                    box.right - inset, box.bottom - inset);
            c.drawRoundRect(edge, Math.max(0f, r - inset), Math.max(0f, r - inset), paint);
        }
    }

    /**
     * Backdrop: near-black base with several large, soft blue
     * glows drifting on slow circular paths (whole cycles, so
     * the loop never jumps) under a gentle vignette.
     */
    private class AuroraView extends View {
        private float phase = 0f;
        private ValueAnimator anim;
        // centre x/y (fractions), radius (fraction of width),
        // colour, drift radius (fraction), cycles per loop, phase offset
        private final float[][] glows = {
            {0.10f, 0.04f, 0.82f, 0x2E6BFF, 0.07f, 1f, 0.0f},
            {0.92f, 0.16f, 0.78f, 0x1D55A8, 0.08f, 1f, 2.1f},
            {0.04f, 0.44f, 0.72f, 0x103E82, 0.07f, 2f, 4.0f},
            {0.96f, 0.60f, 0.70f, 0x3D8BFF, 0.07f, 1f, 1.2f},
            {0.16f, 0.88f, 0.76f, 0x1A4C8F, 0.08f, 2f, 5.3f},
            {0.84f, 0.98f, 0.84f, 0x5B9BFF, 0.07f, 1f, 3.4f},
        };
        AuroraView(Context ctx) { super(ctx); }
        void start() {
            if (anim != null) return;
            anim = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2));
            anim.setDuration(72000);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(a -> { phase = (float) a.getAnimatedValue(); invalidate(); });
            anim.start();
        }
        void stop() { if (anim != null) { anim.cancel(); anim = null; } }
        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setShader(new LinearGradient(0, 0, w * 0.6f, h,
                    new int[]{0xFF000000, 0xFF071631, 0xFF000000, 0xFF0B2148},
                    new float[]{0f, 0.36f, 0.70f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
            for (float[] g : glows) {
                double angle = phase * g[5] + g[6];
                float cx = (g[0] + g[4] * (float) Math.cos(angle)) * w;
                float cy = (g[1] + g[4] * 0.65f * (float) Math.sin(angle)) * h;
                float rad = g[2] * w;
                int rgb = (int) g[3];
                paint.setShader(new RadialGradient(cx, cy, rad,
                        new int[]{0x7A000000 | rgb, 0x38000000 | rgb, rgb},
                        new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(cx, cy, rad, paint);
            }
            paint.setShader(new RadialGradient(w * 0.5f, h * 0.5f,
                    Math.max(w, h) * 0.88f,
                    new int[]{0x00000000, 0x52000000},
                    new float[]{0.58f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, paint);
        }
    }

    private GlassDrawable glass(float radiusDp) { return new GlassDrawable(radiusDp, 0); }
    private GlassDrawable glass(float radiusDp, int hue) { return new GlassDrawable(radiusDp, 0, hue); }

    /** Brightening wash shown while a glass surface is pressed. */
    private class PressGlowDrawable extends android.graphics.drawable.Drawable {
        private final float corner;
        private int glowAlpha;
        PressGlowDrawable(float radiusDp) { this.corner = dp(radiusDp); }
        void setGlowAlpha(int a) { glowAlpha = a; invalidateSelf(); }
        int getGlowAlpha() { return glowAlpha; }
        @Override public void draw(Canvas c) {
            if (glowAlpha <= 0) return;
            RectF box = new RectF(getBounds());
            float r = Math.min(corner, Math.min(box.width(), box.height()) * 0.5f);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            // Light pooling from the upper area of the surface.
            float cx = box.centerX(), cy = box.top + box.height() * 0.30f;
            float rad = Math.max(box.width(), box.height()) * 0.75f;
            paint.setShader(new RadialGradient(cx, cy, rad,
                    new int[]{(glowAlpha << 24) | 0xFFFFFF,
                              ((glowAlpha / 3) << 24) | 0xFFFFFF,
                              0x00FFFFFF},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, r, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1f, dp(0.7f)));
            paint.setShader(null);
            paint.setColor((Math.min(120, glowAlpha) << 24) | 0xFFFFFF);
            float inset = paint.getStrokeWidth() * 0.5f;
            RectF edge = new RectF(box.left + inset, box.top + inset,
                    box.right - inset, box.bottom - inset);
            c.drawRoundRect(edge, Math.max(0f, r - inset), Math.max(0f, r - inset), paint);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /**
     * Springy glass press: shrink + brighten/glow + haptic tick
     * on touch down, overshoot bounce back on release. Returns false so
     * click / long-press handling is untouched.
     */
    private void pressFx(View v) { pressFx(v, 999); }

    private void pressFx(View v, float radiusDp) {
        v.setStateListAnimator(null);
        PressGlowDrawable glow = new PressGlowDrawable(radiusDp);
        v.setForeground(glow);
        final ValueAnimator[] glowAnim = new ValueAnimator[1];
        v.setOnTouchListener((view, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    view.animate().cancel();
                    view.animate().scaleX(0.96f).scaleY(0.96f)
                            .setDuration(180)
                            .setInterpolator(EASE)
                            .start();
                    if (glowAnim[0] != null) glowAnim[0].cancel();
                    glowAnim[0] = ValueAnimator.ofInt(glow.getGlowAlpha(), 90);
                    glowAnim[0].setDuration(200);
                    glowAnim[0].setInterpolator(EASE);
                    glowAnim[0].addUpdateListener(a ->
                            glow.setGlowAlpha((int) a.getAnimatedValue()));
                    glowAnim[0].start();
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f)
                            .setDuration(540)
                            .setInterpolator(SOFT_SPRING)
                            .start();
                    if (glowAnim[0] != null) glowAnim[0].cancel();
                    glowAnim[0] = ValueAnimator.ofInt(glow.getGlowAlpha(), 0);
                    glowAnim[0].setDuration(480);
                    glowAnim[0].setInterpolator(EASE);
                    glowAnim[0].addUpdateListener(a ->
                            glow.setGlowAlpha((int) a.getAnimatedValue()));
                    glowAnim[0].start();
                    break;
            }
            return false;
        });
    }

    /** Tinted liquid-glass pill (switch indicator / selected chip / primary). */
    private GlassDrawable glossy(int color, float radiusDp) {
        return new GlassDrawable(radiusDp, (color & 0x00FFFFFF) | 0xB3000000);
    }

    private StateListDrawable pressable(android.graphics.drawable.Drawable normal, android.graphics.drawable.Drawable pressed) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, pressed);
        d.addState(new int[]{}, normal);
        return d;
    }

    private TextView sectionTitle(String s) {
        TextView tv = text(s, 11, C_BLUE, true);
        tv.setLetterSpacing(0.14f);
        return tv;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(0x22FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        lp.setMargins(0, dp(10), 0, dp(10));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setShadowLayer(dp(2), 0, dp(1), 0x66000000);
        return tv;
    }

    private LinearLayout card() { return card(0); }

    private LinearLayout card(int hue) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(glass(28, hue));
        c.setElevation(dp(16));
        if (Build.VERSION.SDK_INT >= 28 && hue != 0) {
            c.setOutlineAmbientShadowColor(hue);
            c.setOutlineSpotShadowColor(hue);
        }
        c.setPadding(dp(20), dp(18), dp(20), dp(18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(16);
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
        b.setBackground(pressable(glossy(C_ACCENT, 999), glossy(0xFF248A3D, 999)));
        b.setElevation(dp(8));
        pressFx(b);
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
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setIncludeFontPadding(false);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackground(pressable(glass(999), glass(999)));
        pressFx(b);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, dp(54), 1f);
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

    private View segIndicator;
    private FrameLayout segContainer;

    private Button segmentButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(16);
        b.setAllCaps(false);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setElevation(dp(14));
        b.setStateListAnimator(null);
        pressFx(b);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, dp(62), 1f));
        return b;
    }

    /** Animate a segment label colour instead of snapping it. */
    private void animateSegColor(Button b, int target) {
        if (b == null || b.getCurrentTextColor() == target) return;
        ValueAnimator old = segColorAnims.remove(b);
        if (old != null) old.cancel();
        ValueAnimator a = ValueAnimator.ofObject(new ArgbEvaluator(),
                b.getCurrentTextColor(), target);
        a.setDuration(560);
        a.setInterpolator(EASE);
        a.addUpdateListener(an -> b.setTextColor((int) an.getAnimatedValue()));
        segColorAnims.put(b, a);
        a.start();
    }

    /** Morph the switch indicator tint (blue-grey <-> green). */
    private void animateIndicatorColor(int target) {
        if (segIndicator == null || indicatorColor == target) return;
        if (indicatorColorAnim != null) indicatorColorAnim.cancel();
        final int from = indicatorColor;
        indicatorColor = target;
        indicatorColorAnim = ValueAnimator.ofObject(new ArgbEvaluator(), from, target);
        indicatorColorAnim.setDuration(560);
        indicatorColorAnim.setInterpolator(EASE);
        indicatorColorAnim.addUpdateListener(an -> {
            if (segIndicator != null
                    && segIndicator.getBackground() instanceof GlassDrawable)
                ((GlassDrawable) segIndicator.getBackground())
                        .setGlassTint((int) an.getAnimatedValue());
        });
        indicatorColorAnim.start();
    }

    /** Soft glow pulse on the hero card when landing on 5 GHz. */
    private void pulseHero() {
        if (heroCard == null) return;
        if (heroPulseAnim != null) heroPulseAnim.cancel();
        heroPulseAnim = ValueAnimator.ofFloat(0f, 1f, 0f);
        heroPulseAnim.setDuration(800);
        heroPulseAnim.setInterpolator(EASE);
        heroPulseAnim.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            float scale = 1f + 0.012f * t;
            heroCard.setScaleX(scale);
            heroCard.setScaleY(scale);
            // elevation constant to avoid shadow snap
            if (heroBandView != null)
                heroBandView.setShadowLayer(dp(18 + 22 * t), 0, 0, 0xAA00E676);
        });
        heroPulseAnim.start();
    }

    /** Staggered fade+rise entrance for the page sections. */
    private void animateEntrance(LinearLayout root) {
        if (entranceDone) return;
        entranceDone = true;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            child.setAlpha(0f);
            child.setTranslationY(dp(18));
            child.animate().alpha(1f).translationY(0f)
                    .setStartDelay(30L + i * 45L)
                    .setDuration(600)
                    .setInterpolator(EASE)
                    .start();
        }
    }

    /** Reflect live band + busy state on hero card and segmented switch. */
    private void updateSwitch() {
        runOnUiThread(() -> {
            try {
                boolean is5 = currentBand.equals("5");
                boolean is24 = currentBand.equals("2");
                boolean isOff = currentBand.equals("off");
                if (heroBandView != null) {
                    String heroText = is5 ? "5 GHz" : is24 ? "2.4 GHz"
                            : currentBand.equals("off") ? "Hotspot off" : "—";
                    boolean bandChanged = !displayedBand.equals(currentBand);
                    if (bandChanged) {
                        displayedBand = currentBand;
                        // Crossfade + gentle scale pop for the new band.
                        heroBandView.animate().cancel();
                        heroBandView.setAlpha(0f);
                        heroBandView.setScaleX(0.97f);
                        heroBandView.setScaleY(0.97f);
                        heroBandView.setText(heroText);
                        heroBandView.animate().alpha(1f).scaleX(1f).scaleY(1f)
                                .setDuration(560)
                                .setInterpolator(EASE)
                                .start();
                    } else if (!heroText.equals(heroBandView.getText().toString())) {
                        heroBandView.setText(heroText);
                    }
                    heroBandView.setTextColor(is5 ? C_ACCENT : C_TEXT);
                    heroBandView.setShadowLayer(dp(is5 ? 18 : 3), 0, 0,
                            is5 ? 0xAA00E676 : 0x66000000);
                }
                if (heroSubView != null) {
                    String sub = busy ? "Switching band…"
                            : is5 || is24 ? "Channel " + currentChannel
                                    + (connectedCount >= 0
                                            ? "  •  " + connectedCount + " device"
                                                    + (connectedCount == 1 ? "" : "s") + " connected"
                                            : "")
                            : isOff ? "Tap 2.4 or 5 GHz to turn it back on"
                            : "Waiting for Shizuku…";
                    heroSubView.setText(sub);
                }
                if (segOff != null) {
                    animateSegColor(segOff, isOff ? 0xFF2B0A08 : C_TEXT);
                    segOff.setTypeface(isOff ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    segOff.setEnabled(!busy);
                    segOff.setAlpha(busy ? 0.55f : 1f);
                }
                if (seg5 != null) {
                    animateSegColor(seg5, is5 ? 0xFF021F0F : C_TEXT);
                    seg5.setTypeface(is5 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    seg5.setEnabled(!busy);
                    seg5.setAlpha(busy ? 0.55f : 1f);
                }
                if (seg24 != null) {
                    animateSegColor(seg24, is24 ? 0xFF1C1C1E : C_TEXT);
                    seg24.setTypeface(is24 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    seg24.setEnabled(!busy);
                    seg24.setAlpha(busy ? 0.55f : 1f);
                }
                if (segIndicator != null && segContainer != null) {
                    segContainer.post(() -> {
                        int w = segContainer.getWidth();
                        if (w <= 0) return;
                        int third = (w - dp(8)) / 3;
                        ViewGroup.LayoutParams lp = segIndicator.getLayoutParams();
                        if (lp.width != third) { lp.width = third; segIndicator.setLayoutParams(lp); }
                        int index = isOff ? 0 : is24 ? 1 : 2;
                        float target = dp(4) + index * third;
                        segIndicator.setVisibility(is5 || is24 || isOff
                                ? View.VISIBLE : View.INVISIBLE);
                        if (is5 || is24 || isOff) {
                            animateIndicatorColor(is5 ? C_ACCENT
                                    : is24 ? 0xFFD6E6FF : 0xFFE5534B);
                            if (Math.abs(target - lastIndicatorTarget) > 1f) {
                                lastIndicatorTarget = target;
                                segIndicator.animate().cancel();
                                segIndicator.animate().translationX(target)
                                        .setDuration(560)
                                        .setInterpolator(SOFT_SPRING)
                                        .withEndAction(() -> { if (is5) pulseHero(); })
                                        .start();
                            }
                        }
                    });
                }
                if (bandView != null) {
                    bandView.setText(is5 ? "Hotspot: 5 GHz (channel " + currentChannel + ")"
                            : is24 ? "Hotspot: 2.4 GHz (channel " + currentChannel + ")"
                            : currentBand.equals("off") ? "Hotspot: off" : "Hotspot: unknown");
                    bandView.setTextColor(is5 ? C_ACCENT : C_TEXT);
                }
                if (bandDot != null) {
                    GradientDrawable dot = new GradientDrawable();
                    dot.setShape(GradientDrawable.OVAL);
                    dot.setColor(is5 ? C_ACCENT : C_MUTED);
                    bandDot.setBackground(dot);
                }
            } catch (Throwable ignored) { }
        });
    }

    private void buildUi() {
        // ---- Vivid animated aurora backdrop (glass refracts it) ----
        FrameLayout frame = new FrameLayout(this);
        auroraView = new AuroraView(this);
        frame.addView(auroraView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        auroraView.start();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // Smooth height animation when collapsible cards expand/collapse.
        android.animation.LayoutTransition lt = new android.animation.LayoutTransition();
        lt.setDuration(520);
        lt.setInterpolator(android.animation.LayoutTransition.CHANGING, EASE);
        lt.setInterpolator(android.animation.LayoutTransition.APPEARING, EASE);
        lt.setInterpolator(android.animation.LayoutTransition.DISAPPEARING, EASE);
        root.setLayoutTransition(lt);
        root.setPadding(dp(18), dp(24), dp(18), dp(20));

        // Header with version pill
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Hotspot5GHZ", 36, C_TEXT, true);
        title.setShadowLayer(dp(14), 0, 0, 0x66FFFFFF);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        TextView pill = text("v1.1", 12, C_ACCENT, true);
        pill.setBackground(glass(999));
        pill.setPadding(dp(12), dp(5), dp(12), dp(5));
        header.addView(pill);
        root.addView(header);
        TextView sub = text("5 GHz mobile hotspot for One UI 9", 13, C_MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = dp(18);
        sub.setLayoutParams(subLp);
        root.addView(sub);

        // ---- Hero glass card: big band + segmented 2.4 | 5 switch ----
        LinearLayout hero = card(0xFF3D8BFF);
        heroCard = hero;
        hero.setPadding(dp(20), dp(14), dp(20), dp(14));
        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        bandDot = new View(this);
        GradientDrawable bandDotBg = new GradientDrawable();
        bandDotBg.setShape(GradientDrawable.OVAL);
        bandDotBg.setColor(C_MUTED);
        bandDot.setBackground(bandDotBg);
        LinearLayout.LayoutParams bandDotLp = new LinearLayout.LayoutParams(dp(12), dp(12));
        bandDotLp.rightMargin = dp(10);
        bandDot.setLayoutParams(bandDotLp);
        heroTop.addView(bandDot);
        bandView = text("Hotspot: unknown", 13, C_MUTED, true);
        bandView.setLetterSpacing(0.08f);
        heroTop.addView(bandView);
        hero.addView(heroTop);
        heroBandView = text("—", 58, C_TEXT, true);
        heroBandView.setPadding(0, dp(4), 0, 0);
        hero.addView(heroBandView);
        heroSubView = text("Waiting for Shizuku…", 13, C_MUTED, false);
        heroSubView.setPadding(0, 0, 0, dp(8));
        hero.addView(heroSubView);

        segContainer = new FrameLayout(this);
        segContainer.setBackground(glass(999, 0xFF3D8BFF));
        segContainer.setElevation(dp(10));
        segContainer.setPadding(dp(4), dp(4), dp(4), dp(4));
        segIndicator = new View(this);
        segIndicator.setBackground(glossy(C_ACCENT, 999));
        segIndicator.setElevation(dp(6));
        segIndicator.setVisibility(View.INVISIBLE);
        segIndicator.setLayoutParams(new FrameLayout.LayoutParams(dp(120), dp(62)));
        // Keep the indicator BELOW the labels: elevation decides z-order in
        // a FrameLayout, so a high indicator elevation covers the text.
        segIndicator.setElevation(dp(2));
        segContainer.addView(segIndicator);
        LinearLayout segRow = new LinearLayout(this);
        segRow.setOrientation(LinearLayout.HORIZONTAL);
        segRow.setElevation(dp(14));
        segOff = segmentButton("Off", v -> {
            if (currentBand.equals("off")) { toast("Hotspot is already off"); return; }
            runAsync(() -> { if (work != null) work.turnOff(); });
        });
        seg24 = segmentButton("2.4 GHz", v -> {
            if (currentBand.equals("2")) { toast("Already on 2.4 GHz"); return; }
            Prefs.setLastBand(this, "2");
            runAsync(() -> { if (work != null) work.backTo24(); });
        });
        seg5 = segmentButton("⚡ 5 GHz", v -> {
            if (currentBand.equals("5")) { toast("Already on 5 GHz"); return; }
            Prefs.setLastBand(this, "5");
            runAsync(() -> { if (work != null) work.force5GHz(Prefs.channel(this)); });
        });
        segRow.addView(segOff);
        segRow.addView(seg24);
        segRow.addView(seg5);
        segContainer.addView(segRow);
        hero.addView(segContainer);
        root.addView(hero);

        // Shizuku status (compact glass row)
        LinearLayout statusCard = card(0xFF2E6BFF);
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusDot = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(C_RED);
        statusDot.setBackground(dot);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(12), dp(12));
        dotLp.rightMargin = dp(10);
        statusDot.setLayoutParams(dotLp);
        statusRow.addView(statusDot);
        statusRow.addView(text("Shizuku", 15, C_TEXT, true));
        statusCard.addView(statusRow);
        statusView = text("Checking…", 13, C_MUTED, false);
        statusView.setPadding(dp(22), dp(5), 0, 0);
        statusCard.addView(statusView);
        monitorView = text("", 13, C_MUTED, false);
        monitorView.setPadding(dp(22), dp(6), 0, 0);
        monitorView.setLineSpacing(0, 1.35f);
        statusCard.addView(monitorView);
        root.addView(statusCard);

        // ---- Shizuku setup guide (glass card, only when needed) ----
        // Shown while Shizuku is not running or permission is not
        // granted; smoothly collapses away once connected + granted.
        // Visibility is driven from refreshStatus().
        guideCard = card(0xFF2E6BFF);
        guideCard.addView(sectionTitle("SHIZUKU SETUP GUIDE"));
        guideSubView = text("Shizuku is not ready yet \u2014 follow these steps:",
                13, C_MUTED, false);
        guideSubView.setPadding(0, dp(7), 0, dp(4));
        guideSubView.setLineSpacing(0, 1.3f);
        guideCard.addView(guideSubView);
        guideCard.addView(guideStep("1", "Install Shizuku-Next",
                "Recommended: it can start on boot and even without Wi-Fi. "
                + "If the official Shizuku is installed, uninstall it first "
                + "\u2014 the signing key differs.",
                "Get Shizuku-Next",
                v -> openUrl("https://github.com/rushiranpise/Shizuku-Next/releases")));
        guideCard.addView(guideStep("2", "Enable Developer options + Wireless debugging",
                "Settings \u2192 About phone \u2192 Software information: tap "
                + "\u201cBuild number\u201d 7 times. Then in Developer options, "
                + "turn on Wireless debugging.",
                "Open Wireless debugging",
                v -> openWirelessDebugging()));
        guideCard.addView(guideStep("3", "Start Shizuku",
                "Open Shizuku-Next and start it via Wireless debugging "
                + "(pair with the pairing code when asked).",
                "Open Shizuku",
                v -> openShizukuApp()));
        guideCard.addView(guideStep("4", "Grant permission",
                "Allow Hotspot5GHZ to use Shizuku, then flip the switch to 5 GHz.",
                "Grant permission",
                v -> requestGrant()));
        guideCard.setVisibility(View.GONE);
        root.addView(guideCard);

        // Channel selection
        LinearLayout channelCard = card(0xFF1B4F9C);
        channelCard.addView(sectionTitle("CHANNEL"));
        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        int[] chipValues = {0, 36, 40, 44, 48};
        String[] chipLabels = {"Auto", "36", "40", "44", "48"};
        for (int i = 0; i < chipValues.length; i++) {
            final int value = chipValues[i];
            Button chip = new Button(this);
            chip.setText(chipLabels[i]);
            chip.setTextSize(14);
            chip.setAllCaps(false);
            chip.setTag(value);
            chip.setStateListAnimator(null);
            chip.setElevation(dp(6));
            GlassDrawable cg = glass(999);
            chip.setBackground(cg);
            chipGlass.add(cg);
            pressFx(chip);
            chip.setOnClickListener(v -> {
                Prefs.setChannel(this, value);
                styleChips(true);
                log("Preferred channel: " + (value == 0 ? "Auto" : value));
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1f);
            lp.setMargins(dp(3), dp(10), dp(3), 0);
            chip.setLayoutParams(lp);
            channelChips.add(chip);
            chipRow.addView(chip);
        }
        channelCard.addView(chipRow);
        root.addView(channelCard);
        styleChips(false);


        // Connected devices
        LinearLayout clientsCard = card(0xFF2E6BFF);
        clientsCard.addView(sectionTitle("CONNECTED DEVICES"));
        clientsView = text("No devices connected", 13, C_MUTED, false);
        clientsView.setPadding(0, dp(7), 0, 0);
        clientsView.setLineSpacing(0, 1.35f);
        clientsCard.addView(clientsView);
        root.addView(clientsCard);

        // Actions
        root.addView(buttonRow(
                secondaryButton("Grant permission", v -> requestGrant()),
                secondaryButton("Diagnostics",
                        v -> runAsync(() -> { if (work != null) work.diagnostics(); }))));

        // Help (collapsible)
        LinearLayout helpCard = card(0xFF17457F);
        TextView helpTitle = sectionTitle("HOW TO USE  ▾");
        helpCard.addView(helpTitle);
        TextView help = text(
                "1. Start Shizuku and grant permission.\n"
                + "2. Flip the switch to 5 GHz. The hotspot restarts on the 5 GHz band "
                + "(channels 36\u201348 are tried automatically).\n"
                + "3. Connect your other device \u2014 it should now see the hotspot on 5 GHz.\n\n"
                + "Flip to Off to turn the hotspot fully off, and back to "
                + "2.4 or 5 GHz to turn it on again. "
                + "Your hotspot name and password are kept unchanged.\n\n"
                + "Tip: add the Quick Settings tile or home-screen widget for "
                + "one-tap 5 GHz.", 13, C_MUTED, false);
        help.setLineSpacing(0, 1.3f);
        help.setPadding(0, dp(8), 0, 0);
        help.setVisibility(View.GONE);
        helpCard.addView(help);
        pressFx(helpTitle, 14);
        helpTitle.setOnClickListener(v ->
                toggleCollapsible(help, helpTitle, "HOW TO USE", "▴", "▾"));
        root.addView(helpCard);

        // Log (collapsible, starts collapsed)
        LinearLayout logCard = card(0xFF5B9BFF);
        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView logTitle = sectionTitle("LOG  ▾");
        logTitle.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        logHeader.addView(logTitle);
        TextView copyBtn = text("Copy", 13, C_BLUE, true);
        copyBtn.setPadding(dp(12), dp(4), dp(4), dp(4));
        pressFx(copyBtn, 14);
        copyBtn.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("Hotspot5GHZ log", logBuf.toString()));
            toast("Log copied");
        });
        logHeader.addView(copyBtn);
        logCard.addView(logHeader);
        logView = new TextView(this);
        logView.setTextSize(11);
        logView.setTextColor(0xFFC7D8F5);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(true);
        logView.setLineSpacing(0, 1.2f);
        ScrollView sv = new ScrollView(this);
        sv.addView(logView);
        sv.setVisibility(View.GONE);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220));
        svLp.topMargin = dp(8);
        sv.setLayoutParams(svLp);
        logCard.addView(sv);
        pressFx(logTitle, 14);
        logTitle.setOnClickListener(v -> {
            boolean show = sv.getVisibility() != View.VISIBLE;
            toggleCollapsible(sv, logTitle, "LOG", "▴", "▾");
            if (show) sv.postDelayed(() -> sv.fullScroll(View.FOCUS_DOWN), 540);
        });
        root.addView(logCard);

        // About / Credits (collapsible)
        LinearLayout aboutCard = card(0xFF1B4F9C);
        TextView aboutTitle = sectionTitle("ABOUT  \u25be");
        aboutCard.addView(aboutTitle);
        LinearLayout aboutBody = new LinearLayout(this);
        aboutBody.setOrientation(LinearLayout.VERTICAL);
        aboutBody.setVisibility(View.GONE);
        TextView about = text(
                "Hotspot5GHZ v1.1 by Aidin-Hastam\n"
                + "Force the 5 GHz band on your Samsung mobile hotspot \u2014 no root required.\n\n"
                + "Source code:", 13, C_MUTED, false);
        about.setLineSpacing(0, 1.3f);
        about.setPadding(0, dp(8), 0, 0);
        aboutBody.addView(about);
        TextView srcLink = text("github.com/Aidin-Hastam/Hotspot5GHZ", 13, C_BLUE, true);
        srcLink.setPadding(0, dp(4), 0, dp(2));
        pressFx(srcLink, 14);
        srcLink.setOnClickListener(v -> {
            try {
                startActivity(new android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://github.com/Aidin-Hastam/Hotspot5GHZ")));
            } catch (Throwable t) { toast("No browser found"); }
        });
        aboutBody.addView(srcLink);
        TextView aboutNote = text(
                "\nCompletely vibe coded.\nLicensed under MIT.", 13, C_MUTED, false);
        aboutNote.setLineSpacing(0, 1.3f);
        aboutBody.addView(aboutNote);
        aboutCard.addView(aboutBody);
        pressFx(aboutTitle, 14);
        aboutTitle.setOnClickListener(v ->
                toggleCollapsible(aboutBody, aboutTitle, "ABOUT", "\u25b4", "\u25be"));
        root.addView(aboutCard);

        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.addView(root);
        frame.addView(page);

        // ---- Fullscreen edge-to-edge: backdrop behind transparent bars ----
        android.view.Window win = getWindow();
        win.addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        win.clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        win.setStatusBarColor(Color.TRANSPARENT);
        win.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            win.setStatusBarContrastEnforced(false);
            win.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            win.setDecorFitsSystemWindows(false);
        }
        // Light (white) status/navigation icons over the black backdrop.
        int sysUi = win.getDecorView().getSystemUiVisibility();
        sysUi |= View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        sysUi &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (Build.VERSION.SDK_INT >= 26) sysUi &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        win.getDecorView().setSystemUiVisibility(sysUi);
        // Pad content by system-bar insets so nothing hides under the bars,
        // while the backdrop itself extends full screen.
        final int baseTop = dp(24), baseBottom = dp(20);
        page.setOnApplyWindowInsetsListener((v, insets) -> {
            int top, bottom;
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars());
                top = bars.top; bottom = bars.bottom;
            } else {
                top = insets.getSystemWindowInsetTop();
                bottom = insets.getSystemWindowInsetBottom();
            }
            root.setPadding(dp(18), baseTop + top, dp(18), baseBottom + bottom);
            return insets;
        });
        // ---- App-opening intro: glass orb blooms, light sweep,
        // seamless dissolve into the UI (~1.1s, once per process) ----
        boolean showSplash = !splashShown;
        splashShown = true;
        if (showSplash) {
            FrameLayout splash = new FrameLayout(this);
            SplashView orb = new SplashView(this);
            splash.addView(orb, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout logo = new LinearLayout(this);
            logo.setOrientation(LinearLayout.VERTICAL);
            logo.setGravity(Gravity.CENTER);
            TextView bolt = text("\u26a1", 46, C_ACCENT, true);
            bolt.setGravity(Gravity.CENTER);
            bolt.setShadowLayer(dp(24), 0, 0, 0xAA30D158);
            logo.addView(bolt);
            TextView name = text("Hotspot5GHZ", 29, C_TEXT, true);
            name.setGravity(Gravity.CENTER);
            name.setShadowLayer(dp(16), 0, 0, 0x662E6BFF);
            logo.addView(name);
            TextView tag = text("5 GHz mobile hotspot", 13, C_MUTED, false);
            tag.setGravity(Gravity.CENTER);
            logo.addView(tag);
            FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.gravity = Gravity.CENTER;
            splash.addView(logo, llp);
            splash.setClickable(true);
            frame.addView(splash, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            logo.setAlpha(0f);
            final boolean[] entranceStarted = {false};
            ValueAnimator intro = ValueAnimator.ofFloat(0f, 1f);
            intro.setDuration(1150);
            intro.setInterpolator(EASE);
            intro.addUpdateListener(a -> {
                float t = (float) a.getAnimatedValue();
                orb.t = t;
                orb.invalidate();
                float textIn = Math.min(1f, Math.max(0f, (t - 0.22f) / 0.3f));
                float textOut = t > 0.78f ? Math.max(0f, 1f - (t - 0.78f) / 0.22f) : 1f;
                logo.setAlpha(textIn * textOut);
                float sc = 0.92f + 0.08f * textIn + (t > 0.78f ? (t - 0.78f) * 0.35f : 0f);
                logo.setScaleX(sc); logo.setScaleY(sc);
                logo.setTranslationY(dp(10) * (1f - textIn));
                if (t > 0.72f && !entranceStarted[0]) {
                    entranceStarted[0] = true;
                    animateEntrance(root);
                }
            });
            intro.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    frame.removeView(splash);
                }
            });
            intro.start();
        }
        setContentView(frame);
        frame.requestApplyInsets();
        if (!showSplash) animateEntrance(root);
        updateSwitch();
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

    // ---------- Shizuku setup guide ----------

    /** One numbered guide step: title, brief text, tappable action. */
    private LinearLayout guideStep(String num, String title, String body,
                                   String buttonLabel, View.OnClickListener action) {
        LinearLayout stepLayout = new LinearLayout(this);
        stepLayout.setOrientation(LinearLayout.VERTICAL);
        stepLayout.setPadding(0, dp(10), 0, 0);
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView badge = text(num, 13, 0xFF06280F, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(glossy(C_ACCENT, 999));
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
        head.addView(badge);
        TextView titleView = text(title, 15, C_TEXT, true);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleLp.leftMargin = dp(10);
        titleView.setLayoutParams(titleLp);
        head.addView(titleView);
        stepLayout.addView(head);
        TextView bodyView = text(body, 13, C_MUTED, false);
        bodyView.setLineSpacing(0, 1.3f);
        bodyView.setPadding(dp(36), dp(5), 0, dp(8));
        stepLayout.addView(bodyView);
        Button b = secondaryButton(buttonLabel, action);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(50));
        blp.setMargins(dp(36), 0, 0, dp(2));
        b.setLayoutParams(blp);
        stepLayout.addView(b);
        return stepLayout;
    }

    /**
     * Show the guide while Shizuku is not running or not granted;
     * collapse it smoothly once connected + granted. No-op when the
     * target state has not changed, so repeated status refreshes
     * never restart the animation.
     */
    private void updateGuideVisibility() {
        if (guideCard == null) return;
        boolean ready = shizukuRunning() && shizukuGranted();
        boolean show = !ready;
        if (guideSubView != null) {
            guideSubView.setText(!shizukuRunning()
                    ? "Shizuku is not running yet \u2014 follow these steps:"
                    : "Shizuku is running \u2014 just grant permission (step 4):");
        }
        if (guideTargetVisible != null && guideTargetVisible == show) return;
        guideTargetVisible = show;
        guideCard.animate().cancel();
        if (show) {
            guideCard.setVisibility(View.VISIBLE);
            guideCard.setAlpha(0f);
            guideCard.setTranslationY(dp(14));
            guideCard.setScaleX(0.985f);
            guideCard.setScaleY(0.985f);
            guideCard.animate().alpha(1f).translationY(0f)
                    .scaleX(1f).scaleY(1f)
                    .setDuration(560).setInterpolator(EASE).start();
        } else if (guideCard.getVisibility() == View.VISIBLE) {
            guideCard.animate().alpha(0f).translationY(-dp(10))
                    .scaleX(0.985f).scaleY(0.985f)
                    .setDuration(380).setInterpolator(EASE)
                    .withEndAction(() -> {
                        if (guideTargetVisible != null && !guideTargetVisible) {
                            guideCard.setVisibility(View.GONE);
                            guideCard.setAlpha(1f);
                            guideCard.setTranslationY(0f);
                            guideCard.setScaleX(1f);
                            guideCard.setScaleY(1f);
                        }
                    }).start();
        }
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) { toast("No browser found"); }
    }

    /** Wireless debugging settings, with graceful fallbacks. */
    private void openWirelessDebugging() {
        String[] actions = {
                "android.settings.WIRELESS_DEBUGGING_SETTINGS",
                Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                Settings.ACTION_SETTINGS,
        };
        for (String action : actions) {
            try {
                startActivity(new Intent(action));
                return;
            } catch (Throwable ignored) { }
        }
        toast("Could not open Settings");
    }

    private void openShizukuApp() {
        try {
            Intent launch = getPackageManager()
                    .getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (launch == null) {
                toast("Shizuku is not installed \u2014 install Shizuku-Next first (step 1)");
                return;
            }
            startActivity(launch);
        } catch (Throwable t) {
            toast("Could not open Shizuku");
        }
    }

    /** Existing Shizuku grant flow, shared by guide + Actions row. */
    private void requestGrant() {
        if (!shizukuRunning()) { toast("Shizuku is not running"); refreshStatus(); return; }
        if (shizukuGranted()) {
            toast("Already granted");
        } else {
            step("Shizuku.requestPermission",
                    () -> { if (work != null) work.requestShizukuPermission(REQ_SHIZUKU); });
        }
    }

    /** Connection + Shizuku monitor, refreshed on poll/status. */
    private void updateMonitor() {
        if (monitorView == null) return;
        boolean ready = shizukuRunning() && shizukuGranted();
        if (prevShizukuReady != null && prevShizukuReady && !ready) {
            log("Shizuku connection lost");
            toast("Shizuku disconnected");
        }
        prevShizukuReady = ready;
        String band = currentBand.equals("5") ? "5 GHz ch " + currentChannel
                : currentBand.equals("2") ? "2.4 GHz ch " + currentChannel
                : currentBand;
        monitorView.setText("Hotspot: " + band
                + "  \u00b7  Clients: " + (connectedCount < 0 ? "?" : connectedCount)
                + "\nShizuku: " + (ready ? "connected"
                        : shizukuRunning() ? "no permission" : "not running"));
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
            updateGuideVisibility();
            updateMonitor();
          } catch (Throwable t) { log("refreshStatus failed: " + t); }
        });
    }

    /** Poll the live hotspot band off the UI thread and update the card. */
    private void refreshBandStatus() {
        if (bandView == null || bandCheckInFlight) return;
        if (work == null || !shizukuRunning() || !shizukuGranted()) {
            currentBand = "unknown";
            updateSwitch();
            return;
        }
        bandCheckInFlight = true;
        new Thread(() -> {
            String result;
            try { result = work.hotspotBandStatus(); }
            catch (Throwable t) { result = "unknown"; }
            bandCheckInFlight = false;
            final String r = result == null ? "unknown" : result;
            // Keep notification + widget in sync with the live band.
            StatusNotifier.update(this, r);
            HotspotWidget.updateAll(this, r);
            String[] parts = r.split("\\|");
            if (parts.length == 3 && (parts[0].equals("5") || parts[0].equals("2"))) {
                currentBand = parts[0];
                currentChannel = parts[2];
                Prefs.setLastBand(this, parts[0]);
            } else {
                currentBand = r.equals("off") ? "off" : "unknown";
                currentChannel = "";
            }
            updateSwitch();
            runOnUiThread(this::updateMonitor);
        }, "band-status").start();
    }

    private void styleChips(boolean animate) {
        int selected = Prefs.channel(this);
        for (int i = 0; i < channelChips.size(); i++) {
            Button chip = channelChips.get(i);
            GlassDrawable bg = chipGlass.get(i);
            boolean on = chip.getTag() instanceof Integer
                    && (Integer) chip.getTag() == selected;
            chip.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            int targetText = on ? 0xFF06280F : C_TEXT;
            if (!animate) {
                bg.setGlassTintRaw(on ? (C_ACCENT & 0x00FFFFFF) | 0xB3000000 : 0);
                chip.setTextColor(targetText);
                chip.setScaleX(1f); chip.setScaleY(1f);
                continue;
            }
            // Tint morph: alpha fades clear <-> green continuously.
            // (Previously morph went via opaque blue then snapped to
            // clear at t=1 — the visible blue jump behind the chip.)
            int cur = bg.getGlassTint();
            int fromTint = Color.alpha(cur) == 0
                    ? (C_ACCENT & 0x00FFFFFF) : cur;
            int toTint = on ? ((C_ACCENT & 0x00FFFFFF) | 0xB3000000)
                    : (C_ACCENT & 0x00FFFFFF);
            ValueAnimator old = chipAnims.remove(chip);
            if (old != null) old.cancel();
            final int fromText = chip.getCurrentTextColor();
            // Buttery morph: tint + text + gentle scale + elevation all ride
            // one eased animator, starting from current values so rapid taps
            // blend instead of snapping. No pop/dip, no layout changes.
            final float fromScale = chip.getScaleX();
            final float toScale = on ? 1.05f : 1f;
            // Elevation stays constant: animating it snaps shadows.
            final float fromElev = chip.getElevation();
            final float toElev = fromElev;
            ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
            a.setDuration(560);
            a.setInterpolator(EASE);
            a.addUpdateListener(an -> {
                float t = (float) an.getAnimatedValue();
                int col = (int) new ArgbEvaluator().evaluate(t, fromTint, toTint);
                bg.setGlassTint(col);
                chip.setTextColor((int) new ArgbEvaluator().evaluate(
                        t, fromText, targetText));
                float sc = fromScale + (toScale - fromScale) * t;
                chip.setScaleX(sc); chip.setScaleY(sc);
                chip.setElevation(fromElev + (toElev - fromElev) * t);
            });
            chipAnims.put(chip, a);
            a.start();
        }
    }

    /** Smooth expand/collapse: layout height eases via LayoutTransition,
     *  body fades/slides with the same iOS-like curve. */
    private void toggleCollapsible(View body, TextView title,
                                   String label, String up, String down) {
        boolean show = body.getVisibility() != View.VISIBLE;
        title.setText(label + "  " + (show ? up : down));
        body.animate().cancel();
        if (show) {
            body.setVisibility(View.VISIBLE);
            body.setAlpha(0f);
            body.setTranslationY(-dp(8));
            body.animate().alpha(1f).translationY(0f)
                    .setDuration(520).setInterpolator(EASE).start();
        } else {
            body.animate().alpha(0f).translationY(-dp(8))
                    .setDuration(360).setInterpolator(EASE)
                    .withEndAction(() -> {
                        body.setVisibility(View.GONE);
                        body.setAlpha(1f);
                        body.setTranslationY(0f);
                    }).start();
        }
    }

    /** Connected devices card refresh (blocking shell work off-thread). */
    private void refreshClients() {
        if (clientsView == null || work == null
                || !shizukuRunning() || !shizukuGranted()) return;
        new Thread(() -> {
            String result;
            try { result = work.connectedClients(); }
            catch (Throwable t) { result = ""; }
            final String r = result == null ? "" : result;
            runOnUiThread(() -> {
                try {
                    if (r.isEmpty()) {
                        connectedCount = 0;
                        clientsView.setText("No devices connected");
                        updateSwitch();
                        return;
                    }
                    connectedCount = r.split("\n").length;
                    updateSwitch();
                    StringBuilder sb = new StringBuilder();
                    for (String line : r.split("\n")) {
                        String[] p = line.split("\\|", -1);
                        if (p.length < 4) continue;
                        if (sb.length() > 0) sb.append('\n');
                        sb.append("• ").append(p[0].isEmpty() ? "Device" : p[0]);
                        if (!p[1].isEmpty()) sb.append("  ").append(p[1]);
                        if (!p[3].isEmpty()) sb.append("  ·  ").append(p[3]);
                        if (!p[2].isEmpty()) sb.append("\n   ").append(p[2]);
                    }
                    clientsView.setText(sb.length() == 0
                            ? "No devices connected" : sb.toString());
                } catch (Throwable ignored) { }
            });
        }, "clients").start();
    }

    private void setBandUi(String label, int dotColor) {
        if (bandView != null) {
            bandView.setText(label);
            bandView.setTextColor(dotColor == C_ACCENT ? C_ACCENT : C_TEXT);
        }
        if (bandDot != null) {
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(dotColor);
            bandDot.setBackground(dot);
        }
    }

    private void requestRuntimePerms() {
        List<String> need = new ArrayList<>();
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED)
            need.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED)
            need.add(android.Manifest.permission.NEARBY_WIFI_DEVICES);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(android.Manifest.permission.POST_NOTIFICATIONS);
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
        updateSwitch();
        new Thread(() -> {
            try {
                t.run();
            } catch (Throwable e) {
                log("ERROR: " + e);
                for (StackTraceElement el : e.getStackTrace()) log("  at " + el);
            } finally {
                busy = false;
                updateSwitch();
                refreshStatus();
                refreshBandStatus();
                // AP may still be settling right after Force/Back.
                bandHandler.postDelayed(this::refreshBandStatus, 2500);
            }
        }, "hotspot5g").start();
    }
}
