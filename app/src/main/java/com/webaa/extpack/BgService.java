package com.webaa.extpack;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/**
 * On plan hizmeti. Iki kullanim:
 * 1) "Arka planda calismaya devam et": surec canli kalir, sayfa zamanlayicilari ve sesi surer (kalici bildirim).
 * 2) Is (derleme, indirme, Play yukleme): jobStart ile baslar, jobStop ile biter; bildirim isin ilerlemesini gosterir (ExtNotif.progress).
 */
public class BgService extends Service {
    private static final String CH = "webaa_bg";
    static final int JOB_ID = 1977;
    static volatile boolean jobOn = false;
    static volatile boolean pinned = false;
    static volatile String jobKey = null;
    static volatile String jobTitle = "";
    static volatile String jobBody = "";

    static boolean jobStart(Context c, String key, String title, String body) {
        try {
            jobKey = key;
            jobTitle = title != null ? title : "";
            jobBody = body != null ? body : "";
            Intent i = new Intent(c, BgService.class).putExtra("jobKey", key);
            ComponentName cn = Build.VERSION.SDK_INT >= 26 ? c.startForegroundService(i) : c.startService(i);
            return cn != null;
        } catch (Throwable e) {
            jobOn = false;
            jobKey = null;
            return false;
        }
    }

    static void jobStop(Context c) {
        try {
            jobOn = false;
            jobKey = null;
            if (pinned) {
                // "Arka planda calis" aciksa kalici bildirimi geri getir, hizmeti durdurma
                Intent i = new Intent(c, BgService.class);
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
                else c.startService(i);
            } else {
                c.stopService(new Intent(c, BgService.class));
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            String jk = intent != null ? intent.getStringExtra("jobKey") : null;
            Notification n;
            if (jk != null) {
                jobOn = true;
                jobKey = jk;
                n = ExtNotif.build(this, jk, jobTitle, jobBody, -1, true, null);
            } else {
                pinned = true;
                if (Build.VERSION.SDK_INT >= 26 && nm != null) {
                    nm.createNotificationChannel(new NotificationChannel(CH, "Arka plan", NotificationManager.IMPORTANCE_LOW));
                }
                Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
                if (open == null) open = new Intent();
                open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                int pf = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
                Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
                n = b.setContentTitle(getApplicationInfo().loadLabel(getPackageManager()))
                        .setContentText("Arka planda \u00e7al\u0131\u015f\u0131yor")
                        .setSmallIcon(android.R.drawable.stat_notify_sync)
                        .setContentIntent(PendingIntent.getActivity(this, 0, open, pf))
                        .setOngoing(true)
                        .build();
            }
            if (Build.VERSION.SDK_INT >= 29) startForeground(JOB_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(JOB_ID, n);
        } catch (Throwable e) {
            jobOn = false;
            stopSelf();
        }
        // Surec kapanirsa sayfa da gider: hizmet tek basina yeniden baslatilmaz
        return START_NOT_STICKY;
    }

    /** Android 15+: dataSync hizmetinin suresi (24 saatte 6 saat) dolunca durmazsa uygulama cokertilir. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        jobOn = false;
        stopSelf();
    }

    @Override
    public void onDestroy() {
        jobOn = false;
        super.onDestroy();
    }

    /** Uygulama son uygulamalardan silinince "calisiyor" bildirimi kalmasin. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        jobOn = false;
        stopSelf();
    }
}
