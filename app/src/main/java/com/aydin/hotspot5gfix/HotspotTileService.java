package com.aydin.hotspot5gfix;

import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Quick Settings (control center) tile: tap cycles
 * Off -> 5 GHz -> 2.4 GHz -> Off. Tile state mirrors the band.
 */
public class HotspotTileService extends TileService {
    private volatile String lastStatus = "unknown";

    @Override
    public void onStartListening() {
        super.onStartListening();
        refresh();
    }

    @Override
    public void onClick() {
        super.onClick();
        setTile(Tile.STATE_UNAVAILABLE, "Working…");
        if (lastStatus.startsWith("5|")) {
            Actions.backAsync(this, this::refresh);
        } else if (lastStatus.startsWith("2|")) {
            Actions.offAsync(this, this::refresh);
        } else {
            Actions.forceAsync(this, false, this::refresh);
        }
    }

    private void refresh() {
        new Thread(() -> {
            lastStatus = Actions.status(this);
            String[] p = lastStatus.split("\\|");
            if (p.length == 3 && p[0].equals("5")) {
                setTile(Tile.STATE_ACTIVE, "5 GHz · ch " + p[2]);
            } else if (p.length == 3 && p[0].equals("2")) {
                setTile(Tile.STATE_INACTIVE, "2.4 GHz · ch " + p[2]);
            } else if ("off".equals(lastStatus)) {
                setTile(Tile.STATE_INACTIVE, "Hotspot off · tap for 5 GHz");
            } else {
                setTile(Tile.STATE_INACTIVE, "Tap for 5 GHz");
            }
        }, "hotspot5g-tile").start();
    }

    private void setTile(int state, String subtitle) {
        try {
            Tile tile = getQsTile();
            if (tile == null) return;
            tile.setState(state);
            tile.setLabel("5 GHz Hotspot");
            if (Build.VERSION.SDK_INT >= 29) tile.setSubtitle(subtitle);
            int icon = getResources().getIdentifier(
                    "ic_launcher", "mipmap", getPackageName());
            if (icon != 0) tile.setIcon(Icon.createWithResource(this, icon));
            tile.updateTile();
        } catch (Throwable ignored) { }
    }
}
