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
                        done.put(o);
                    } else if (st != DownloadManager.STATUS_FAILED) {
                        rest.put(o);
                    }
                }
                p.edit().putString("list", rest.toString()).commit();
            } catch (Exception ignored) { }
            return done.toString();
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

    @JavascriptInterface
    public void play(final String uri) {
        a.runOnUiThread(new Runnable() {
            public void run() {
                a.startActivity(new Intent(a, PlayerActivity.class).putExtra("uri", uri));
            }
        });
    }
}
