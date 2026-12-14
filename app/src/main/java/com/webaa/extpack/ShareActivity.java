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

/* Paylas menusunden gelen TikTok, X ve Pinterest baglantisini ekran acmadan indirir. */
public class ShareActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String text = getIntent().getStringExtra(Intent.EXTRA_TEXT);
        Matcher m = LINK.matcher(text == null ? "" : text);
        final Context c = getApplicationContext();
        if (m.find()) {
            final String link = m.group();
            final int nid = link.hashCode();
            toast(c, "Video indiriliyor\u2026");
            start(c, link, nid, false);
        } else {
            String warn = "Video indirilemiyor: ba\u011flant\u0131 desteklenmiyor";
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
        APP = c.getApplicationContext();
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
            manager(c).notify(id, base(c, id, count + " \u00f6\u011fe bulundu")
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
            String nick = author == null ? "" : author.optString("nickname");
            String title = nick + (nick.length() > 0 && d.optString("title").length() > 0 ? " - " : "") + d.optString("title");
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

    /* Desteklenen baglanti: TikTok, X (Twitter), Pinterest */
    static final Pattern LINK = Pattern.compile(
            "https?://([a-z0-9-]+\\.)*(tiktok\\.com|twitter\\.com|x\\.com|pin\\.it|pinterest\\.[a-z]{2,3}(\\.[a-z]{2})?|instagram\\.com|threads\\.net|threads\\.com|snapchat\\.com)/\\S+",
            Pattern.CASE_INSENSITIVE);

    static String[] http(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(10000);
        h.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)");
        InputStream in = h.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        for (int n; (n = in.read(buf)) > 0 && out.size() < 4000000; ) out.write(buf, 0, n);
        in.close();
        return new String[] { out.toString("UTF-8"), h.getURL().toString() };
    }

    private static String find(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.group(1) : "";
    }

    /* Her platformun cevabini TikTok (tikwm) ile ayni bicime cevirir. */
    static boolean isShare(String link) {
        return link.matches("(?i)https://(www\\.)?threads\\.(com|net)/share/.*");
    }

    private static String cookie(String url) {
        try {
            String c = android.webkit.CookieManager.getInstance().getCookie(url);
            return c == null ? "" : c;
        } catch (Throwable e) {
            return "";
        }
    }

    /* threads.com/share/... baglantisinin asil gonderi adresi; bulunamazsa "" */
    static String threadsShare(String link) {
        String post = "threads\\.(?:com|net)/@[A-Za-z0-9._]+/post/[A-Za-z0-9_-]+";
        String[] agents = { MOBILE, "facebookexternalhit/1.1",
                "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)", "curl/8.0" };
        int loginWalls = 0;
        for (String agent : agents) {
            try {
                HttpURLConnection h = (HttpURLConnection) new URL(link).openConnection();
                h.setConnectTimeout(8000);
                h.setReadTimeout(10000);
                h.setRequestProperty("User-Agent", agent);
                if (MOBILE.equals(agent)) {
                    String ck = cookie(link);
                    if (ck.length() > 0) h.setRequestProperty("Cookie", ck);
                }
                InputStream in = h.getInputStream();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0 && out.size() < 3000000; ) out.write(buf, 0, n);
                in.close();
                String end = h.getURL().toString();
                String body = out.toString("UTF-8").replace("\\/", "/").replace("\\u0040", "@").replace("&#064;", "@")
                        .replace("&#x40;", "@");
                diag(end, agent, body);
                String found = find(end, "(" + post + ")");
                if (found.length() == 0)
                    found = find(body, "(?:og:url|canonical|al:android:url|al:ios:url)\"[^>]{0,80}?(" + post + ")");
                if (found.length() == 0 && !end.contains("/login"))
                    found = find(body, "(" + post + ")");
                if (found.length() > 0) return "https://www." + found;
                if (end.contains("/login") && ++loginWalls >= 2) break;
            } catch (Exception e) {
                diag(link, agent, "HATA " + e);
            }
        }
        return "";
    }

    static JSONObject resolve(String link) throws Exception {
        if (isShare(link)) {
            String real = threadsShare(link);
            if (real.length() > 0) link = real;
        }
        String host = new URL(link).getHost().toLowerCase(java.util.Locale.ROOT);
        if (host.endsWith("tiktok.com")) {
            return new JSONObject(http("https://www.tikwm.com/api/?hd=1&url=" + URLEncoder.encode(link, "UTF-8"))[0])
                    .getJSONObject("data");
        }
        if (host.equals("x.com") || host.endsWith(".x.com") || host.endsWith("twitter.com")) return x(link);
        if (host.endsWith("snapchat.com")) return snap(link);
        if (host.endsWith("instagram.com")) return meta(link, false);
        if (host.endsWith("threads.net") || host.endsWith("threads.com")) return meta(link, true);
        return pin(link);
    }

    /* Coklu gonderideki video: adres#video=kapak (# sonrasi sunucuya gitmez) */
    static String mark(String video, String thumb) {
        try {
            return video + "#video=" + URLEncoder.encode(thumb, "UTF-8");
        } catch (Exception e) {
            return video + "#video=";
        }
    }

    static String bare(String u) {
        int i = u.indexOf("#video=");
        return i < 0 ? u : u.substring(0, i);
    }

    /* "Sec" ile istenen sira numaralari (bildirim kimligine gore) */
    static final Map<Integer, java.util.Set<Integer>> SEL = new ConcurrentHashMap<Integer, java.util.Set<Integer>>();

    private static JSONObject x(String link) throws Exception {
        String id = find(link, "/status(?:es)?/(\\d+)");
        if (id.length() == 0) throw new Exception("baglanti");
        JSONArray pics = new JSONArray();
        String video = "", cover = "", text, nick, user;
        try {
            JSONObject t = new JSONObject(http("https://api.fxtwitter.com/status/" + id)[0]).getJSONObject("tweet");
            JSONObject au = t.getJSONObject("author");
            text = t.optString("text");
            nick = au.optString("name");
            user = au.optString("screen_name");
            JSONObject media = t.optJSONObject("media");
            JSONArray all = media == null ? null : media.optJSONArray("all");
            if (all == null) {
                all = new JSONArray();
                for (String key : new String[] { "videos", "photos" }) {
                    JSONArray part = media == null ? null : media.optJSONArray(key);
                    for (int i = 0; part != null && i < part.length(); i++)
                        all.put(part.getJSONObject(i).put("type", key.equals("videos") ? "video" : "photo"));
                }
            }
            for (int i = 0; i < all.length(); i++) {
                JSONObject o = all.getJSONObject(i);
                String u = o.optString("url");
                if ("photo".equals(o.optString("type"))) pics.put(u);
                else {
                    cover = o.optString("thumbnail_url");
                    pics.put(mark(u, cover));
                }
            }
        } catch (Exception first) {
            JSONObject t = new JSONObject(http("https://api.vxtwitter.com/Twitter/status/" + id)[0]);
            text = t.optString("text");
            nick = t.optString("user_name");
            user = t.optString("user_screen_name");
            JSONArray m = t.getJSONArray("media_extended");
            for (int i = 0; i < m.length(); i++) {
                JSONObject o = m.getJSONObject(i);
                if ("image".equals(o.optString("type"))) pics.put(o.getString("url"));
                else {
                    cover = o.optString("thumbnail_url");
                    pics.put(mark(o.optString("url"), cover));
                }
            }
        }
        if (pics.length() == 1 && pics.getString(0).contains("#video=")) {
            video = bare(pics.getString(0));
            pics = new JSONArray();
        } else if (pics.length() > 1) {
            cover = "";
        }
        return shape(id, text, nick, user, video, cover, pics);
    }

    private static JSONObject pin(String link) throws Exception {
        String url = link;
        if (new URL(url).getHost().equalsIgnoreCase("pin.it")) url = http(url)[1];
        String id = find(url, "/pin/(?:[^/?#]*--)?(\\d+)");
        if (id.length() == 0) throw new Exception("baglanti");
        String video = "", image = "", text = "", nick = "", user = "";
        boolean isVideo = false, known = false;
        try {
            JSONObject o = new JSONObject(http("https://widgets.pinterest.com/v3/pidgets/pins/info/?pin_ids=" + id)[0])
                    .getJSONArray("data").getJSONObject(0);
            text = o.optString("description").trim();
            JSONObject p = o.optJSONObject("pinner");
            if (p != null) {
                nick = p.optString("full_name");
                user = nick;
            }
            isVideo = o.optBoolean("is_video");
            video = find(o.toString().replace("\\/", "/"), "\"url\":\"(https://[^\"]+?\\.mp4)\"");
            JSONObject im = o.getJSONObject("images");
            JSONObject big = im.optJSONObject("564x");
            if (big == null) big = im.getJSONObject(im.keys().next());
            image = big.getString("url").replace("/564x/", "/736x/");
            known = true;
        } catch (Exception ignored) {
        }
        if (video.length() == 0 && (isVideo || !known)) {
            String page = http("https://www.pinterest.com/pin/" + id + "/")[0].replace("\\u002F", "/").replace("\\/", "/");
            video = find(page, "(https://v[0-9]*\\.pinimg\\.com/videos/[^\"\\\\ ]+?\\.mp4)");
            if (image.length() == 0) image = find(page, "property=\"og:image\"[^>]*content=\"(https://[^\"]+)\"");
            if (video.length() == 0 && isVideo) throw new Exception("video");
        }
        JSONArray pics = new JSONArray();
        if (video.length() == 0 && image.length() > 0) pics.put(image);
        return shape(id, text, nick, user, video, image, pics);
    }

    /* Instagram ve Threads: gomme sayfasi, olmazsa paylasim onizleme etiketleri */
    private static String page(String url, String agent) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(10000);
            h.setRequestProperty("User-Agent", agent);
            InputStream in = h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0 && out.size() < 4000000; ) out.write(buf, 0, n);
            in.close();
            diag(url, agent, out.toString("UTF-8"));
            return out.toString("UTF-8").replaceAll("\\\\+/", "/").replaceAll("\\\\+u0026", "&")
                    .replaceAll("\\\\+\"", "\"").replace("&amp;", "&");
        } catch (Exception e) {
            diag(url, agent, "HATA " + e);
            return "";
        }
    }

    private static void all(String text, String regex, java.util.Set<String> out) {
        Matcher m = Pattern.compile(regex).matcher(text);
        while (m.find()) out.add(m.group(1));
    }

    /* Gonderi sayfasini ham (kacislari bozmadan) alir; gomulu JSON buradan okunur */
    private static String raw(String url, String agent) {
        try {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(10000);
            h.setRequestProperty("User-Agent", agent);
            h.setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*;q=0.8");
            h.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
            h.setRequestProperty("Sec-Fetch-Mode", "navigate");
            if (MOBILE.equals(agent)) {
                String ck = cookie(url);
                if (ck.length() > 0) h.setRequestProperty("Cookie", ck);
            }
            InputStream in = h.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0 && out.size() < 6000000; ) out.write(buf, 0, n);
            in.close();
            String body = out.toString("UTF-8");
            diag(url, agent, body);
            return body;
        } catch (Exception e) {
            diag(url, agent, "HATA " + e);
            return "";
        }
    }

    /* JSON agacinda kisa kodu eslesen gonderiyi bulur (sayfada yanit/oneri gonderileri de olur) */
    private static JSONObject post(Object node, String code) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (code.equals(o.optString("code")) && (o.has("video_versions") || o.has("image_versions2")
                    || o.has("carousel_media"))) return o;
            for (java.util.Iterator<String> k = o.keys(); k.hasNext(); ) {
                JSONObject r = post(o.opt(k.next()), code);
                if (r != null) return r;
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = post(a.opt(i), code);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static JSONObject embedded(String html, String code) {
        Matcher m = Pattern.compile("<script[^>]*type=\"application/json\"[^>]*>").matcher(html);
        while (m.find()) {
            int end = html.indexOf("</scr" + "ipt>", m.end());
            if (end < 0) break;
            String body = html.substring(m.end(), end);
            if (!body.contains(code)) continue;
            try {
                JSONObject r = post(new JSONObject(body), code);
                if (r != null) return r;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /* Gonderideki video ve fotograf adreslerini toplar; true: gonderide video var */
    private static boolean media(JSONObject m, java.util.Set<String> videos, java.util.Set<String> images) {
        boolean isVideo = false;
        JSONArray car = m.optJSONArray("carousel_media");
        int n = car == null || car.length() == 0 ? 1 : car.length();
        for (int i = 0; i < n; i++) {
            JSONObject o = car == null || car.length() == 0 ? m : car.optJSONObject(i);
            if (o == null) continue;
            JSONArray v = o.optJSONArray("video_versions");
            if (v != null && v.length() > 0 && v.optJSONObject(0) != null) {
                isVideo = true;
                String u = v.optJSONObject(0).optString("url");
                if (u.startsWith("https://")) {
                    JSONObject t = o.optJSONObject("image_versions2");
                    JSONArray tc = t == null ? null : t.optJSONArray("candidates");
                    String thumb = tc != null && tc.length() > 0 && tc.optJSONObject(0) != null
                            ? tc.optJSONObject(0).optString("url") : "";
                    String item = mark(u, thumb);
                    videos.add(item);
                    images.add(item);
                }
                continue;
            }
            if (o.optInt("media_type") == 2) {
                isVideo = true;
                continue;
            }
            JSONObject iv = o.optJSONObject("image_versions2");
            JSONArray c = iv == null ? null : iv.optJSONArray("candidates");
            if (c != null && c.length() > 0 && c.optJSONObject(0) != null) {
                String u = c.optJSONObject(0).optString("url");
                if (u.startsWith("https://")) images.add(u);
            }
        }
        // Threads: gonderiye baglanmis Reels
        JSONObject info = m.optJSONObject("text_post_app_info");
        JSONObject linked = info == null ? null : info.optJSONObject("linked_inline_media");
        if (linked != null && videos.isEmpty() && images.isEmpty()) return media(linked, videos, images) || isVideo;
        return isVideo;
    }

    /* Sayfada bu gonderinin video olduguna dair iz var mi (kapak resmini indirmemek icin) */
    private static boolean looksVideo(String s) {
        return s.contains("\"is_video\":true") || s.contains("GraphVideo") || s.contains("og:video")
                || s.contains("content=\"video") || s.contains("/t51.71878-15/");
    }

    static String threadsPost(String link) {
        return link.split("[?#]")[0].replace("threads.net", "threads.com").replaceAll("/+$", "").replaceAll("/(media|embed)$", "");
    }

    static String threadsEmbed(String link, String code) {
        String p = threadsPost(link);
        return p.contains("/post/") ? p + "/embed" : "https://www.threads.com/t/" + code + "/embed";
    }

    /* Hata raporu: cekilen sayfalar (oturum ve cerez kullanilmadan alinir) */
    static final StringBuffer DIAG = new StringBuffer();

    static void diag(String url, String agent, String body) {
        if (DIAG.length() > 1500000) return;
        DIAG.append("\n\n===== ").append(url).append("\nagent: ").append(agent)
                .append("\nuzunluk: ").append(body.length()).append("\n")
                .append(body.length() > 250000 ? body.substring(0, 250000) : body);
    }

    static boolean report(Context c, String link, String why) {
        try {
            String text = "baglanti: " + link + "\nneden: " + why + "\nandroid: " + Build.VERSION.SDK_INT + DIAG;
            String name = "Webaa_hata_" + System.currentTimeMillis() / 1000 + ".txt";
            if (Build.VERSION.SDK_INT < 29) return false;
            android.content.ContentValues v = new android.content.ContentValues();
            v.put("_display_name", name);
            v.put("mime_type", "text/plain");
            v.put("relative_path", "Download/Webaa");
            Uri u = c.getContentResolver().insert(Uri.parse("content://media/external/downloads"), v);
            java.io.OutputStream out = c.getContentResolver().openOutputStream(u);
            out.write(text.getBytes("UTF-8"));
            out.close();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static JSONObject meta(String link, boolean threads) throws Exception {
        String code = find(link, "/(?:p|reel|reels|tv|post|t)/([A-Za-z0-9_-]+)");
        if (code.length() == 0) {   // instagram.com/share/... yonlendirmesi
            link = http(link)[1];
            code = find(link, "/(?:p|reel|reels|tv|post|t)/([A-Za-z0-9_-]+)");
        }
        if (code.length() == 0) throw new Exception("baglanti");
        String browser = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36";
        String bot = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)";
        java.util.LinkedHashSet<String> videos = new java.util.LinkedHashSet<String>();
        java.util.LinkedHashSet<String> images = new java.util.LinkedHashSet<String>();
        String post = threads ? threadsPost(link) : "https://www.instagram.com/p/" + code + "/";
        String google = "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)";
        boolean isVideo = !threads && link.matches("(?i).*/(reel|reels|tv)/.*");
        boolean hasSession = cookie(post).contains("sessionid");
        String[] agents = hasSession ? new String[] { browser, google } : new String[] { google, bot, browser };
        int pageLen = 0;
        boolean loginWall = false;
        for (String agent : agents) {
            String html = raw(post, agent);
            if (pageLen == 0) pageLen = html.length();
            if (html.contains("Threads • Log in") || html.contains("accounts/login")) loginWall = true;
            JSONObject found = embedded(html, code);
            if (found == null) continue;
            java.util.LinkedHashSet<String> v = new java.util.LinkedHashSet<String>();
            java.util.LinkedHashSet<String> p = new java.util.LinkedHashSet<String>();
            if (media(found, v, p)) isVideo = true;
            if (!v.isEmpty() || (!isVideo && !p.isEmpty())) {
                videos = v;
                images = p;
                break;
            }
        }
        // 2) olmazsa gomme sayfasi ve onizleme etiketleri
        String embed = "";
        if (videos.isEmpty() && images.isEmpty()) {
            embed = threads
                    ? page(threadsEmbed(link, code), browser)
                    : page("https://www.instagram.com/p/" + code + "/embed/captioned/", browser);
            all(embed, "\"video_url\":\"(https://[^\"]+)\"", videos);
            all(embed, "<(?:video|source)[^>]+src=\"(https://[^\"]+)\"", videos);
            if (threads) {
                all(embed, "<img[^>]+src=\"(https://[^\"]+/t51\\.[0-9]+-15/[^\"]+)\"", images);
                if (images.isEmpty()) {
                    java.util.LinkedHashSet<String> cand = new java.util.LinkedHashSet<String>();
                    all(embed, "<img[^>]+src=\"(https://[^\"]*(?:cdninstagram|fbcdn)[^\"]+)\"", cand);
                    for (String u : cand) {
                        if (!u.contains("150x150") && !u.contains("100x100") && !u.contains("t51.2885-19")
                                && !u.contains("rsrc.php")) images.add(u);
                    }
                }
            } else {
                all(embed, "\"display_url\":\"(https://[^\"]+)\"", images);
                if (images.isEmpty()) all(embed, "class=\"EmbeddedMediaImage\"[^>]*src=\"(https://[^\"]+)\"", images);
                // coklu gonderide kapak resmi ilk ogeyle ayni: yalnizca ogeleri al
                int side = embed.indexOf("edge_sidecar_to_children");
                if (side >= 0) {
                    java.util.LinkedHashSet<String> items = new java.util.LinkedHashSet<String>();
                    all(embed.substring(side), "\"display_url\":\"(https://[^\"]+)\"", items);
                    if (!items.isEmpty()) images = items;
                }
            }
            if (videos.isEmpty() && images.isEmpty()) {
                String og = page(threads ? post : "https://www.instagram.com/p/" + code + "/", bot);
                all(og, "property=\"og:video(?::secure_url)?\" content=\"(https://[^\"]+)\"", videos);
                if (looksVideo(og)) isVideo = true;
                if (videos.isEmpty()) {
                    all(og, "property=\"og:image\" content=\"(https://[^\"]+/t51\\.[0-9]+-15/[^\"]+)\"", images);
                    if (threads && images.isEmpty()) {
                        java.util.LinkedHashSet<String> cand = new java.util.LinkedHashSet<String>();
                        all(og, "property=\"og:image\" content=\"(https://[^\"]+)\"", cand);
                        for (String u : cand) {
                            if (!u.contains("rsrc.php") && !u.contains("static.cdninstagram") && !u.contains("150x150"))
                                images.add(u);
                        }
                    }
                }
            }
            if (looksVideo(embed)) isVideo = true;
        }
        // video gonderisinde kapak resmini asla indirme
        if (videos.isEmpty() && (isVideo || images.isEmpty())) {
            String why = isVideo ? "video adresi yok" : "medya yok";
            if (!hasSession && (loginWall || isVideo)) why += " (giri\u015f gerekli)";
            throw new Exception("sayfa " + pageLen / 1000 + "k, g\u00f6mme " + embed.length() / 1000 + "k, " + why);
        }
        // kisa kodu sayiya cevir (dosya adi ve fotograf gruplama icin)
        String abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
        java.math.BigInteger id = java.math.BigInteger.ZERO;
        for (int i = 0; i < code.length() && i < 11; i++)
            id = id.multiply(java.math.BigInteger.valueOf(64)).add(java.math.BigInteger.valueOf(abc.indexOf(code.charAt(i))));
        String video = videos.isEmpty() ? "" : videos.iterator().next();
        String cover = images.isEmpty() ? "" : images.iterator().next();
        JSONArray pics = new JSONArray();
        boolean mixed = false;
        for (String u : images) if (u.contains("#video=")) mixed = images.size() > 1;
        if (mixed) {
            video = "";
            cover = "";
        }
        if (video.length() == 0) for (String u : images) pics.put(u);
        video = bare(video);
        cover = cover.contains("#video=") ? "" : cover;
        String user = find(link, "/@([A-Za-z0-9._]+)/");
        if (user.length() == 0) user = find(embed, "class=\"UsernameText\"[^>]*>([^<]+)<");
        return shape(id.toString(), "", user, user, video, cover, pics);
    }

    /* Snapchat: herkese acik Spotlight ve hikayeler (sayfadaki __NEXT_DATA__ verisi) */
    static final String MOBILE = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36";

    /* Snapchat'in yeni sayfalari: VideoObject verisi. Yalnizca kimligi eslesen video alinir. */
    static JSONObject snapObject(String html, String id) {
        String start = "self.__next_f.push([1,\"";
        for (int a = html.indexOf(start); a >= 0; a = html.indexOf(start, a + 1)) {
            int from = a + start.length();
            int end = html.indexOf("\"])</scr" + "ipt>", from);
            if (end < 0) break;
            String part = html.substring(from, end);
            if (!part.startsWith("{") || !part.contains("VideoObject") || !part.contains(id)) continue;
            try {
                JSONObject o = new JSONObject(new JSONArray("[\"" + part + "\"]").getString(0));
                if ((o.optString("url") + " " + o.optString("embedUrl")).contains(id)
                        && o.optString("contentUrl").startsWith("https://")) return o;
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /* Snapchat'in yeni Next.js App Router (self.__next_f.push) hikaye listesi */
    static JSONArray snapNextFItems(String html) {
        String start = "self.__next_f.push([1,\"";
        for (int a = html.indexOf(start); a >= 0; a = html.indexOf(start, a + 1)) {
            int from = a + start.length();
            int end = html.indexOf("\"])</scr" + "ipt>", from);
            if (end < 0) break;
            String part = html.substring(from, end);
            if (!part.contains("sequence") || !part.contains("cf-st.sc-cdn.net")) continue;
            try {
                String decoded = new JSONArray("[\"" + part + "\"]").getString(0);
                int seq = decoded.indexOf("\"sequence\":{\"items\":[");
                if (seq < 0) continue;
                int arrStart = decoded.indexOf('[', seq);
                int depth = 0;
                boolean inStr = false, esc = false;
                for (int i = arrStart; i < decoded.length(); i++) {
                    char ch = decoded.charAt(i);
                    if (esc) { esc = false; continue; }
                    if (ch == '\\' && inStr) { esc = true; continue; }
                    if (ch == '"') { inStr = !inStr; continue; }
                    if (inStr) continue;
                    if (ch == '[') depth++;
                    else if (ch == ']' && --depth == 0) {
                        return new JSONArray(decoded.substring(arrStart, i + 1));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new JSONArray();
    }

    private static JSONObject snap(String link) throws Exception {
        String url = link;
        if (!url.contains("/spotlight/")) {
            try {
                url = http(link)[1];   // t.snapchat.com / snapchat.com/t/... kisa baglantilari
            } catch (Exception ignored) {
            }
        }
        String path = url.split("[?#]")[0].replaceAll("/(embed)?$", "");
        String key = path.substring(path.lastIndexOf('/') + 1);
        if (key.length() > 30) {   // tek bir paylasimin baglantisi
            boolean isProfile = url.contains("/@") || url.contains("/add/");
            String[] pages = isProfile
                    ? new String[] { url }
                    : new String[] { url, "https://www.snapchat.com/spotlight/" + key,
                            "https://www.snapchat.com/spotlight/" + key + "/embed" };
            for (String page : pages) {
                String html = raw(page, MOBILE);
                JSONObject o = snapObject(html, key);
                String video = o == null ? "" : o.optString("contentUrl");
                if (video.length() == 0 && find(html, "property=\"og:url\"[^>]*content=\"([^\"]+)\"").contains(key))
                    video = find(html, "property=\"og:video(?::secure_url)?\"[^>]*content=\"(https://[^\"]+)\"")
                            .replace("&amp;", "&");
                String user = find(url, "/(?:add/|@)([A-Za-z0-9._-]+)");
                if (video.length() > 0) {
                    return shape(Long.toString(1000000000L + (key.hashCode() & 0xffffffffL)), "", user, user, video,
                            o == null ? "" : o.optString("thumbnailUrl"), new JSONArray());
                }
                JSONArray story = snapNextFItems(html);
                if (story.length() > 0) {
                    for (int i = 0; i < story.length(); i++) {
                        JSONObject it = story.optJSONObject(i);
                        if (it != null && key.equals(it.optString("id"))) {
                            String src = it.optString("src");
                            if (src.startsWith("https://")) {
                                boolean isVid = "video".equals(it.optString("kind"));
                                JSONArray pics = new JSONArray();
                                if (!isVid) pics.put(src);
                                return shape(Long.toString(1000000000L + (key.hashCode() & 0xffffffffL)), "", user, user,
                                        isVid ? src : "", it.optString("posterSrc"), pics);
                            }
                        }
                    }
                    // Hedef snap suresi dolmus olabilir; aktif hikaye ogeleri varsa onlari dondur
                    JSONArray pics = new JSONArray();
                    for (int i = 0; i < story.length(); i++) {
                        JSONObject it = story.optJSONObject(i);
                        if (it == null) continue;
                        String src = it.optString("src");
                        if (!src.startsWith("https://")) continue;
                        if ("video".equals(it.optString("kind"))) pics.put(mark(src, it.optString("posterSrc")));
                        else pics.put(src);
                    }
                    if (pics.length() > 0) {
                        String vid = pics.length() == 1 && String.valueOf(pics.opt(0)).contains("#video=")
                                ? bare(String.valueOf(pics.opt(0))) : "";
                        if (vid.length() > 0) pics = new JSONArray();
                        return shape(Long.toString(1000000000L + (path.hashCode() & 0xffffffffL)), "", user, user,
                                vid, "", pics);
                    }
                }
            }
            if (!url.contains("/add/")) throw new Exception("bu paylasim sayfada yok");
        }
        return snapPage(url);
    }

    private static JSONObject snapPage(String url) throws Exception {
        String html = raw(url, MOBILE);
        boolean spot = url.contains("/spotlight/") || html.contains("snapchat.com/spotlight/");
        String video = "", cover = "", user = "";
        JSONArray pics = new JSONArray();
        Matcher m = Pattern.compile("<script[^>]*id=\"__NEXT_DATA__\"[^>]*>").matcher(html);
        if (m.find()) {
            int end = html.indexOf("</scr" + "ipt>", m.end());
            try {
                JSONObject data = new JSONObject(html.substring(m.end(), end));
                JSONObject meta = obj(data, "videoMetadata");
                if (meta != null) {
                    video = meta.optString("contentUrl");
                    cover = meta.optString("thumbnailUrl");
                }
                JSONObject story = obj(data, "snapList");
                JSONArray list = story == null ? null : story.optJSONArray("snapList");
                for (int i = 0; video.length() == 0 && list != null && i < list.length(); i++) {
                    JSONObject one = list.optJSONObject(i);
                    JSONObject urls = one == null ? null : one.optJSONObject("snapUrls");
                    String u = urls == null ? "" : urls.optString("mediaUrl");
                    if (!u.startsWith("https://")) continue;
                    // turu belli olmayan oge video sayilir: videonun yerine resim inmesin
                    if (!spot && one.has("snapMediaType") && one.optInt("snapMediaType") == 0) pics.put(u);
                    else {
                        JSONObject pre = urls.optJSONObject("mediaPreviewUrl");
                        pics.put(mark(u, pre == null ? "" : pre.optString("value")));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        if (video.length() == 0 && pics.length() == 0) {
            JSONArray story = snapNextFItems(html);
            for (int i = 0; i < story.length(); i++) {
                JSONObject it = story.optJSONObject(i);
                if (it == null) continue;
                String src = it.optString("src");
                if (!src.startsWith("https://")) continue;
                if ("video".equals(it.optString("kind"))) pics.put(mark(src, it.optString("posterSrc")));
                else pics.put(src);
            }
        }
        if (video.length() == 0 && pics.length() == 0) {
            video = find(html, "property=\"og:video(?::secure_url)?\"[^>]*content=\"(https://[^\"]+)\"").replace("&amp;", "&");
        }
        if (video.length() > 0 && !video.startsWith("https://")) video = "";
        if (pics.length() == 1 && String.valueOf(pics.opt(0)).contains("#video=")) video = bare(String.valueOf(pics.opt(0)));
        if (video.length() > 0) pics = new JSONArray();
        user = find(url, "/(?:add/|@)([A-Za-z0-9._-]+)");
        String id = Long.toString(1000000000L + (url.split("[?#]")[0].hashCode() & 0xffffffffL));
        return shape(id, "", user, user, video, cover, pics);
    }

    /* JSON agacinda verilen anahtari tasiyan ilk nesne */
    private static JSONObject obj(Object node, String key) {
        if (node instanceof JSONObject) {
            JSONObject o = (JSONObject) node;
            if (key.equals("videoMetadata") ? o.optJSONObject(key) != null : o.optJSONArray(key) != null)
                return key.equals("videoMetadata") ? o.optJSONObject(key) : o;
            for (java.util.Iterator<String> k = o.keys(); k.hasNext(); ) {
                JSONObject r = obj(o.opt(k.next()), key);
                if (r != null) return r;
            }
        } else if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = obj(a.opt(i), key);
                if (r != null) return r;
            }
        }
        return null;
    }

    private static JSONObject shape(String id, String text, String nick, String user, String video, String cover,
            JSONArray pics) throws Exception {
        if (video.length() == 0 && pics.length() == 0) throw new Exception("medya yok");
        JSONObject d = new JSONObject().put("id", id).put("title", text).put("cover", cover).put("play", video)
                .put("author", new JSONObject().put("nickname", nick).put("unique_id", user));
        if (pics.length() > 0) d.put("images", pics);
        return d;
    }

    static volatile Context APP;

    /* Son care: gonderiyi gizli bir tarayicida acip video etiketindeki adresi okur.
       Yalnizca arka plan indirmesinden cagrilir (sayfa kopruyu beklerken calisamaz). */
    static String web(String url) throws Exception {
        return web(url, "(function(){var v=document.querySelector('video');"
                + "if(v){var s=v.currentSrc||v.src||'';if(s.indexOf('https://')===0)return s;v.muted=true;v.play();}"
                + "var b=document.querySelector('[aria-label=\"Play\"],.EmbeddedMediaImage,.Embed [role=button]');"
                + "if(b)b.click();return '';})()");
    }

    static String web(final String url, final String js) throws Exception {
        final Context c = APP;
        if (c == null) return "";
        final Handler main = new Handler(Looper.getMainLooper());
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final String[] found = { "" };
        final android.webkit.WebView[] view = { null };
        main.post(new Runnable() {
            public void run() {
                try {
                    final android.webkit.WebView w = new android.webkit.WebView(c);
                    view[0] = w;
                    w.getSettings().setJavaScriptEnabled(true);
                    w.getSettings().setDomStorageEnabled(true);
                    w.getSettings().setMediaPlaybackRequiresUserGesture(false);
                    w.getSettings().setUserAgentString("Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36");
                    w.setWebViewClient(new android.webkit.WebViewClient() {
                        @Override
                        public boolean shouldOverrideUrlLoading(android.webkit.WebView v, String u) {
                            return !u.startsWith("https://");   // uygulamayi acmaya calisan baglantilar
                        }
                    });
                    w.layout(0, 0, 1080, 1920);
                    w.loadUrl(url);
                    main.postDelayed(new Runnable() {
                        public void run() {
                            if (view[0] == null) return;
                            final Runnable again = this;
                            w.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
                                public void onReceiveValue(String value) {
                                    if (view[0] == null) return;
                                    try {
                                        String s = new JSONArray("[" + value + "]").optString(0);
                                        if (s.startsWith("https://")) {
                                            found[0] = s;
                                            done.countDown();
                                            return;
                                        }
                                    } catch (Exception ignored) {
                                    }
                                    main.postDelayed(again, 800);
                                }
                            });
                        }
                    }, 1500);
                } catch (Throwable e) {
                    done.countDown();
                }
            }
        });
        done.await(20, java.util.concurrent.TimeUnit.SECONDS);
        main.post(new Runnable() {
            public void run() {
                android.webkit.WebView w = view[0];
                view[0] = null;
                if (w != null) w.destroy();
            }
        });
        return found[0];
    }

    /* Normal cozum tutmazsa Instagram/Threads icin gizli tarayici denenir */
    private static JSONObject resolveOrWeb(String link) throws Exception {
        try {
            return resolve(link);
        } catch (Exception first) {
            String host = new URL(link).getHost().toLowerCase(java.util.Locale.ROOT);
            boolean threads = host.endsWith("threads.net") || host.endsWith("threads.com");
            if (isShare(link)) {
                String real = web(link, "location.pathname.indexOf('/post/')>0?location.origin+location.pathname:''");
                if (real.length() == 0) throw first;
                return resolveOrWeb(real);
            }
            if (host.endsWith("snapchat.com")) {
                // profil sayfasinda ilk video baska bir paylasim olabilir; yalnizca Spotlight adresinde dene
                String v = link.contains("/spotlight/") ? web(link) : "";
                if (v.length() == 0) throw first;
                return shape(Long.toString(1000000000L + (link.hashCode() & 0xffffffffL)), "", "", "", v, "", new JSONArray());
            }
            if (!threads && !host.endsWith("instagram.com")) throw first;
            String code = find(link, "/(?:p|reel|reels|tv|post|t)/([A-Za-z0-9_-]+)");
            if (code.length() == 0) code = find(http(link)[1], "/(?:p|reel|reels|tv|post|t)/([A-Za-z0-9_-]+)");
            if (code.length() == 0) throw first;
            String video = web(threads ? threadsEmbed(link, code)
                    : "https://www.instagram.com/p/" + code + "/embed/captioned/");
            if (video.length() == 0) video = web(threads ? threadsPost(link) : "https://www.instagram.com/reel/" + code + "/");
            if (video.length() == 0) throw first;
            return shape(code.replaceAll("\\W", ""), "", "", "", video, "", new JSONArray());
        }
    }

    static void download(Context c, String link, int nid, boolean all, AtomicBoolean stop) {
        try {
            DIAG.setLength(0);
            JSONObject d = resolveOrWeb(link);
            String id = d.optString("id", "" + System.currentTimeMillis()).replaceAll("\\W", "");
            JSONArray pics = d.optJSONArray("images");
            java.util.List<Long> ids = new java.util.ArrayList<Long>();
            boolean multi = pics != null && pics.length() > 1;
            if (stop.get()) return;
            // Bildirimler kapaliysa secim sorulamaz: hepsi iner
            if (multi && !all && (Build.VERSION.SDK_INT < 24 || manager(c).areNotificationsEnabled())) {
                ask(c, nid, pics.length(), link, stop);
                toast(c, pics.length() + " \u00f6\u011fe: bildirimden se\u00e7");
                return;
            }
            SharedPreferences sp = c.getSharedPreferences("webaa_share", 0);
            StringBuilder saved = new StringBuilder();
            sp.edit().remove("ids_" + nid).commit();
            java.util.Set<Integer> sel = SEL.remove(nid);
            int count = pics != null && pics.length() > 0 ? pics.length() : 1;
            for (int i = 0; i < count; i++) {
                if (sel != null && !sel.contains(i)) continue;
                String name, src, pic = null;
                if (pics != null && pics.length() > 0) {
                    src = pics.getString(i);
                    if (src.contains("#video=")) {
                        name = id + "_" + (i + 1) + ".mp4";
                        src = bare(src);
                    } else {
                        name = id + "_" + (i + 1) + ".jpg";
                        pic = src;
                    }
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
                        String ok = ids.size() > 1 ? ids.size() + " \u00f6\u011fe indirildi" : "Video indirildi";
                        notice(c, nid, ok, true);
                        toast(c, ok);
                    }
                    return;
                }
                int pct = known ? (int) (sum * 100 / ids.size()) : -1;
                if (pct != last) {
                    last = pct;
                    progress(c, nid, ids.size() > 1 ? "\u00d6\u011feler " + done + "/" + ids.size() : "Video indiriliyor\u2026", pct, stop);
                }
                Thread.sleep(500);
            }
        } catch (Exception e) {
            synchronized (stop) {
                if (stop.get()) return;
                manager(c).cancel(nid);
                String why = link.contains("threads.") || link.contains("instagram.") || link.contains("snapchat.")
                        ? "Video indirilemedi (" + e.getMessage() + ")" : "Video indirilemedi";
                if (!why.equals("Video indirilemedi") && report(c, link, String.valueOf(e)))
                    why += " - rapor: Download/Webaa";
                notice(c, nid, why, false);
                toast(c, why);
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
