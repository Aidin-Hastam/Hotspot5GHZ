package com.aydin.hotspot5gfix;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.os.Looper;
import android.service.quicksettings.TileService;
import android.util.Log;
import android.widget.Toast;

/**
 * Background entry points for the QS tile, home-screen widget and the
 * status notification. Engine is loaded reflectively (same as in
 * MainActivity) so stub/Shizuku types never block these components.
 */
final class Actions {
    private static final String TAG = "Hotspot5GHZ";
    private static volatile boolean busy;

    private Actions() { }

    interface Done { void run(); }

    private static Work.Host host(Context ctx) {
        Context app = ctx.getApplicationContext();
        return new Work.Host() {
            @Override public void log(String s) { Log.i(TAG, s); }
            @Override public void toast(String s) {
                new Handler(Looper.getMainLooper()).post(() -> {
                    try { Toast.makeText(app, s, Toast.LENGTH_SHORT).show(); }
                    catch (Throwable ignored) { }
                });
            }
        };
    }

    private static Work engine(Context ctx) throws Exception {
        Class<?> cls = Class.forName("com.aydin.hotspot5gfix.Engine");
        Work w = (Work) cls.getConstructor(Work.Host.class).newInstance(host(ctx));
        w.init(ctx);
        return w;
    }

    static boolean isBusy() { return busy; }

    /** Blocking status query; call off the UI thread. "unknown" on failure. */
    static String status(Context ctx) {
        try {
            Work w = engine(ctx);
            if (!w.shizukuRunning() || !w.shizukuGranted()) return "unknown";
            String s = w.hotspotBandStatus();
            return s == null ? "unknown" : s;
        } catch (Throwable t) {
            Log.w(TAG, "status failed: " + t);
            return "unknown";
        }
    }

    static void forceAsync(Context ctx, boolean gaming, Done done) {
        runAsync(ctx, w -> {
            if (gaming) w.gamingMode();
            else w.force5GHz(Prefs.channel(ctx));
        }, done);
    }

    static void backAsync(Context ctx, Done done) {
        runAsync(ctx, Work::backTo24, done);
    }

    static void offAsync(Context ctx, Done done) {
        runAsync(ctx, Work::turnOff, done);
    }

    /** Widget toggle: on (any band) -> off; off/unknown -> last band on. */
    static void toggleAsync(Context ctx, Done done) {
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            String s = status(app);
            if (s.startsWith("5|") || s.startsWith("2|")) {
                offAsync(app, done);
            } else if ("2".equals(Prefs.lastBand(app))) {
                backAsync(app, done);
            } else {
                forceAsync(app, false, done);
            }
        }, "hotspot5g-toggle").start();
    }

    private interface Job { void run(Work w) throws Exception; }

    private static void runAsync(Context ctx, Job job, Done done) {
        Context app = ctx.getApplicationContext();
        if (busy) {
            host(app).toast("Already running…");
            if (done != null) done.run();
            return;
        }
        busy = true;
        new Thread(() -> {
            try {
                Work w = engine(app);
                if (!w.shizukuRunning()) {
                    host(app).toast("Shizuku is not running");
                } else if (!w.shizukuGranted()) {
                    host(app).toast("Open Hotspot5GHZ and grant Shizuku permission");
                } else {
                    job.run(w);
                }
            } catch (Throwable t) {
                Log.w(TAG, "action failed: " + t);
                host(app).toast("Failed: " + t.getMessage());
            } finally {
                busy = false;
                refreshSurfaces(app);
                if (done != null) done.run();
            }
        }, "hotspot5g-action").start();
    }

    /** Push current band state to widget, QS tile and notification. */
    static void refreshSurfaces(Context ctx) {
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            String s = status(app);
            HotspotWidget.updateAll(app, s);
            StatusNotifier.update(app, s);
            try {
                TileService.requestListeningState(app,
                        new ComponentName(app, HotspotTileService.class));
            } catch (Throwable ignored) { }
        }, "hotspot5g-refresh").start();
    }
}
