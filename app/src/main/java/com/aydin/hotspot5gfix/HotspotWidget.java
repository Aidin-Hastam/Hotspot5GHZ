package com.aydin.hotspot5gfix;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * Home-screen widget: live band status + tap to Force 5 GHz
 * (tap the status text to open the app). Resource ids are resolved by
 * name because the manual build generates no R class.
 */
public class HotspotWidget extends AppWidgetProvider {
    static final String ACTION_WIDGET_FORCE =
            "com.aydin.hotspot5gfix.action.WIDGET_FORCE";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        // Status query is blocking (shell dump): do it off the main thread.
        final PendingResult result = goAsync();
        new Thread(() -> {
            try {
                String s = Actions.status(context);
                for (int id : ids) manager.updateAppWidget(id, views(context, s));
            } catch (Throwable ignored) {
            } finally {
                result.finish();
            }
        }, "hotspot5g-widget").start();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent != null && ACTION_WIDGET_FORCE.equals(intent.getAction())) {
            final PendingResult result = goAsync();
            Actions.toggleAsync(context, result::finish);
        }
    }

    /** Refresh all widget instances with a known status string. */
    static void updateAll(Context ctx, String status) {
        try {
            AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
            int[] ids = manager.getAppWidgetIds(
                    new ComponentName(ctx, HotspotWidget.class));
            for (int id : ids) manager.updateAppWidget(id, views(ctx, status));
        } catch (Throwable ignored) { }
    }

    private static RemoteViews views(Context ctx, String status) {
        String pkg = ctx.getPackageName();
        int layout = ctx.getResources().getIdentifier(
                "widget_hotspot", "layout", pkg);
        int statusId = ctx.getResources().getIdentifier(
                "widget_status", "id", pkg);
        int buttonId = ctx.getResources().getIdentifier(
                "widget_force", "id", pkg);
        RemoteViews rv = new RemoteViews(pkg, layout);

        String[] p = status == null ? new String[0] : status.split("\\|");
        String label;
        int color;
        if (p.length == 3 && p[0].equals("5")) {
            label = "Hotspot: 5 GHz (ch " + p[2] + ")";
            color = 0xFF35C759;
        } else if (p.length == 3 && p[0].equals("2")) {
            label = "Hotspot: 2.4 GHz (ch " + p[2] + ")";
            color = 0xFFECEFF4;
        } else if ("off".equals(status)) {
            label = "Hotspot: off";
            color = 0xFF9AA4B2;
        } else {
            label = "Hotspot: unknown";
            color = 0xFF9AA4B2;
        }
        rv.setTextViewText(statusId, label);
        rv.setTextColor(statusId, color);
        boolean on = p.length == 3 && (p[0].equals("5") || p[0].equals("2"));
        rv.setTextViewText(buttonId, on ? "Turn off" : "\u26a1 Turn on 5 GHz");

        Intent force = new Intent(ctx, HotspotWidget.class)
                .setAction(ACTION_WIDGET_FORCE);
        rv.setOnClickPendingIntent(buttonId, PendingIntent.getBroadcast(
                ctx, 2, force,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

        Intent open = new Intent(ctx, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        rv.setOnClickPendingIntent(statusId, PendingIntent.getActivity(
                ctx, 3, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        return rv;
    }
}
