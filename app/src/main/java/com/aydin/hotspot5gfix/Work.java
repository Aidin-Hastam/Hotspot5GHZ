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
    void backTo24() throws Exception;
    void diagnostics();

    // --- Shizuku access, kept behind this boundary (v1.3) ---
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
