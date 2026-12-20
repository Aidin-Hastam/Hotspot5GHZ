package com.aydin.hotspot5gfix;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Handles Force/Back broadcasts from the status notification. */
public class ActionReceiver extends BroadcastReceiver {
    static final String ACTION_FORCE = "com.aydin.hotspot5gfix.action.FORCE";
    static final String ACTION_BACK = "com.aydin.hotspot5gfix.action.BACK";
    static final String ACTION_OFF = "com.aydin.hotspot5gfix.action.OFF";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        switch (intent.getAction()) {
            case ACTION_FORCE:
                Actions.forceAsync(context, false, null);
                break;
            case ACTION_BACK:
                Actions.backAsync(context, null);
                break;
            case ACTION_OFF:
                Actions.offAsync(context, null);
                break;
            default:
                break;
        }
    }
}
