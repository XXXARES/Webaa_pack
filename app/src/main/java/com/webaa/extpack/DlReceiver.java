package com.webaa.extpack;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Bildirimdeki eylem tuslari. */
public class DlReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent i) {
        try {
            Context c = context.getApplicationContext();
             if ("webaa.JOB".equals(i.getAction())) {
                String key = i.getStringExtra("key");
                String act = i.getStringExtra("act");
                if (key != null && act != null) ExtBoot.pendingAct = key + ":" + act;
            }
        } catch (Throwable ignored) {
        }
    }
}
