package com.webaa.extpack;

import android.app.Activity;
import android.app.DownloadManager;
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
        if (m.find()) {
            final Context c = getApplicationContext();
            final String link = m.group();
            toast(c, "Video indiriliyor\u2026");
            new Thread(new Runnable() {
                public void run() { download(c, link); }
            }).start();
        } else if (text != null) {
            Intent i = new Intent(Intent.ACTION_SEND).setClassName(this, "com.web2apk.Main")
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        }
        finish();
    }

    static void toast(final Context c, final String s) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            public void run() { Toast.makeText(c, s, Toast.LENGTH_SHORT).show(); }
        });
    }

    static void download(Context c, String link) {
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
                for (int i = 0; i < pics.length(); i++) save(c, pics.getString(i), id + "_" + (i + 1) + ".jpg");
            } else {
                String v = d.optString("hdplay");
                if (v.length() == 0) v = d.optString("play");
                save(c, v, id + ".mp4");
            }
        } catch (Exception e) {
            toast(c, "Video indirilemedi");
        }
    }

    static void save(Context c, String url, String name) {
        if (url.startsWith("/")) url = "https://www.tikwm.com" + url;
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(url));
        r.setTitle(name);
        r.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        r.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "Webaa/" + name);
        ((DownloadManager) c.getSystemService(Context.DOWNLOAD_SERVICE)).enqueue(r);
    }
}
