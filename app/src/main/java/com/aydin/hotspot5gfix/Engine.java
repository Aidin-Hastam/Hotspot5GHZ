package com.aydin.hotspot5gfix;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.SoftApInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.telephony.TelephonyManager;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

/**
 * All stub-typed hidden-API code, loaded lazily by MainActivity after UI is up.
 */
public class Engine implements Work {
    private static final int AP_DISABLING = 10, AP_DISABLED = 11, AP_ENABLING = 12,
            AP_ENABLED = 13, AP_FAILED = 14;

    private final Host host;
    private Context ctx;
    private Shell shell;
    private volatile int apState = -1;
    private volatile int apFailure = -1;
    private final List<Integer> apFreqs = new CopyOnWriteArrayList<>();
    private String originalFlag;
    private boolean flagSaved;

    public Engine(Host host) { this.host = host; }

    public void init(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        shell = new Shell(host::log);
    }

    private void ensureShell() {
        if (shell == null) {
            host.log("shell was null (Engine.init not run or failed); creating now");
            shell = new Shell(host::log);
        }
        shell.init();
    }

    // ---------- Shizuku (behind Work boundary since v1.3) ----------

    private rikka.shizuku.Shizuku.OnRequestPermissionResultListener permListener;
    private rikka.shizuku.Shizuku.OnBinderReceivedListener binderListener;
    private rikka.shizuku.Shizuku.OnBinderDeadListener binderDeadListener;

    public boolean shizukuRunning() {
        try { return rikka.shizuku.Shizuku.pingBinder(); }
        catch (Throwable t) { host.log("Shizuku.pingBinder failed: " + t); return false; }
    }

    public boolean shizukuGranted() {
        try {
            return rikka.shizuku.Shizuku.checkSelfPermission()
                    == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            host.log("Shizuku.checkSelfPermission failed: " + t);
            return false;
        }
    }

    public int shizukuUid() {
        try { return rikka.shizuku.Shizuku.getUid(); }
        catch (Throwable t) { host.log("Shizuku.getUid failed: " + t); return -1; }
    }

    public void requestShizukuPermission(int requestCode) {
        try { rikka.shizuku.Shizuku.requestPermission(requestCode); }
        catch (Throwable t) { host.log("Shizuku.requestPermission failed: " + t); }
    }

    public void setShizukuListener(ShizukuListener listener) {
        permListener = (code, result) -> {
            try { listener.onPermissionResult(result == PackageManager.PERMISSION_GRANTED); }
            catch (Throwable t) { host.log("permission listener failed: " + t); }
        };
        binderListener = () -> {
            try { listener.onBinderChanged(); }
            catch (Throwable t) { host.log("binder listener failed: " + t); }
        };
        binderDeadListener = () -> {
            try { listener.onBinderChanged(); }
            catch (Throwable t) { host.log("binder-dead listener failed: " + t); }
        };
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(permListener);
        rikka.shizuku.Shizuku.addBinderReceivedListenerSticky(binderListener);
        rikka.shizuku.Shizuku.addBinderDeadListener(binderDeadListener);
    }

    public void detachShizukuListeners() {
        try {
            if (permListener != null)
                rikka.shizuku.Shizuku.removeRequestPermissionResultListener(permListener);
        } catch (Throwable ignored) { }
        try {
            if (binderListener != null)
                rikka.shizuku.Shizuku.removeBinderReceivedListener(binderListener);
        } catch (Throwable ignored) { }
        try {
            if (binderDeadListener != null)
                rikka.shizuku.Shizuku.removeBinderDeadListener(binderDeadListener);
        } catch (Throwable ignored) { }
    }

    public void registerCallback() {
        // v1.3: no HiddenApiBypass at all. Callback is optional; if
        // registration fails without hidden-API exemptions, log and
        // continue with shell polling.
        try {
            WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
            wm.registerSoftApCallback(Executors.newSingleThreadExecutor(),
                    new WifiManager.SoftApCallback() {
                        @Override public void onStateChanged(int state, int failureReason) {
                            try {
                                apState = state;
                                apFailure = failureReason;
                                if (state == AP_DISABLED
                                        || state == AP_FAILED) apFreqs.clear();
                                host.log("AP state=" + stateName(state) + " failureReason=" + failureReason);
                            } catch (Throwable t) { host.log("onStateChanged failed: " + t); }
                        }
                        @Override public void onInfoChanged(SoftApInfo info) {
                            try { addFreq(info); } catch (Throwable t) { host.log("onInfoChanged failed: " + t); }
                        }
                        @Override public void onInfoChanged(List<SoftApInfo> infos) {
                            try {
                                for (SoftApInfo i : infos) addFreq(i);
                            } catch (Throwable t) { host.log("onInfoChanged(list) failed: " + t); }
                        }
                    });
        } catch (Throwable t) {
            host.log("registerSoftApCallback failed: " + t);
        }
    }

