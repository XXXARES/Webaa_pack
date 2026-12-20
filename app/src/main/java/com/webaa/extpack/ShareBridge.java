package com.webaa.extpack;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.webkit.JavascriptInterface;
import org.json.JSONArray;
import org.json.JSONObject;

public class ShareBridge {
    private final Activity a;
    ShareBridge(Activity a) { this.a = a; }

    /* Baglantiyi cozer (CORS engeli olmadan); hata olursa bos doner. */
    @JavascriptInterface
    public String resolve(String link) {
        try {
            if (!ShareActivity.LINK.matcher(link).matches()) return "";
            return ShareActivity.resolve(link).toString();
        } catch (Exception e) {
            return "";
        }
    }

    /* Sayfa dosyayi cekemezse yerel indirme. */
    @JavascriptInterface
    public void dl(String link) {
        if (ShareActivity.LINK.matcher(link).matches())
            ShareActivity.start(a.getApplicationContext(), link, link.hashCode(), true);
    }

    /* Sayfada secilen ogeleri arka planda indirir. idx: "0,2,3" */
    @JavascriptInterface
    public void dlSel(String link, String idx) {
        if (!ShareActivity.LINK.matcher(link).matches()) return;
        java.util.Set<Integer> sel = new java.util.HashSet<Integer>();
        try {
            for (String s : idx.split(",")) sel.add(Integer.parseInt(s.trim()));
        } catch (NumberFormatException e) {
            return;
        }
        ShareActivity.SEL.put(link.hashCode(), sel);
        ShareActivity.start(a.getApplicationContext(), link, link.hashCode(), true);
    }

    /* Biten indirmeleri bir kez verir ve listeden siler. */
    @JavascriptInterface
    public String take() {
        synchronized (ShareActivity.class) {
            JSONArray done = new JSONArray(), rest = new JSONArray();
            try {
                SharedPreferences p = a.getSharedPreferences("webaa_share", 0);
                JSONArray all = new JSONArray(p.getString("list", "[]"));
                DownloadManager m = (DownloadManager) a.getSystemService(Context.DOWNLOAD_SERVICE);
                for (int i = 0; i < all.length(); i++) {
                    JSONObject o = all.getJSONObject(i);
                    int st = ShareActivity.status(a, o.getLong("dm"));
                    if (st == DownloadManager.STATUS_SUCCESSFUL) {
                        Uri u = m.getUriForDownloadedFile(o.getLong("dm"));
                        if (u == null) continue;
                        o.put("uri", u.toString());
                        try {
                            android.os.ParcelFileDescriptor fd = a.getContentResolver().openFileDescriptor(u, "r");
                            o.put("size", fd.getStatSize());
                            fd.close();
                        } catch (Exception ignored) { }
                        if (o.optString("id").endsWith(".mp4")) frame(u, o);
                        done.put(o);
                    } else if (st == DownloadManager.STATUS_FAILED) {
                        ShareActivity.logErr(a, o.optString("link"), "Video indirilemedi");
                    } else {
                        rest.put(o);
                    }
                }
                p.edit().putString("list", rest.toString()).commit();
            } catch (Exception ignored) { }
            return done.toString();
        }
    }


    /* Paylasim hatalarini bir kez verir ve listeden siler. */
    @JavascriptInterface
    public String takeLogs() {
        synchronized (ShareActivity.class) {
            try {
                SharedPreferences p = a.getSharedPreferences("webaa_share", 0);
                String out = p.getString("logs", "[]");
                p.edit().putString("logs", "[]").commit();
                return out;
            } catch (Exception ignored) { }
            return "[]";
        }
    }

    /* Onizleme resmi inen videonun kendisinden alinir (uzak kapak adresleri engellenebiliyor) */
    private void frame(Uri u, JSONObject o) {
        android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
        try {
            r.setDataSource(a, u);
            android.graphics.Bitmap b = r.getFrameAtTime(400000);
            if (b != null) {
                int h = Math.max(1, Math.min(400, 220 * b.getHeight() / b.getWidth()));
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                android.graphics.Bitmap.createScaledBitmap(b, 220, h, true)
                        .compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, out);
                o.put("th", "data:image/jpeg;base64,"
                        + android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP));
                o.put("cv", 1);
            }
            String d = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d != null) o.put("dur", Long.parseLong(d) / 1000);
        } catch (Exception ignored) {
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
            }
        }
    }

    /* Android 13+: bildirim iznini bir kez sorar (paylasim bildirimleri icin). */
    @JavascriptInterface
    public void askNotif() {
        a.runOnUiThread(new Runnable() {
            public void run() {
                try {
                    String p = "android.permission.POST_NOTIFICATIONS";
                    SharedPreferences s = a.getSharedPreferences("webaa_share", 0);
                    if (android.os.Build.VERSION.SDK_INT >= 33 && !s.getBoolean("asked", false)
                            && a.checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        s.edit().putBoolean("asked", true).apply();
                        a.requestPermissions(new String[] { p }, 5);
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    /* Inen dosyalari "sununla paylas" penceresiyle gonderir. uris: content:// adreslerinin JSON dizisi. */
    @JavascriptInterface
    public boolean share(String uris, String mime) {
        try {
            JSONArray list = new JSONArray(uris);
            java.util.ArrayList<Uri> out = new java.util.ArrayList<Uri>();
            for (int i = 0; i < list.length(); i++) {
                Uri u = Uri.parse(list.getString(i));
                if (!"content".equals(u.getScheme())) return false;
                a.getContentResolver().openFileDescriptor(u, "r").close();   // dosya silinmisse false
                out.add(u);
            }
            if (out.isEmpty()) return false;
            Intent send = new Intent(out.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND).setType(mime);
            if (out.size() > 1) send.putParcelableArrayListExtra(Intent.EXTRA_STREAM, out);
            else send.putExtra(Intent.EXTRA_STREAM, out.get(0));
            android.content.ClipData clip = android.content.ClipData.newRawUri("", out.get(0));
            for (int i = 1; i < out.size(); i++) clip.addItem(new android.content.ClipData.Item(out.get(i)));
            send.setClipData(clip);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(send, "Payla\u015f"));
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    @JavascriptInterface
    public void play(final String uri) {
        a.runOnUiThread(new Runnable() {
            public void run() {
                a.startActivity(new Intent(a, PlayerActivity.class).putExtra("uri", uri));
            }
        });
    }

    /* CORS engeline takilan baglantilarda dosya boyutunu (byte) doner. */
    @JavascriptInterface
    public long headSize(String url) {
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            h.setRequestMethod("HEAD");
            h.setConnectTimeout(6000);
            h.setReadTimeout(6000);
            h.setInstanceFollowRedirects(true);
            h.setRequestProperty("User-Agent", ShareActivity.MOBILE);
            long len = h.getContentLength();
            if (len > 0) return len;
            String cl = h.getHeaderField("Content-Length");
            return cl != null ? Long.parseLong(cl) : -1L;
        } catch (Throwable e) {
            return -1L;
        }
    }

    /* CORS engeline takilan medya dosyalarini uygulama icinde Base64 olarak indirir. */
    @JavascriptInterface
    public String fetchB64(String url) {
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            h.setConnectTimeout(10000);
            h.setReadTimeout(25000);
            h.setInstanceFollowRedirects(true);
            h.setRequestProperty("User-Agent", ShareActivity.MOBILE);
            java.io.InputStream in = h.getInputStream();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0 && out.size() < 47185920; ) out.write(buf, 0, n);
            in.close();
            return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }
}
