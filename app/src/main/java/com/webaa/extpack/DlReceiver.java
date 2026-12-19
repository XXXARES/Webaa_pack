package com.webaa.extpack;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Indirme bildirimindeki tuslar: Iptal ve Tumunu indir. */
public class DlReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent i) {
        try {
            Context c = context.getApplicationContext();
            int nid = i.getIntExtra("nid", 0);
            if ("webaa.CANCEL".equals(i.getAction())) {
                ShareActivity.cancel(c, nid);
                ShareActivity.toast(c, "\u0130ndirme iptal edildi");
            } else if ("webaa.JOB".equals(i.getAction())) {
                String key = i.getStringExtra("key");
                String act = i.getStringExtra("act");
                if (key != null && act != null) ExtBoot.pendingAct = key + ":" + act;
            } else if ("webaa.ALL".equals(i.getAction())) {
                String link = i.getStringExtra("link");
                if (link != null) ShareActivity.start(c, link, nid, true);
            }
        } catch (Throwable ignored) {
        }
    }
}
