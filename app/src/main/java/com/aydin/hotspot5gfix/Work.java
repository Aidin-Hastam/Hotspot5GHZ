package com.aydin.hotspot5gfix;

import android.content.Context;

/**
 * Boundary between MainActivity (framework-public types only, zero Shizuku
 * types) and Engine (all stub-typed hidden-API and Shizuku code).
 * MainActivity loads Engine reflectively after the UI is up, so a
 * VerifyError/NoClassDefFoundError in Engine or in Shizuku classes can
 * never prevent the UI from appearing.
 */
public interface Work {
    void init(Context ctx);
    void registerCallback();
    void force5GHz() throws Exception;

    /** Force 5 GHz trying preferredChannel (36/40/44/48) first; 0 = Auto. */
    void force5GHz(int preferredChannel) throws Exception;

    /**
     * Gaming / Max Speed mode: scan, pick emptiest non-DFS channel,
     * request 80 MHz width + no auto-shutdown, then force 5 GHz.
     */
    void gamingMode() throws Exception;

    void backTo24() throws Exception;

    /** Turn the hotspot fully off (config kept for turning back on). */
    void turnOff() throws Exception;
    void diagnostics();

    /** Compatibility report (model, Android/One UI, 5 GHz flags, Shizuku). Blocking. */

    /** Restore default config: 2.4 GHz band + wifi_ap_chip_support5g flag. */

    /**
     * Connected hotspot clients, one per line:
     * "name|ip|mac|linkSpeed" (fields may be empty). "" if none/unknown.
     * Blocking; call off the UI thread.
     */
    String connectedClients();

    /** ICMP ping to 8.8.8.8 in ms as text ("12.3"), "" on failure. Blocking. */
    String pingMs();

    /**
     * Live hotspot band for the status card. Blocking (shell dump);
     * call off the UI thread. Returns "5|<freqMHz>|<channel>",
     * "2|<freqMHz>|<channel>", "off", or "unknown".
     */
    String hotspotBandStatus();

    // --- Shizuku access, kept behind this boundary (v1.1) ---
    boolean shizukuRunning();
    boolean shizukuGranted();
    int shizukuUid();
    void requestShizukuPermission(int requestCode);
    void setShizukuListener(ShizukuListener listener);
    void detachShizukuListeners();

    interface ShizukuListener {
        void onPermissionResult(boolean granted);
        void onBinderChanged();
    }

    interface Host {
        void log(String s);
        void toast(String s);
    }
}
