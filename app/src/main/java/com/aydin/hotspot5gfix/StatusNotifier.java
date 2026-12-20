package com.aydin.hotspot5gfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Ongoing notification while the hotspot is on 5 GHz, with a
 * "Back to 2.4 GHz" action. No foreground service: the notification is
 * posted/cancelled whenever band status is refreshed (app polling,
 * tile/widget actions).
 */
final class StatusNotifier {
    private static final String CHANNEL = "hotspot_status";
    private static final int ID = 5001;

    private StatusNotifier() { }

    static void update(Context ctx, String status) {
        try {
            NotificationManager nm = (NotificationManager)
                    ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String[] p = status == null ? new String[0] : status.split("\\|");
            if (!(p.length == 3 && p[0].equals("5"))) {
                nm.cancel(ID);
                return;
            }
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL,
                        "Hotspot status", NotificationManager.IMPORTANCE_LOW);
                ch.setDescription("Shows while the 5 GHz hotspot is active");
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(ctx, MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent openPi = PendingIntent.getActivity(ctx, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent back = new Intent(ctx, ActionReceiver.class)
                    .setAction(ActionReceiver.ACTION_BACK);
            PendingIntent backPi = PendingIntent.getBroadcast(ctx, 1, back,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent off = new Intent(ctx, ActionReceiver.class)
                    .setAction(ActionReceiver.ACTION_OFF);
            PendingIntent offPi = PendingIntent.getBroadcast(ctx, 4, off,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(ctx, CHANNEL)
                    : new Notification.Builder(ctx);
            // Manual build generates no R class; resolve ids by name.
            int icon = ctx.getResources().getIdentifier(
                    "ic_launcher", "mipmap", ctx.getPackageName());
            b.setSmallIcon(icon != 0 ? icon : android.R.drawable.stat_sys_data_bluetooth)
                    .setContentTitle("Hotspot on 5 GHz (channel " + p[2] + ")")
                    .setContentText("Tap to open Hotspot5GHZ")
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setContentIntent(openPi)
                    .addAction(new Notification.Action.Builder(null,
                            "Back to 2.4 GHz", backPi).build())
                    .addAction(new Notification.Action.Builder(null,
                            "Turn off", offPi).build());
            nm.notify(ID, b.build());
        } catch (Throwable ignored) { }
    }

}
