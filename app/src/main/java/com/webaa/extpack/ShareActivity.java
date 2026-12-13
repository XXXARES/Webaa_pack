package com.webaa.extpack;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.Build;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/* Paylas menusunden gelen TikTok baglantisini ekran acmadan indirir. */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String text = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        Matcher m = Pattern.compile("https?://([a-z0-9-]+\\.)*tiktok\\.com/\\S+", Pattern.CASE_INSENSITIVE)
                .matcher(text == null ? "" : text);
        final Context c = getApplicationContext();
        if (m.find()) {
            final String link = m.group();
            final int nid = link.hashCode();
            toast(c, "Video indiriliyor\u2026");
            start(c, link, nid, false);
        } else {
            String warn = "Video indirilemiyor: yaln\u0131zca TikTok ba\u011flant\u0131lar\u0131";
            notice(c, 7001, warn, false);
            toast(c, warn);   // bildirim izni yoksa da kullanici sonucu gorur
        }
        finish();
    }

    static void toast(final Context c, final String text) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() { Toast.makeText(c, text, Toast.LENGTH_LONG).show(); }
        });
    }

    /* Suren indirmelerin iptal bayraklari (bildirim kimligine gore). */
    static final Map<Integer, AtomicBoolean> JOBS = new ConcurrentHashMap<Integer, AtomicBoolean>();

    /** Indirmeyi baslatir. all: coklu fotografta sormadan hepsini indir. */
    static void start(final Context c, final String link, final int nid, final boolean all) {
        AtomicBoolean prev = JOBS.get(nid);
        if (prev != null && !prev.get()) return;   // ayni baglanti zaten iniyor
        final AtomicBoolean stop = new AtomicBoolean(false);
        JOBS.put(nid, stop);
        progress(c, nid, "Video indiriliyor\u2026", -1, stop);
        new Thread(new Runnable() {
            public void run() {
                try {
                    download(c, link, nid, all, stop);
                } finally {
                    synchronized (stop) {
                        if (JOBS.get(nid) == stop) JOBS.remove(nid);
                    }
                }
            }
        }).start();
    }

    static NotificationManager manager(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private static int flags() {
        return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
    }

    /* Dokununca uygulama Video indirici ekraninda acilir; pick verilirse fotograf secimi gosterilir */
    static PendingIntent openVi(Context c, int id, String pick) {
        Intent i = new Intent(c, OpenActivity.class).putExtra("vi", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setData(Uri.parse("webaa:" + (pick == null ? "open/" : "pick/") + id));
        if (pick != null) i.putExtra("pick", pick).putExtra("nid", id);
        return PendingIntent.getActivity(c, id, i, flags());
    }

    static PendingIntent action(Context c, int id, String act, String link) {
        Intent i = new Intent(c, DlReceiver.class).setAction(act).setData(Uri.parse("webaa:" + id))
                .putExtra("nid", id).putExtra("link", link);
        return PendingIntent.getBroadcast(c, id, i, flags());
    }

    static Notification.Builder base(Context c, int id, String text) {
        NotificationManager nm = manager(c);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            // Ustten acilan (heads-up) bildirim icin yuksek onemli kanal
            nm.deleteNotificationChannel("webaa_dl");
            nm.createNotificationChannel(new NotificationChannel("webaa_dl_ust", "Video indirme", NotificationManager.IMPORTANCE_HIGH));
            b = new Notification.Builder(c, "webaa_dl_ust");
        } else {
            b = new Notification.Builder(c);
            b.setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL);
        }
        b.setContentTitle("Webaa").setContentText(text).setContentIntent(openVi(c, id, null));
        return b;
    }

    /* Sonuc bildirimi (indirildi / indirilemedi). */
    static void notice(Context c, int id, String text, boolean ok) {
        manager(c).notify(id, base(c, id, text)
                .setSmallIcon(ok ? android.R.drawable.stat_sys_download_done : android.R.drawable.stat_notify_error)
                .setAutoCancel(true).build());
    }

    /* Suren indirme: yuzde cubugu (pct < 0: belirsiz) ve Iptal tusu. Iptal edildiyse hic gosterilmez. */
    static void progress(Context c, int id, String text, int pct, AtomicBoolean stop) {
        synchronized (stop) {
            if (stop.get()) return;
            manager(c).notify(id, base(c, id, pct < 0 ? text : text + " %" + pct)
                    .setSmallIcon(android.R.drawable.stat_sys_download)
                    .setOngoing(true).setOnlyAlertOnce(true)
                    .setProgress(100, Math.max(0, pct), pct < 0)
                    .addAction(0, "\u0130ptal", action(c, id, "webaa.CANCEL", ""))
                    .build());
        }
    }

    /* Coklu fotograf: hepsini indir ya da uygulamada sec. */
    static void ask(Context c, int id, int count, String link, AtomicBoolean stop) {
        synchronized (stop) {
            if (stop.get()) return;
            manager(c).cancel(id);   // ayni bildirim yeniden ustten gorunsun
            manager(c).notify(id, base(c, id, count + " foto\u011fraf bulundu")
                    .setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setAutoCancel(true)
                    .setContentIntent(openVi(c, id, link))
                    .addAction(0, "T\u00fcm\u00fcn\u00fc indir", action(c, id, "webaa.ALL", link))
                    .addAction(0, "Se\u00e7", openVi(c, id, link))
                    .build());
        }
    }

    /* Iptal: indirmeyi durdurur, DownloadManager kayitlarini (ve yarim dosyalari) siler. */
    static void cancel(Context c, int nid) {
        AtomicBoolean stop = JOBS.get(nid);
        if (stop != null) {
            synchronized (stop) {
                stop.set(true);
            }
        }
        SharedPreferences p = c.getSharedPreferences("webaa_share", 0);
        String ids = p.getString("ids_" + nid, "");
        DownloadManager m = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        for (String x : ids.split(",")) {
            if (x.length() > 0) m.remove(Long.parseLong(x));
        }
        p.edit().remove("ids_" + nid).commit();
        manager(c).cancel(nid);
    }

    /* Inen dosyayi gecmise yazar, indirme basarisiz olursa bildirir. */
    static void track(Context c, long dm, String name, JSONObject d, String link, String pic) throws Exception {
        synchronized (ShareActivity.class) {
            SharedPreferences p = c.getSharedPreferences("webaa_share", 0);
            JSONArray a = new JSONArray(p.getString("list", "[]"));
            JSONObject author = d.optJSONObject("author");
            String title = (author == null ? "" : author.optString("nickname") + " - ") + d.optString("title");
            String au = author == null ? "" : author.optString("unique_id", author.optString("nickname"));
            a.put(new JSONObject().put("au", au).put("desc", d.optString("title")).put("dm", dm).put("id", name).put("title", title).put("link", link)
                    .put("dur", d.optInt("duration")).put("th", abs(pic != null ? pic : d.optString("cover"))).put("cv", pic != null ? 1 : 0)
                    .put("path", "Download/Webaa/" + name).put("ts", System.currentTimeMillis()));
            p.edit().putString("list", a.toString()).commit();
        }
    }

    static int status(Context c, long id) {
        DownloadManager m = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        Cursor q = m.query(new DownloadManager.Query().setFilterById(id));
        try {
            return q.moveToFirst() ? q.getInt(q.getColumnIndex(DownloadManager.COLUMN_STATUS)) : DownloadManager.STATUS_FAILED;
        } finally {
            q.close();
        }
    }

    static String abs(String u) {
        return u.startsWith("/") ? "https://www.tikwm.com" + u : u;
    }

    static void download(Context c, String link, int nid, boolean all, AtomicBoolean stop) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL("https://www.tikwm.com/api/?hd=1&url="
                    + URLEncoder.encode(link, "UTF-8")).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(15000);
            h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            InputStream in = h.getInputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            in.close();
            JSONObject d = new JSONObject(out.toString("UTF-8")).getJSONObject("data");
            String id = d.optString("id", "" + System.currentTimeMillis()).replaceAll("\\W", "");
            JSONArray pics = d.optJSONArray("images");
            java.util.List<Long> ids = new java.util.ArrayList<Long>();
            boolean multi = pics != null && pics.length() > 1;
            if (stop.get()) return;
            // Bildirimler kapaliysa secim sorulamaz: hepsi iner
            if (multi && !all && (Build.VERSION.SDK_INT < 24 || manager(c).areNotificationsEnabled())) {
                ask(c, nid, pics.length(), link, stop);
                toast(c, pics.length() + " foto\u011fraf: bildirimden se\u00e7");
                return;
            }
            SharedPreferences sp = c.getSharedPreferences("webaa_share", 0);
            StringBuilder saved = new StringBuilder();
            sp.edit().remove("ids_" + nid).commit();
            int count = pics != null && pics.length() > 0 ? pics.length() : 1;
            for (int i = 0; i < count; i++) {
                String name, src, pic = null;
                if (pics != null && pics.length() > 0) {
                    name = id + "_" + (i + 1) + ".jpg";
                    src = pic = pics.getString(i);
                } else {
                    name = id + ".mp4";
                    src = d.optString("hdplay");
                    if (src.length() == 0) src = d.optString("play");
                }
                synchronized (stop) {
                    if (stop.get()) return;
                    long x = save(c, src, name);
                    ids.add(x);
                    saved.append(x).append(',');
                    sp.edit().putString("ids_" + nid, saved.toString()).commit();   // Iptal tusu bunlari siler
                    track(c, x, name, d, link, pic);
                }
            }
            DownloadManager m = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
            int last = -2;
            for (int t = 0; t < 600; t++) {
                if (stop.get()) return;
                int done = 0;
                double sum = 0;
                boolean known = false;
                for (long x : ids) {
                    Cursor q = m.query(new DownloadManager.Query().setFilterById(x));
                    try {
                        if (!q.moveToFirst()) throw new Exception("indirme");
                        int st = q.getInt(q.getColumnIndex(DownloadManager.COLUMN_STATUS));
                        if (st == DownloadManager.STATUS_FAILED) throw new Exception("indirme");
                        if (st == DownloadManager.STATUS_SUCCESSFUL) {
                            done++;
                            sum += 1;
                            known = true;
                        } else {
                            long got = q.getLong(q.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                            long total = q.getLong(q.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
                            if (total > 0) {
                                sum += Math.min(1.0, (double) got / total);
                                known = true;
                            }
                        }
                    } finally {
                        q.close();
                    }
                }
                if (done == ids.size()) {
                    synchronized (stop) {
                        if (stop.get()) return;
                        sp.edit().remove("ids_" + nid).commit();
                        manager(c).cancel(nid);
                        String ok = ids.size() > 1 ? ids.size() + " foto\u011fraf indirildi" : "Video indirildi";
                        notice(c, nid, ok, true);
                        toast(c, ok);
                    }
                    return;
                }
                int pct = known ? (int) (sum * 100 / ids.size()) : -1;
                if (pct != last) {
                    last = pct;
                    progress(c, nid, ids.size() > 1 ? "Foto\u011fraflar " + done + "/" + ids.size() : "Video indiriliyor\u2026", pct, stop);
                }
                Thread.sleep(500);
            }
        } catch (Exception e) {
            synchronized (stop) {
                if (stop.get()) return;
                manager(c).cancel(nid);
                notice(c, nid, "Video indirilemedi", false);
                toast(c, "Video indirilemedi");
            }
        }
    }

    static long save(Context c, String url, String name) {
        if (url.startsWith("/")) url = "https://www.tikwm.com" + url;
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setTitle(name);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_HIDDEN);
        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Webaa/" + name);
        DownloadManager m = (DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE);
        try {
            return m.enqueue(r);
        } catch (SecurityException e) {
            r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE);
            return m.enqueue(r);
        }
    }
}
