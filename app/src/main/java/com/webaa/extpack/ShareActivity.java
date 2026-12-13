package com.webaa.extpack;

import android.app.Activity;
import android.app.DownloadManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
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
            notice(c, nid, "Video indiriliyor\u2026", true);
            new Thread(new Runnable() {
                public void run() { download(c, link, nid); }
            }).start();
        } else {
            notice(c, 7001, "Video indirilemiyor: yaln\u0131zca TikTok ba\u011flant\u0131lar\u0131", false);
        }
        finish();
    }

    static void notice(Context c, int id, String text, boolean busy) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel("webaa_dl", "Video indirme", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, "webaa_dl");
        } else {
            b = new Notification.Builder(c);
        }
        b.setSmallIcon(busy ? android.R.drawable.stat_sys_download : android.R.drawable.stat_notify_error)
                .setContentTitle("Webaa").setContentText(text).setOngoing(busy).setAutoCancel(true);
        if (busy) b.setProgress(0, 0, true);
        nm.notify(id, b.build());
    }

    /* Inen dosyayi gecmise yazar, indirme basarisiz olursa bildirir. */
    static void track(Context c, long dm, String name, JSONObject d, String link) throws Exception {
        synchronized (ShareActivity.class) {
            SharedPreferences p = c.getSharedPreferences("webaa_share", 0);
            JSONArray a = new JSONArray(p.getString("list", "[]"));
            JSONObject author = d.optJSONObject("author");
            String title = (author == null ? "" : author.optString("nickname") + " - ") + d.optString("title");
            a.put(new JSONObject().put("dm", dm).put("id", name).put("title", title).put("link", link)
                    .put("dur", d.optInt("duration")).put("th", d.optString("cover"))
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

    static void download(Context c, String link, int nid) {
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
            if (pics != null && pics.length() > 0) {
                for (int i = 0; i < pics.length(); i++) {
                    String n = id + "_" + (i + 1) + ".jpg";
                    track(c, save(c, pics.getString(i), n), n, d, link);
                }
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(nid);
            } else {
                String v = d.optString("hdplay");
                if (v.length() == 0) v = d.optString("play");
                long dm = save(c, v, id + ".mp4");
                track(c, dm, id + ".mp4", d, link);
                ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(nid);
                for (int i = 0; i < 90; i++) {
                    int st = status(c, dm);
                    if (st == DownloadManager.STATUS_SUCCESSFUL) break;
                    if (st == DownloadManager.STATUS_FAILED) { notice(c, nid, "Video indirilemedi", false); break; }
                    Thread.sleep(2000);
                }
            }
        } catch (Exception e) {
            notice(c, nid, "Video indirilemedi", false);
        }
    }

    static long save(Context c, String url, String name) {
        if (url.startsWith("/")) url = "https://www.tikwm.com" + url;
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setTitle(name);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Webaa/" + name);
        return ((DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
    }
}
