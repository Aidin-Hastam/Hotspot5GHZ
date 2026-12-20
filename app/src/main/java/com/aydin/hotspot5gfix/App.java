package com.aydin.hotspot5gfix;

import android.app.Application;
import android.content.Context;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Date;

/**
 * Earliest possible crash capture: ContentProviders (ShizukuProvider) init
 * after Application.onCreate but before any Activity, so the handler and
 * breadcrumbs must live here, not in MainActivity.
 */
public class App extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            // Preserve previous run's breadcrumbs for display, start fresh.
            File cur = new File(getFilesDir(), "breadcrumbs.txt");
            File prev = new File(getFilesDir(), "breadcrumbs_prev.txt");
            try { if (prev.exists()) prev.delete(); } catch (Throwable ignored) { }
            try { if (cur.exists()) cur.renameTo(prev); } catch (Throwable ignored) { }
        } catch (Throwable ignored) { }
        installCrashHandler();
        // v1.1: ShizukuProvider.onCreate otherwise calls Sui.isSui()/Sui.init()
        // before any UI exists — prime suspect for the instant crash. Disable
        // that auto-initialization here, before providers are created.
        try {
            rikka.shizuku.ShizukuProvider.disableAutomaticSuiInitialization();
            breadcrumb(this, "sui_auto_init_disabled");
        } catch (Throwable t) {
            breadcrumb(this, "sui_disable_failed: " + t);
        }
        try {
            org.lsposed.hiddenapibypass.HiddenApiBypass.setHiddenApiExemptions("L");
            breadcrumb(this, "hidden_api_exemptions_set");
        } catch (Throwable t) {
            breadcrumb(this, "hidden_api_exemptions_failed: " + t);
        }
        breadcrumb(this, "app_attachBaseContext");
    }

    @Override
    public void onCreate() {
        super.onCreate();
        breadcrumb(this, "app_onCreate (providers init next)");
    }

    private void installCrashHandler() {
        try {
            final Thread.UncaughtExceptionHandler prev =
                    Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, e) -> {
                try {
                    StringWriter sw = new StringWriter();
                    e.printStackTrace(new PrintWriter(sw));
                    try (FileWriter fw = new FileWriter(
                            new File(getFilesDir(), "crash.txt"), true)) {
                        fw.write(new Date() + " thread=" + thread.getName() + "\n" + sw + "\n");
                    }
                } catch (Throwable ignored) { }
                if (prev != null) prev.uncaughtException(thread, e);
            });
        } catch (Throwable ignored) { }
    }

    static void breadcrumb(Context ctx, String stage) {
        try (FileWriter fw = new FileWriter(
                new File(ctx.getFilesDir(), "breadcrumbs.txt"), true)) {
            fw.write(System.currentTimeMillis() + " " + stage + "\n");
        } catch (Throwable ignored) { }
    }
}
