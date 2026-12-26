package com.webaa.extpack;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Uygulamaya bagli Android bildirimleri: kanal, aninda gosterim, zamanlama ve iptal (kaynak projedeki Notifier ile ayni davranis). */
final class ExtNotif {

    /* Uygulama kendi durum çubuğu simgesini (saydam zeminli, beyaz PNG) getirdiyse o, yoksa eskisi kullanılır */
    static android.graphics.drawable.Icon statIcon(Context c, int other) {
        try (java.io.InputStream in = c.getAssets().open("webaa_stat.png")) {
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(in);
            if (bm != null) return android.graphics.drawable.Icon.createWithBitmap(bm);
        } catch (java.io.IOException e) {
            // dosya yok
        }
        return android.graphics.drawable.Icon.createWithResource(c, other);
    }
    static final String CH = "webaa_default";

    private ExtNotif() {
    }

    static void channel(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager m = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (m != null) {
                m.createNotificationChannel(new NotificationChannel(CH, ("tr".equals(java.util.Locale.getDefault().getLanguage()) ? "Bildirimler" : "Notifications"), NotificationManager.IMPORTANCE_HIGH));
            }
        } catch (Throwable ignored) {
        }
    }

    private static int flags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    static void show(Context c, int id, String title, String body, String url) {
        try {
            channel(c);
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            Intent open;
            if (url != null && url.length() > 0) {
                open = new Intent(c, OpenActivity.class).putExtra("url", url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            } else {
                open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
                if (open == null) open = new Intent();
            }
            String t = title != null ? title : "";
            String b = body != null ? body : "";
            Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CH) : new Notification.Builder(c);
            nb.setSmallIcon(statIcon(c, c.getApplicationInfo().icon))
                    .setContentTitle(t)
                    .setContentText(b)
                    .setStyle(new Notification.BigTextStyle().bigText(b))
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, id, open, flags()));
            nm.notify(id, nb.build());
        } catch (Throwable ignored) {
        }
    }

    static final String CHP = "webaa_progress";

    /** Ayni anahtar hep ayni bildirim numarasini verir: bildirim yerinde guncellenir. */
    static int idOf(String key) {
        return 20000 + ((key == null ? 0 : key.hashCode()) & 0x7fffffff) % 70000;
    }

    private static void channelProgress(Context c) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            NotificationManager m = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (m != null) {
                NotificationChannel ch = new NotificationChannel(CHP, ("tr".equals(java.util.Locale.getDefault().getLanguage()) ? "\u0130lerleme" : "Progress"), NotificationManager.IMPORTANCE_LOW);
                ch.setSound(null, null);
                ch.enableVibration(false);
                m.createNotificationChannel(ch);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Bitmap thumb(Context c, String u) {
        try {
            Uri uri = Uri.parse(u);
            if (Build.VERSION.SDK_INT >= 29) return c.getContentResolver().loadThumbnail(uri, new android.util.Size(640, 360), null);
            java.io.InputStream in = c.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 4;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Ilerleme / durum bildirimi. actions: [{l:etiket, a:eylem, t:"v"|"s"|"b"|"", u:adres, m:tur}] ya da {th:kucukResimAdresi, a:[...]}.
     * t=v: dosyayi ac, t=s: paylas, t=b: uygulamayi one getirmeden sayfaya iletir (Iptal), bos: uygulamayi acar ve eylemi sayfaya iletir (Tekrar dene).
     */
    static Notification build(Context c, String key, String title, String body, int pct, boolean ongoing, String actions) {
        channel(c);
        channelProgress(c);
        int id = idOf(key);
        Intent open = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (open == null) open = new Intent();
        String t = title != null ? title : "";
        String b = body != null ? body : "";
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, ongoing ? CHP : CH) : new Notification.Builder(c);
        nb.setSmallIcon(statIcon(c, c.getApplicationInfo().icon))
                .setContentTitle(t)
                .setContentText(b)
                .setStyle(new Notification.BigTextStyle().bigText(b))
                .setOnlyAlertOnce(ongoing)
                .setOngoing(ongoing)
                .setAutoCancel(!ongoing)
                .setContentIntent(PendingIntent.getActivity(c, id, open, flags()));
        if (ongoing) nb.setProgress(100, Math.max(0, Math.min(100, pct)), pct < 0);
        if (Build.VERSION.SDK_INT < 26) nb.setPriority(ongoing ? Notification.PRIORITY_LOW : Notification.PRIORITY_DEFAULT);
        JSONArray arr = null;
        String th = null;
        if (actions != null && actions.length() > 1) {
            try {
                if (actions.charAt(0) == '{') {
                    JSONObject o = new JSONObject(actions);
                    th = o.optString("th", "");
                    arr = o.optJSONArray("a");
                } else {
                    arr = new JSONArray(actions);
                }
            } catch (Throwable ignored) {
            }
        }
        if (th != null && th.length() > 0) {
            Bitmap bm = thumb(c, th);
            if (bm != null) {
                nb.setLargeIcon(bm);
                nb.setStyle(new Notification.BigPictureStyle().bigPicture(bm).setBigContentTitle(t).setSummaryText(b));
            }
        }
        if (arr != null) {
            for (int i = 0; i < arr.length() && i < 3; i++) {
                try {
                    JSONObject o = arr.getJSONObject(i);
                    String label = o.optString("l", "");
                    String act = o.optString("a", "");
                    String uri = o.optString("u", "");
                    String mime = o.optString("m", "*/*");
                    String ty = o.optString("t", "");
                    if (label.length() == 0) continue;
                    int rc = id * 10 + i;
                    PendingIntent pi;
                    if ("v".equals(ty) && uri.length() > 0) {
                        Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mime)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        pi = PendingIntent.getActivity(c, rc, v, flags());
                    } else if ("s".equals(ty) && uri.length() > 0) {
                        Intent s = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        Intent ch = Intent.createChooser(s, label).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        pi = PendingIntent.getActivity(c, rc, ch, flags());
                    } else if ("b".equals(ty)) {
                        Intent r = new Intent(c, DlReceiver.class).setAction("webaa.JOB").putExtra("key", key).putExtra("act", act);
                        pi = PendingIntent.getBroadcast(c, rc, r, flags());
                    } else {
                        Intent n = new Intent(c, OpenActivity.class).putExtra("job", key).putExtra("act", act).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        pi = PendingIntent.getActivity(c, rc, n, flags());
                    }
                    nb.addAction(0, label, pi);
                } catch (Throwable ignored) {
                }
            }
        }
        return nb.build();
    }

    static void progress(Context c, String key, String title, String body, int pct, boolean ongoing, String actions) {
        try {
            if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            int id = idOf(key);
            if (ongoing && BgService.jobOn && key != null && key.equals(BgService.jobKey)) {
                id = BgService.JOB_ID;
            } else if (!ongoing) {
                nm.cancel(id);
            }
            nm.notify(id, build(c, key, title, body, pct, ongoing, actions));
        } catch (Throwable ignored) {
        }
    }

    static void clear(Context c, String key) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(idOf(key));
        } catch (Throwable ignored) {
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("webaa_sched", Context.MODE_PRIVATE);
    }

    private static void setAlarm(Context c, int id, String title, String body, String url, long at) {
        Intent i = new Intent(c, ReminderReceiver.class).putExtra("id", id).putExtra("title", title).putExtra("body", body).putExtra("url", url);
        PendingIntent pi = PendingIntent.getBroadcast(c, id, i, flags());
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.set(AlarmManager.RTC_WAKEUP, at, pi);
    }

    /** Zamanlanan bildirim kalici saklanir; telefon yeniden acilinca BootReceiver geri kurar. */
    static void schedule(Context c, int id, String title, String body, long delayMs, String url) {
        try {
            long at = System.currentTimeMillis() + (delayMs > 0 ? delayMs : 0L);
            JSONObject o = new JSONObject().put("t", title).put("b", body).put("u", url == null ? "" : url).put("at", at);
            prefs(c).edit().putString("n" + id, o.toString()).apply();
            setAlarm(c, id, title, body, url, at);
        } catch (Throwable ignored) {
        }
    }

    static void cancel(Context c, int id) {
        try {
            PendingIntent pi = PendingIntent.getBroadcast(c, id, new Intent(c, ReminderReceiver.class), flags());
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(pi);
            prefs(c).edit().remove("n" + id).apply();
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(id);
        } catch (Throwable ignored) {
        }
    }

    /** Bildirim gosterildikten sonra kayittan siler. */
    static void done(Context c, int id) {
        prefs(c).edit().remove("n" + id).apply();
    }

    /** Kayitli tum zamanlanmis bildirimleri yeniden kurar; suresi gecenler hemen gosterilir. */
    static void restore(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            String k = e.getKey();
            if (!k.startsWith("n") || !(e.getValue() instanceof String)) continue;
            try {
                int id = Integer.parseInt(k.substring(1));
                JSONObject o = new JSONObject((String) e.getValue());
                String u = o.optString("u", "");
                long at = o.getLong("at");
                if (at <= now) {
                    show(c, id, o.optString("t"), o.optString("b"), u);
                    done(c, id);
                } else {
                    setAlarm(c, id, o.optString("t"), o.optString("b"), u, at);
                }
            } catch (Throwable ex) {
                p.edit().remove(k).apply();
            }
        }
    }
}
