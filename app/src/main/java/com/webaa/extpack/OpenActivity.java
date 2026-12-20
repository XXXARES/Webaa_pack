package com.webaa.extpack;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Baglantili bildirime dokununca: adresi saklar, uygulamayi one getirir ve kapanir. ExtBoot adresi sayfada acar. */
public class OpenActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            if (getIntent() != null && getIntent().getBooleanExtra("vi", false)) ExtBoot.pendingVi = true;
            String pick = getIntent() != null ? getIntent().getStringExtra("pick") : null;
            if (pick != null) {
                ExtBoot.pendingPick = pick;
                ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(getIntent().getIntExtra("nid", 0));
            }
            String job = getIntent() != null ? getIntent().getStringExtra("job") : null;
            if (job != null) {
                ExtBoot.pendingAct = job + ":" + getIntent().getStringExtra("act");
                ((android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE)).cancel(ExtNotif.idOf(job));
            }
            String u = getIntent() != null ? getIntent().getStringExtra("url") : null;
            // Push baglantisi, bildirime kapaliyken dokunulmus gibi ayni kurallarla acilir (Links)
            if (u != null && getIntent().getBooleanExtra("push", false)) ExtBoot.pendingLink = u;
            else if (safe(u)) ExtBoot.pendingUrl = u.trim();
            Intent i = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP); startActivity(i); }
        } catch (Throwable ignored) {
        }
        finish();
    }

    /** Yalnizca http(s), #sayfa ve goreli yollar; javascript:, data:, file: gibi semalar acilmaz. */
    static boolean safe(String u) {
        if (u == null) return false;
        String s = u.trim();
        if (s.length() == 0) return false;
        if (s.matches("(?i)^https?://.*")) return true;
        return !s.matches("^[^/?#]*:.*") && s.indexOf('\\') < 0 && s.indexOf('\n') < 0 && s.indexOf('\t') < 0 && s.indexOf('\r') < 0;
    }
}