    private void addFreq(SoftApInfo info) {
        // getFrequency/getBandwidth are hidden APIs: never let them kill the process.
        int f = -1, bw = -1;
        try { f = info.getFrequency(); } catch (Throwable t) { host.log("getFrequency failed: " + t); }
        try { bw = info.getBandwidth(); } catch (Throwable ignored) { }
        if (f > 0 && !apFreqs.contains(f)) apFreqs.add(f);
        host.log("AP info: freq=" + f + " MHz bandwidth=" + bw);
    }

    static String stateName(int s) {
        switch (s) {
            case AP_DISABLING: return "DISABLING";
            case AP_DISABLED: return "DISABLED";
            case AP_ENABLING: return "ENABLING";
            case AP_ENABLED: return "ENABLED";
            case AP_FAILED: return "FAILED";
            default: return "state" + s;
        }
    }

    // ---------- work ----------

    private static final class Variant {
        final String name; final int band; final int[] bands; final int channel;
        Variant(String n, int band, int[] bands, int ch) {
            name = n; this.band = band; this.bands = bands; channel = ch;
        }
    }

    public void force5GHz() throws Exception {
        ensureShell();
        host.log("=== Force 5 GHz ladder start ===");
        SoftApConfiguration base = shell.getConfig();
        host.log("current config: " + Shell.describe(base));

        if (!flagSaved) { originalFlag = shell.getSecureFlag(); flagSaved = true; }
        host.log("wifi_ap_chip_support5g before: " + originalFlag);
        shell.putSecureFlag("true");
        host.log("wifi_ap_chip_support5g now: " + shell.getSecureFlag());

        List<Variant> variants = Arrays.asList(
                new Variant("pure 5GHz ch36", Shell.BAND_5, new int[]{Shell.BAND_5}, 36),
                new Variant("pure 5GHz ch40", Shell.BAND_5, new int[]{Shell.BAND_5}, 40),
                new Variant("pure 5GHz ch44", Shell.BAND_5, new int[]{Shell.BAND_5}, 44),
                new Variant("pure 5GHz ch48", Shell.BAND_5, new int[]{Shell.BAND_5}, 48),
                new Variant("pure 5GHz auto channel", Shell.BAND_5, new int[]{Shell.BAND_5}, 0),
                new Variant("Delta bridged [2.4, 2.4|5]", Shell.BAND_2 | Shell.BAND_5,
                        new int[]{Shell.BAND_2, Shell.BAND_2 | Shell.BAND_5}, 0),
                new Variant("single band 2.4|5", Shell.BAND_2 | Shell.BAND_5,
                        new int[]{Shell.BAND_2 | Shell.BAND_5}, 0));

        for (Variant v : variants) {
            host.log("--- trying variant: " + v.name + " ---");
            if (tryVariant(base, v)) {
                host.log("SUCCESS with variant: " + v.name + " freqs=" + apFreqs);
                host.toast("5 GHz hotspot is ON (" + v.name + ")");
                return;
            }
            host.log("variant failed: " + v.name);
        }
        host.log("=== All variants failed. See the log above for details. ===");
        host.toast("All variants failed — see log");
    }

