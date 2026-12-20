package com.aydin.hotspot5gfix;

import android.content.Context;
import android.content.SharedPreferences;

/** Small persisted settings shared by UI, widget and QS tile. */
final class Prefs {
    private static final String NAME = "hotspot5ghz";
    private static final String KEY_CHANNEL = "preferred_channel"; // 0 = Auto
    private static final String KEY_LAST_BAND = "last_band"; // "5" or "2"
    private static final String KEY_AUTO_5 = "auto_5ghz";
    private static final String KEY_BOOT = "boot_restore";
    private static final String KEY_THEME_LIGHT = "theme_light";
    private static final String KEY_LANG_FA = "lang_fa";

    private Prefs() { }

    static int channel(Context ctx) {
        return prefs(ctx).getInt(KEY_CHANNEL, 0);
    }

    static void setChannel(Context ctx, int channel) {
        prefs(ctx).edit().putInt(KEY_CHANNEL, channel).apply();
    }

    /** Last band the hotspot was on ("5" default), for restore from Off. */
    static String lastBand(Context ctx) {
        String b = prefs(ctx).getString(KEY_LAST_BAND, "5");
        return "2".equals(b) ? "2" : "5";
    }

    static void setLastBand(Context ctx, String band) {
        if ("5".equals(band) || "2".equals(band))
            prefs(ctx).edit().putString(KEY_LAST_BAND, band).apply();
    }

    static boolean auto5(Context ctx) { return prefs(ctx).getBoolean(KEY_AUTO_5, false); }
    static void setAuto5(Context ctx, boolean v) { prefs(ctx).edit().putBoolean(KEY_AUTO_5, v).apply(); }
    static boolean bootRestore(Context ctx) { return prefs(ctx).getBoolean(KEY_BOOT, false); }
    static void setBootRestore(Context ctx, boolean v) { prefs(ctx).edit().putBoolean(KEY_BOOT, v).apply(); }
    static boolean themeLight(Context ctx) { return prefs(ctx).getBoolean(KEY_THEME_LIGHT, false); }
    static void setThemeLight(Context ctx, boolean v) { prefs(ctx).edit().putBoolean(KEY_THEME_LIGHT, v).apply(); }
    static boolean langFa(Context ctx) { return prefs(ctx).getBoolean(KEY_LANG_FA, false); }
    static void setLangFa(Context ctx, boolean v) { prefs(ctx).edit().putBoolean(KEY_LANG_FA, v).apply(); }
    /** Restore defaults: clear all settings (channel Auto, band 2.4). */
    static void clearAll(Context ctx) {
        boolean fa = langFa(ctx), light = themeLight(ctx);
        prefs(ctx).edit().clear()
            .putBoolean(KEY_LANG_FA, fa).putBoolean(KEY_THEME_LIGHT, light)
            .putString(KEY_LAST_BAND, "2").apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext()
                .getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }
}
