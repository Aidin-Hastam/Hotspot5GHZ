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

    // ---------- Shizuku (behind Work boundary since v1.1) ----------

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
        // v1.1: no HiddenApiBypass at all. Callback is optional; if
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
        forceInternal(0, false);
    }

    public void force5GHz(int preferredChannel) throws Exception {
        forceInternal(preferredChannel, false);
    }

    public void gamingMode() throws Exception {
        ensureShell();
        host.log("=== Gaming / Max Speed mode ===");
        int best = emptiestChannel();
        host.log("gaming: emptiest non-DFS channel = " + best);
        forceInternal(best, true);
    }

    private void forceInternal(int preferredChannel, boolean gaming) throws Exception {
        if (!forceLadder(preferredChannel, gaming))
            host.toast("5 GHz failed \u2014 previous settings restored");
    }

    private boolean forceLadder(int preferredChannel, boolean gaming) throws Exception {
        ensureShell();
        host.log("=== Force 5 GHz ladder start"
                + (gaming ? " (gaming)" : "")
                + (preferredChannel > 0 ? " preferred ch" + preferredChannel : "")
                + " ===");
        SoftApConfiguration base = shell.getConfig();
        host.log("current config: " + Shell.describe(base));

        if (!flagSaved) { originalFlag = shell.getSecureFlag(); flagSaved = true; }
        host.log("wifi_ap_chip_support5g before: " + originalFlag);
        shell.putSecureFlag("true");
        host.log("wifi_ap_chip_support5g now: " + shell.getSecureFlag());

        // Manual/gaming channel first, then the proven ladder.
        java.util.List<Variant> variants = new java.util.ArrayList<>();
        int[] ladder = {36, 40, 44, 48};
        if (preferredChannel > 0) {
            variants.add(new Variant("pure 5GHz ch" + preferredChannel
                    + (gaming ? " (gaming)" : ""),
                    Shell.BAND_5, new int[]{Shell.BAND_5}, preferredChannel));
        }
        for (int ch : ladder) {
            if (ch == preferredChannel) continue;
            variants.add(new Variant("pure 5GHz ch" + ch,
                    Shell.BAND_5, new int[]{Shell.BAND_5}, ch));
        }
        variants.add(new Variant("pure 5GHz auto channel",
                Shell.BAND_5, new int[]{Shell.BAND_5}, 0));
        variants.add(new Variant("Delta bridged [2.4, 2.4|5]", Shell.BAND_2 | Shell.BAND_5,
                new int[]{Shell.BAND_2, Shell.BAND_2 | Shell.BAND_5}, 0));
        variants.add(new Variant("single band 2.4|5", Shell.BAND_2 | Shell.BAND_5,
                new int[]{Shell.BAND_2 | Shell.BAND_5}, 0));

        for (Variant v : variants) {
            host.log("--- trying variant: " + v.name + " ---");
            if (tryVariant(base, v, gaming)) {
                host.log("SUCCESS with variant: " + v.name + " freqs=" + apFreqs);
                host.toast("5 GHz hotspot is ON (" + v.name + ")");
                return true;
            }
            host.log("variant failed: " + v.name);
        }
        host.log("=== All variants failed. Restoring previous config. ===");
        try {
            stopAndWait();
            if (base != null) shell.setConfig(base);
            if (flagSaved) shell.putSecureFlag(originalFlag);
            host.log("previous config restored: " + Shell.describe(shell.getConfig()));
        } catch (Throwable t) { host.log("restore previous failed: " + t); }
        return false;
    }



    /** @return true if AP ends up ENABLED broadcasting on a 5 GHz frequency. */
    private boolean tryVariant(SoftApConfiguration base, Variant v, boolean gaming) {
        try {
            stopAndWait();
            SoftApConfiguration cfg = shell.buildVariant(base, v.band, v.bands, v.channel, gaming);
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

    /** Turn the hotspot fully off; band/channel config is kept. */
    public void turnOff() throws Exception {
        ensureShell();
        host.log("=== Turn hotspot OFF ===");
        stopAndWait();
        host.log("hotspot off (config kept: "
                + Shell.describe(shell.getConfig()) + ")");
        host.toast("Hotspot turned off");
    }

    /**
     * Live band detection for the status card (v1.1). Same shell-dump
     * route as tryVariant: SoftApCallback/getWifiApState are unreliable
     * on One UI 9, but dumpsys wifi reports the AP frequency and
     * swlan0 link state tells whether the AP interface is up.
     */
    public String hotspotBandStatus() {
        try {
            ensureShell();
            // Primary signal: the LAST SoftAp event in dumpsys wifi.
            // Event history lines look like:
            //   event_type=0,time_stamp_millis=...,channel_frequency=5180,...
            // type 0 + freq>0 = AP started on that frequency;
            // type 1 + freq 0 = AP stopped. History contains old
            // sessions, so only the final event line counts.
            // (swlan0 link-state parsing proved unreliable on the
            // A56: card showed "off" while AP was up on 5180.)
            String dump = shell.exec("sh", "-c",
                    "dumpsys wifi | grep -E 'event_type=[0-9]+,.*channel_frequency=' | tail -5");
            if (dump != null && !dump.isEmpty()) {
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("event_type=(\\d+),.*channel_frequency=(\\d+)")
                        .matcher(dump);
                int lastType = -1, lastFreq = -1;
                while (m.find()) {
                    lastType = Integer.parseInt(m.group(1));
                    lastFreq = Integer.parseInt(m.group(2));
                }
                if (lastType == 0 && lastFreq >= 4900 && lastFreq <= 5900)
                    return "5|" + lastFreq + "|" + channel5(lastFreq);
                if (lastType == 0 && lastFreq >= 2400 && lastFreq <= 2500)
                    return "2|" + lastFreq + "|" + channel24(lastFreq);
                if (lastType == 1 || lastFreq == 0) return "off";
                if (lastType != -1) return "unknown";
            }
            // Fallback (no SoftAp events in dump): frequency lines +
            // soft-AP state, without letting swlan0 veto a verdict.
            String fb = shell.exec("sh", "-c",
                    "dumpsys wifi | grep -E 'frequency=|Wifi Soft AP state' | tail -10; "
                    + "ip -o link show swlan0");
            if (fb == null || fb.isEmpty()) return "unknown";
            boolean apUp = fb.contains("Wifi Soft AP state is: true")
                    || (fb.contains("swlan0")
                        && (fb.contains("state UP") || fb.contains(",UP")));
            java.util.regex.Matcher m5 = java.util.regex.Pattern
                    .compile("(?<!channel_)frequency=(5[0-9]{3})").matcher(fb);
            Integer f5 = null;
            while (m5.find()) {
                int f = Integer.parseInt(m5.group(1));
                if (f >= 4900 && f <= 5900) f5 = f;
            }
            java.util.regex.Matcher m2 = java.util.regex.Pattern
                    .compile("(?<!channel_)frequency=(24[0-9]{2})").matcher(fb);
            Integer f2 = null;
            while (m2.find()) {
                int f = Integer.parseInt(m2.group(1));
                if (f >= 2400 && f <= 2500) f2 = f;
            }
            if (apUp && f5 != null) return "5|" + f5 + "|" + channel5(f5);
            if (apUp && f2 != null) return "2|" + f2 + "|" + channel24(f2);
            if (!apUp) return "off";
            return "unknown";
        } catch (Throwable t) {
            return "unknown";
        }
    }

    private static int channel5(int freqMHz) {
        return (freqMHz - 5000) / 5;
    }

    private static int channel24(int freqMHz) {
        if (freqMHz == 2484) return 14;
        return (freqMHz - 2407) / 5;
    }

    // ---------- v1.2: clients / scan / ping ----------

    /**
     * Connected clients from the neighbor table + ARP + station dump
     * (all via Shizuku shell). Hostnames come from DHCP lease dumps
     * when present. Every source is best-effort.
     */
    public String connectedClients() {
        try {
            ensureShell();
            java.util.Map<String, String[]> byMac = new java.util.LinkedHashMap<>();
            // ip neigh: "192.168.43.10 dev swlan0 lladdr aa:bb:.. REACHABLE"
            String neigh = shell.exec("sh", "-c",
                    "ip neigh show 2>/dev/null; cat /proc/net/arp 2>/dev/null");
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                    "(\\d+\\.\\d+\\.\\d+\\.\\d+)\\s+dev\\s+(\\S+)\\s+lladdr\\s+"
                    + "([0-9a-fA-F:]{17})\\s+(\\S+)").matcher(neigh);
            while (m.find()) {
                String state = m.group(4);
                if ("FAILED".equals(state) || "INCOMPLETE".equals(state)) continue;
                String mac = m.group(3).toLowerCase(java.util.Locale.US);
                byMac.put(mac, new String[]{"", m.group(1), mac, ""});
            }
            // ARP fallback: "192.168.43.10 0x1 0x2 aa:bb:.. * swlan0"
            m = java.util.regex.Pattern.compile(
                    "(\\d+\\.\\d+\\.\\d+\\.\\d+)\\s+0x\\w+\\s+0x\\w+\\s+"
                    + "([0-9a-fA-F:]{17})").matcher(neigh);
            while (m.find()) {
                String mac = m.group(2).toLowerCase(java.util.Locale.US);
                if (!mac.equals("00:00:00:00:00:00") && !byMac.containsKey(mac))
                    byMac.put(mac, new String[]{"", m.group(1), mac, ""});
            }
            if (byMac.isEmpty()) return "";

            // Hostnames from DHCP/tethering dumps (best-effort).
            String leases = shell.exec("sh", "-c",
                    "dumpsys tethering 2>/dev/null | grep -iE 'hostname|dhcp|lease' | head -40; "
                    + "dumpsys wifi 2>/dev/null | grep -iE 'client.*mac|mac.*client' | head -20");
            for (String[] c : byMac.values()) {
                java.util.regex.Matcher hm = java.util.regex.Pattern.compile(
                        "(?i)" + java.util.regex.Pattern.quote(c[2])
                        + "[^\\n]{0,60}?hostname[=:\\s]+([A-Za-z0-9._-]+)").matcher(leases);
                if (hm.find()) c[0] = hm.group(1);
            }
            // Link speed from station dump (interface name varies).
            String stations = shell.exec("sh", "-c",
                    "for i in swlan0 wlan0 ap0 wlan1; do iw dev $i station dump 2>/dev/null; done");
            java.util.regex.Matcher sm = java.util.regex.Pattern.compile(
                    "Station\\s+([0-9a-fA-F:]{17})[\\s\\S]*?tx bitrate:\\s*([0-9.]+\\s*MBit/s)")
                    .matcher(stations);
            while (sm.find()) {
                String[] c = byMac.get(sm.group(1).toLowerCase(java.util.Locale.US));
                if (c != null) c[3] = sm.group(2).replace("MBit/s", "Mbps");
            }
            StringBuilder sb = new StringBuilder();
            for (String[] c : byMac.values()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(c[0]).append('|').append(c[1]).append('|')
                        .append(c[2]).append('|').append(c[3]);
            }
            return sb.toString();
        } catch (Throwable t) {
            host.log("connectedClients failed: " + t);
            return "";
        }
    }

    /** Per-channel AP count + strongest RSSI for 5 GHz ch 36-64. */
    public String channelScan() {
        try {
            int[] channels = {36, 40, 44, 48, 52, 56, 60, 64};
            java.util.Map<Integer, int[]> stats = new java.util.HashMap<>();
            for (int ch : channels) stats.put(ch, new int[]{0, -999});

            WifiManager wm = (WifiManager) ctx.getSystemService(Context.WIFI_SERVICE);
            boolean got = false;
            try {
                if (wm != null) {
                    wm.startScan();
                    Thread.sleep(1200);
                    java.util.List<android.net.wifi.ScanResult> results = wm.getScanResults();
                    if (results != null && !results.isEmpty()) {
                        got = true;
                        for (android.net.wifi.ScanResult r : results) {
                            if (r.frequency < 4900 || r.frequency > 5900) continue;
                            int ch = channel5(r.frequency);
                            int[] s = stats.get(ch);
                            if (s == null) continue;
                            s[0]++;
                            if (r.level > s[1]) s[1] = r.level;
                        }
                    }
                }
            } catch (Throwable t) {
                host.log("WifiManager scan failed: " + t);
            }
            if (!got) {
                // Shell fallback: scan results from dumpsys wifi.
                ensureShell();
                String dump = shell.exec("sh", "-c",
                        "cmd wifi list-scan-results 2>/dev/null | head -80");
                java.util.regex.Matcher m = java.util.regex.Pattern
                        .compile("(5[0-9]{3})\\s+(-\\d+)").matcher(dump == null ? "" : dump);
                while (m.find()) {
                    int ch = channel5(Integer.parseInt(m.group(1)));
                    int[] s = stats.get(ch);
                    if (s == null) continue;
                    got = true;
                    s[0]++;
                    int rssi = Integer.parseInt(m.group(2));
                    if (rssi > s[1]) s[1] = rssi;
                }
            }
            if (!got) return "";
            StringBuilder sb = new StringBuilder();
            for (int ch : channels) {
                int[] s = stats.get(ch);
                if (sb.length() > 0) sb.append('\n');
                sb.append(ch).append('|').append(s[0]).append('|')
                        .append(s[1] == -999 ? "" : String.valueOf(s[1]));
            }
            return sb.toString();
        } catch (Throwable t) {
            host.log("channelScan failed: " + t);
            return "";
        }
    }

    /** Emptiest non-DFS channel (36-48) by AP count, then weakest RSSI. */
    private int emptiestChannel() {
        try {
            String scan = channelScan();
            if (scan == null || scan.isEmpty()) return 36;
            int best = 36, bestCount = Integer.MAX_VALUE, bestRssi = Integer.MAX_VALUE;
            for (String line : scan.split("\n")) {
                String[] p = line.split("\\|");
                if (p.length < 2) continue;
                int ch = Integer.parseInt(p[0]);
                if (ch > 48) continue; // non-DFS only
                int count = Integer.parseInt(p[1]);
                int rssi = p.length > 2 && !p[2].isEmpty()
                        ? Integer.parseInt(p[2]) : -999;
                if (count < bestCount || (count == bestCount && rssi < bestRssi)) {
                    best = ch; bestCount = count; bestRssi = rssi;
                }
            }
            return best;
        } catch (Throwable t) {
            host.log("emptiestChannel failed: " + t);
            return 36;
        }
    }

    public String pingMs() {
        try {
            ensureShell();
            String out = shell.exec("sh", "-c",
                    "ping -c 1 -W 2 8.8.8.8 2>/dev/null | grep -o 'time=[0-9.]*'");
            if (out == null || out.isEmpty()) return "";
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("time=([0-9.]+)").matcher(out);
            return m.find() ? m.group(1) : "";
        } catch (Throwable t) {
            return "";
        }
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