    /** @return true if AP ends up ENABLED broadcasting on a 5 GHz frequency. */
    private boolean tryVariant(SoftApConfiguration base, Variant v) {
        try {
            stopAndWait();
            SoftApConfiguration cfg = shell.buildVariant(base, v.band, v.bands, v.channel);
            host.log("built config: " + Shell.describe(cfg));
            shell.validate(cfg);
            if (!shell.setConfig(cfg)) {
                host.log("setSoftApConfiguration returned false (rejected)");
                return false;
            }
            Thread.sleep(500);
            SoftApConfiguration readBack = shell.getConfig();
            host.log("read-back config: " + Shell.describe(readBack));
            if (!describeHas5(readBack)) {
                host.log("NOTE: read-back has no 5GHz band — WifiService/Samsung stripped it. "
                        + "Still trying to start once.");
            }
            apFreqs.clear();
            apFailure = -1;
            shell.startTethering();
            Thread.sleep(6000);
            String dump = shell.apDump();
            host.log("--- AP dump after start ---\n" + dump + "\n--- end dump ---");
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("frequency=(5[0-9]{3})").matcher(dump);
            while (m.find()) {
                int f = Integer.parseInt(m.group(1));
                if (f >= 4900 && f <= 5900 && !apFreqs.contains(f)) apFreqs.add(f);
            }
            if (!apFreqs.isEmpty()) {
                host.log("5GHz frequency detected in dump: " + apFreqs);
                return true;
            }
            long deadline = System.currentTimeMillis() + 8000;
            long enabledSince = 0;
            boolean sawEnabling = false;
            while (System.currentTimeMillis() < deadline) {
                int st = apState;
                // Polling fallback: if SoftApCallback registration failed,
                // apState never updates; ask WifiService directly.
                int polled = shell.apState();
                if (polled != -1) st = polled;
                if (st == AP_ENABLING
                        || st == AP_ENABLED) sawEnabling = true;
                if (st == AP_ENABLED) {
                    if (enabledSince == 0) enabledSince = System.currentTimeMillis();
                    for (int f : apFreqs) if (f >= 4900) return true;
                    // No freq info (callback unavailable) but AP stayed up
                    // and read-back kept the 5GHz band -> accept, unverified.
                    if (apFreqs.isEmpty()
                            && System.currentTimeMillis() - enabledSince > 6000
                            && describeHas5(readBack)) {
                        host.log("AP enabled 6s+, no freq callback, read-back has 5GHz "
                                + "-> accepting (verify band on client device)");
                        return true;
                    }
                    // enabled but only 2.4 seen for a while -> this variant reverted
                    if (!apFreqs.isEmpty()
                            && System.currentTimeMillis() - enabledSince > 4000) {
                        host.log("AP enabled but only freqs=" + apFreqs + " (reverted to 2.4)");
                        return false;
                    }
                }
                if (st == AP_FAILED) {
                    host.log("AP FAILED, failureReason=" + apFailure);
                    return false;
                }
                if (sawEnabling && st == AP_DISABLED) {
                    host.log("AP turned itself OFF after start (the One UI 9 symptom)");
                    return false;
                }
                Thread.sleep(250);
            }
            host.log("timeout waiting for AP; state=" + stateName(apState) + " freqs=" + apFreqs);
            for (int f : apFreqs) if (f >= 4900) return true;
            return false;
        } catch (Throwable t) {
            host.log("variant exception: " + t);
            return false;
        }
    }

    private boolean describeHas5(SoftApConfiguration c) {
        String d = Shell.describe(c);
        return d.contains("band=2") || d.contains("band=3")
                || d.contains("bands=[2") || d.contains(", 2") || d.contains(", 3");
    }

    private void stopAndWait() throws Exception {
        // apState() polling is unreliable on One UI 9 (returns -1), and
        // startTethering on an already-active hotspot returns
        // TETHER_ERROR_DUPLICATE_REQUEST (18). Always stop first.
        host.log("stopping hotspot first (unconditional)");
        try { shell.stopTethering(); } catch (Throwable t) {
            host.log("stopTethering failed: " + t);
        }
        Thread.sleep(2500); // let Samsung tethering fully settle
    }

    public void backTo24() throws Exception {
        ensureShell();
        host.log("=== Back to 2.4 GHz ===");
        stopAndWait();
        SoftApConfiguration base = shell.getConfig();
        SoftApConfiguration cfg = shell.buildVariant(base, Shell.BAND_2,
                new int[]{Shell.BAND_2}, 0);
        shell.setConfig(cfg);
        host.log("config now: " + Shell.describe(shell.getConfig()));
        if (flagSaved) {
            shell.putSecureFlag(originalFlag);
            host.log("wifi_ap_chip_support5g restored to: " + shell.getSecureFlag());
        }
        shell.startTethering();
        host.log("hotspot restart requested on 2.4 GHz");
    }

    public void diagnostics() {
        ensureShell();
        host.log("=== Diagnostics ===");
        host.log("device=" + Build.MANUFACTURER + " " + Build.MODEL
                + " android=" + Build.VERSION.RELEASE + " sdk=" + Build.VERSION.SDK_INT);
        host.log("fingerprint=" + Build.FINGERPRINT);
        WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
        host.log("is5GHzBandSupported=" + wm.is5GHzBandSupported()
                + " is6GHzBandSupported=" + wm.is6GHzBandSupported());
        if (Build.VERSION.SDK_INT >= 31) {
            try { host.log("isBridgedApConcurrencySupported=" + wm.isBridgedApConcurrencySupported()); }
            catch (Throwable t) { host.log("isBridgedApConcurrencySupported failed: " + t); }
        }
        try {
            Object cc = WifiManager.class.getMethod("getCountryCode").invoke(wm);
            host.log("wifi country code=" + cc);
        } catch (Throwable t) { host.log("getCountryCode failed: " + t); }
        TelephonyManager tm = (TelephonyManager) ctx.getSystemService(Context.TELEPHONY_SERVICE);
        host.log("simCountryIso=" + tm.getSimCountryIso()
                + " networkCountryIso=" + tm.getNetworkCountryIso());
        host.log("wifi_ap_chip_support5g=" + shell.getSecureFlag());
        host.log("AP state=" + stateName(shell.apState()) + " freqs=" + apFreqs);
        host.log("current config: " + Shell.describe(shell.getConfig()));
        host.log("--- AP dump ---\n" + shell.apDump() + "\n--- end dump ---");
        host.log("=== Diagnostics end ===");
    }
}
