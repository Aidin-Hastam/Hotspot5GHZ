package com.aydin.hotspot5gfix;

import android.net.IIntResultListener;
import android.net.ITetheringConnector;
import android.net.TetheringManager;
import android.net.wifi.IWifiManager;
import android.net.wifi.SoftApConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ResultReceiver;
import android.util.SparseIntArray;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.Arrays;

import rikka.shizuku.Shizuku;
import rikka.shizuku.ShizukuBinderWrapper;
import rikka.shizuku.SystemServiceHelper;

/**
 * Talks to WifiService / TetheringService with shell identity through Shizuku,
 * the same route Delta uses. Own implementation; Delta (BSD-3) credited in README.
 */
final class Shell {
    static final String SHELL_PKG = "com.android.shell";
    static final int BAND_2 = SoftApConfiguration.BAND_2GHZ; // 1
    static final int BAND_5 = SoftApConfiguration.BAND_5GHZ; // 2

    interface Log { void log(String s); }

    private final Log log;
    private IWifiManager wifi;
    private ITetheringConnector tethering;

    Shell(Log log) { this.log = log; }

    void init() {
        wifi = IWifiManager.Stub.asInterface(
                new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("wifi")));
        tethering = ITetheringConnector.Stub.asInterface(
                new ShizukuBinderWrapper(SystemServiceHelper.getSystemService("tethering")));
        if (wifi == null || tethering == null) throw new IllegalStateException("system service null");
    }

    SoftApConfiguration getConfig() { return wifi.getSoftApConfiguration(); }

    int apState() {
        try { return wifi.getWifiApState(); } catch (Throwable t) { return -1; }
    }

    boolean validate(SoftApConfiguration c) {
        if (Build.VERSION.SDK_INT < 34) return true;
        try {
            boolean ok = wifi.validateSoftApConfiguration(c);
            log.log("validateSoftApConfiguration -> " + ok);
            return ok;
        } catch (Throwable t) {
            log.log("validate failed: " + t);
            return true; // don't block on validator quirks
        }
    }

    boolean setConfig(SoftApConfiguration c) {
        boolean ok = wifi.setSoftApConfiguration(c, SHELL_PKG);
        log.log("setSoftApConfiguration -> " + ok);
        return ok;
    }

    /**
     * Result listener WITHOUT subclassing IIntResultListener.Stub: on
     * Android 16 / One UI 9 the real Stub has no accessible no-arg
     * constructor (v1.4 log: NoSuchMethodError <init>()V), which killed
     * Shell construction. Instead: a dynamic proxy implementing
     * IIntResultListener whose asBinder() returns a plain Binder that
     * swallows the onResult transaction. The ITetheringConnector proxy
     * only calls receiver.asBinder() to marshal it, so this is enough.
     * Created lazily and guarded; falls back to null (we poll AP state).
     */
    private IIntResultListener resultListener;
    private boolean resultListenerTried;

    private IIntResultListener resultListener() {
        if (resultListenerTried) return resultListener;
        resultListenerTried = true;
        try {
            final android.os.Binder binder = new android.os.Binder() {
                @Override protected boolean onTransact(int code, android.os.Parcel data,
                        android.os.Parcel reply, int flags)
                        throws android.os.RemoteException {
                    if (code == android.os.IBinder.FIRST_CALL_TRANSACTION) {
                        data.enforceInterface("android.net.IIntResultListener");
                        log.log("tethering result code: " + data.readInt());
                        return true;
                    }
                    return super.onTransact(code, data, reply, flags);
                }
            };
            resultListener = (IIntResultListener) java.lang.reflect.Proxy.newProxyInstance(
                    IIntResultListener.class.getClassLoader(),
                    new Class<?>[]{IIntResultListener.class},
                    (proxy, method, args) -> {
                        switch (method.getName()) {
                            case "asBinder": return binder;
                            case "onResult":
                                log.log("tethering result code: " + args[0]);
                                return null;
                            case "toString": return "Hotspot5GFixResultListener";
                            case "hashCode": return System.identityHashCode(proxy);
                            case "equals": return proxy == args[0];
                            default: return null;
                        }
                    });
            log.log("result listener: proxy+Binder (no Stub subclass)");
        } catch (Throwable t) {
            log.log("result listener creation failed, passing null: " + t);
            resultListener = null;
        }
        return resultListener;
    }

    void startTethering() {
        TetheringManager.TetheringRequest req =
                new TetheringManager.TetheringRequest.Builder(
                        TetheringManager.TETHERING_WIFI).build();
        try {
            tethering.startTethering(req.getParcel(), SHELL_PKG, null, resultListener());
            return;
        } catch (NoSuchMethodError ignored) { }
        try {
            tethering.startTethering(req.getParcel(), SHELL_PKG, resultListener());
            return;
        } catch (NoSuchMethodError ignored) { }
        ResultReceiver rr = new ResultReceiver(new Handler(Looper.getMainLooper())) {
            @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                log.log("startTethering ResultReceiver: " + code);
            }
        };
        try {
            tethering.startTethering(TetheringManager.TETHERING_WIFI, rr, false, SHELL_PKG);
        } catch (NoSuchMethodError e) {
            tethering.startTethering(TetheringManager.TETHERING_WIFI, rr, false);
        }
    }

    void stopTethering() {
        try {
            tethering.stopTethering(TetheringManager.TETHERING_WIFI, SHELL_PKG, null, resultListener());
            return;
        } catch (NoSuchMethodError ignored) { }
        try {
            tethering.stopTethering(TetheringManager.TETHERING_WIFI, SHELL_PKG, resultListener());
            return;
        } catch (NoSuchMethodError ignored) { }
        tethering.stopTethering(TetheringManager.TETHERING_WIFI);
    }

    /** Run a command as shell via Shizuku; returns trimmed stdout ("" on failure). */
    String exec(String... cmd) {
        try {
            Method np = Shizuku.class.getDeclaredMethod("newProcess",
                    String[].class, String[].class, String.class);
            np.setAccessible(true);
            Process p = (Process) np.invoke(null, cmd, null, null);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            p.waitFor();
            return sb.toString().trim();
        } catch (Throwable t) {
            log.log("exec " + Arrays.toString(cmd) + " failed: " + t);
            return "";
        }
    }

    /** Dump AP-related system state as shell (callback/polling are broken on One UI 9). */
    String apDump() {
        return exec("sh", "-c",
            "cmd wifi get-country-code; "
            + "getprop ro.csc.sales_code; getprop ro.omc.sales_code; "
            + "getprop ro.build.PDA; getprop ro.csc.countryiso_code; "
            + "dumpsys wifi | grep -E 'Channels =|mAllowedAcs|Soft AP state|config_wifiSoftap5g|config_wifiSoftap2g|config_wifiBridged|mSoftApState|frequency=' | tail -30; "
            + "ip -o link show swlan0");
    }

    String getSecureFlag() {
        String v = exec("settings", "get", "secure", "wifi_ap_chip_support5g");
        return v.isEmpty() ? null : v;
    }

    void putSecureFlag(String value) { // null -> delete
        if (value == null) exec("settings", "delete", "secure", "wifi_ap_chip_support5g");
        else exec("settings", "put", "secure", "wifi_ap_chip_support5g", value);
    }

    // ---- SoftApConfiguration hidden accessors via reflection ----

    private static Object call(Object target, String name, Class<?>[] types, Object... args)
            throws Exception {
        Method m = target.getClass().getMethod(name, types);
        m.setAccessible(true);
        return m.invoke(target, args);
    }

    static String describe(SoftApConfiguration c) {
        if (c == null) return "config=null";
        StringBuilder sb = new StringBuilder();
        try {
            String ssid = Build.VERSION.SDK_INT >= 33 && c.getWifiSsid() != null
                    ? new String(c.getWifiSsid().getBytes()) : c.getSsid();
            sb.append("ssid=").append(ssid);
        } catch (Throwable t) { sb.append("ssid=?"); }
        sb.append(" security=").append(c.getSecurityType());
        sb.append(" hidden=").append(c.isHiddenSsid());
        try { sb.append(" band=").append(c.getBand()); } catch (Throwable ignored) { }
        try {
            int[] bands = (int[]) call(c, "getBands", new Class<?>[0]);
            sb.append(" bands=").append(Arrays.toString(bands));
        } catch (Throwable t) { sb.append(" bands=?(").append(t.getClass().getSimpleName()).append(')'); }
        try {
            SparseIntArray ch = (SparseIntArray) call(c, "getChannels", new Class<?>[0]);
            sb.append(" channels={");
            for (int i = 0; i < ch.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(bandName(ch.keyAt(i))).append(':').append(ch.valueAt(i));
            }
            sb.append('}');
        } catch (Throwable t) { sb.append(" channels=?"); }
        return sb.toString();
    }

    static String bandName(int band) {
        switch (band) {
            case 1: return "2.4G";
            case 2: return "5G";
            case 3: return "2.4+5G";
            case 4: return "6G";
            default: return "band" + band;
        }
    }

    /**
     * Build a config from the current one (keeps SSID/passphrase/security),
     * changing only band/bands/channels.
     * channel 0 = auto (no explicit channel).
     */
    SoftApConfiguration buildVariant(SoftApConfiguration base, int band, int[] bands, int channel)
            throws Exception {
        return buildVariant(base, band, bands, channel, false);
    }

    SoftApConfiguration buildVariant(SoftApConfiguration base, int band, int[] bands,
                                     int channel, boolean gaming) throws Exception {
        SoftApConfiguration.Builder b = new SoftApConfiguration.Builder(base);
        b.setBand(band);
        if (Build.VERSION.SDK_INT >= 31 && bands != null) {
            try { call(b, "setBands", new Class<?>[]{int[].class}, (Object) bands); }
            catch (Throwable t) { log.log("setBands failed: " + t); }
        }
        try { call(b, "setChannels", new Class<?>[]{SparseIntArray.class}, new SparseIntArray()); }
        catch (Throwable t) { log.log("setChannels(empty) failed: " + t); }
        // Samsung/IR: mAllowedAcsChannels5g is empty, so ACS has no 5GHz
        // channel to pick. Explicitly allow non-DFS 5GHz channels.
        try {
            call(b, "setAllowedAcsChannels", new Class<?>[]{int.class, int[].class},
                    BAND_5, new int[]{36, 40, 44, 48, 52, 56, 60, 64});
            log.log("setAllowedAcsChannels(5G, 36-64) ok");
        } catch (Throwable t) { log.log("setAllowedAcsChannels failed: " + t); }
        if (channel > 0) {
            call(b, "setChannel", new Class<?>[]{int.class, int.class}, channel, BAND_5);
        }
        if (gaming) applyGamingTweaks(b);
        return b.build();
    }

    /**
     * Gaming / Max Speed tweaks, all best-effort via reflection (hidden
     * Builder APIs vary by Android version / OEM): 80 MHz channel width
     * and no auto-shutdown while a client is connected.
     */
    private void applyGamingTweaks(SoftApConfiguration.Builder b) {
        // 80 MHz width: method name/value differ across releases.
        // ScanResult.CHANNEL_WIDTH_80MHZ = 3; some OEMs take MHz (80).
        String[][] widthAttempts = {
                {"setChannelWidth", "3"}, {"setChannelWidth", "80"},
                {"setMaxChannelBandwidth", "80"}, {"setMaxChannelBandwidth", "3"},
                {"setBandwidth", "80"}, {"setChannelBandwidth", "80"},
        };
        boolean widthOk = false;
        for (String[] a : widthAttempts) {
            try {
                call(b, a[0], new Class<?>[]{int.class}, Integer.parseInt(a[1]));
                log.log("gaming: " + a[0] + "(" + a[1] + ") ok (80 MHz requested)");
                widthOk = true;
                break;
            } catch (Throwable ignored) { }
        }
        if (!widthOk) log.log("gaming: no channel-width API accepted; keeping default width");

        boolean shutdownOk = false;
        try {
            call(b, "setAutoShutdownEnabled", new Class<?>[]{boolean.class}, false);
            log.log("gaming: setAutoShutdownEnabled(false) ok");
            shutdownOk = true;
        } catch (Throwable ignored) { }
        try {
            call(b, "setShutdownTimeoutMillis", new Class<?>[]{long.class}, 0L);
            log.log("gaming: setShutdownTimeoutMillis(0) ok");
            shutdownOk = true;
        } catch (Throwable ignored) { }
        if (!shutdownOk) log.log("gaming: auto-shutdown API unavailable; keeping default");
    }
}
