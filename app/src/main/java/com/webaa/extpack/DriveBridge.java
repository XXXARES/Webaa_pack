package com.webaa.extpack;

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.Fragment;
import android.content.Intent;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import org.json.JSONObject;

public class DriveBridge {
    private final Activity a;
    private final WebView w;
    static DriveBridge current;
    DriveBridge(Activity a, WebView w) { this.a = a; this.w = w; current = this; }

    private String saved() { return a.getSharedPreferences("webaa", 0).getString("drvAcc", ""); }

    void send(String t, String e) {
        final String js = "window.__drv&&__drv(" + JSONObject.quote(t) + "," + JSONObject.quote(e) + ")";
        a.runOnUiThread(() -> w.evaluateJavascript(js, null));
    }

    void fetch(String name) {
        AccountManager.get(a).getAuthToken(new Account(name, "com.google"),
            "oauth2:https://www.googleapis.com/auth/drive.appdata", (Bundle) null, a, f -> {
                try { send(f.getResult().getString(AccountManager.KEY_AUTHTOKEN, ""), ""); }
                catch (Exception e) { send("", String.valueOf(e.getMessage())); }
            }, null);
    }

    @JavascriptInterface public void notify(String title, String text, int pct, boolean busy, String cancel) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        if (android.os.Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 7302); return;
        }
        listen();
        android.app.NotificationManager nm = (android.app.NotificationManager) a.getSystemService("notification");
        nm.createNotificationChannel(new android.app.NotificationChannel("webaa_backup", "Webaa Backup", 2));
        android.app.Notification.Builder b = new android.app.Notification.Builder(a, "webaa_backup")
            .setContentTitle(title).setContentText(text)
            .setOngoing(busy).setOnlyAlertOnce(true).setAutoCancel(!busy);
        // Yukleme surerken hareketli ok, bitince uygulamanin kendi durum cubugu simgesi
        if (busy) b.setSmallIcon(android.R.drawable.stat_sys_upload);
        else b.setSmallIcon(ExtNotif.statIcon(a, a.getApplicationInfo().icon));
        // Dokununca uygulama Yedekleme ekraninda acilir
        Intent open = new Intent(a, OpenActivity.class).putExtra("backup", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        b.setContentIntent(android.app.PendingIntent.getActivity(a, 7303, open,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE));
        if (busy) {
            b.setProgress(100, Math.max(pct, 0), pct < 0);
            Intent i = new Intent(a.getPackageName() + ".BACKUP_CANCEL").setPackage(a.getPackageName());
            b.addAction(new android.app.Notification.Action.Builder((android.graphics.drawable.Icon) null, cancel,
                android.app.PendingIntent.getBroadcast(a, 7304, i, android.app.PendingIntent.FLAG_IMMUTABLE)).build());
        }
        nm.notify(7305, b.build());
    }

    private static boolean pendingOpen;

    static void openBackup() {
        pendingOpen = true;
        final DriveBridge c = current;
        if (c != null) c.a.runOnUiThread(() -> c.w.evaluateJavascript("window.__openBk&&__openBk()", null));
    }

    /* Bildirime dokunuldu mu: sayfa bir kez okur (uygulama kapaliyken dokunulduysa acilista) */
    @JavascriptInterface public boolean takeOpen() {
        boolean p = pendingOpen;
        pendingOpen = false;
        return p;
    }

    @JavascriptInterface public void clearNotify() {
        ((android.app.NotificationManager) a.getSystemService("notification")).cancel(7305);
    }

    private static boolean listening;
    private void listen() {
        if (listening) return;
        listening = true;
        android.content.BroadcastReceiver r = new android.content.BroadcastReceiver() {
            @Override public void onReceive(android.content.Context c, Intent i) {
                if (current != null) current.a.runOnUiThread(() -> current.w.evaluateJavascript("window.__drvCancel&&__drvCancel()", null));
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(a.getPackageName() + ".BACKUP_CANCEL");
        if (android.os.Build.VERSION.SDK_INT >= 33) a.getApplicationContext().registerReceiver(r, f, 4);
        else a.getApplicationContext().registerReceiver(r, f);
    }

    /* Play'de yayınla: Google ile giriş. Yedekleme hesabından ayrı saklanır. */
    static final String PLAY_SCOPE = "oauth2:https://www.googleapis.com/auth/androidpublisher https://www.googleapis.com/auth/playdeveloperreporting";

    void sendPlay(String t, String e) {
        final String js = "window.__play&&__play(" + JSONObject.quote(t) + "," + JSONObject.quote(e) + ")";
        a.runOnUiThread(() -> w.evaluateJavascript(js, null));
    }

    /* Önbellekteki anahtarın süresi dolmuş olabilir: ilk alınan geçersiz sayılıp tazesi istenir. */
    void fetchPlay(String name, boolean fresh) {
        AccountManager.get(a).getAuthToken(new Account(name, "com.google"), PLAY_SCOPE, (Bundle) null, a, f -> {
            try {
                String t = f.getResult().getString(AccountManager.KEY_AUTHTOKEN, "");
                if (!fresh) { AccountManager.get(a).invalidateAuthToken("com.google", t); fetchPlay(name, true); return; }
                a.getSharedPreferences("webaa", 0).edit().putString("playAcc", name).apply();
                sendPlay(t, "");
            } catch (android.accounts.OperationCanceledException e) { sendPlay("", "cancel"); }
            catch (Exception e) { sendPlay("", String.valueOf(e.getMessage())); }
        }, null);
    }

    @JavascriptInterface public String playAccount() { return a.getSharedPreferences("webaa", 0).getString("playAcc", ""); }

    @JavascriptInterface public void playSignOut() { a.getSharedPreferences("webaa", 0).edit().remove("playAcc").apply(); }

    @JavascriptInterface public void playToken(final boolean choose) {
        a.runOnUiThread(() -> {
            if (!choose && playAccount().length() > 0) { fetchPlay(playAccount(), false); return; }
            Picker p = new Picker();
            Bundle args = new Bundle();
            args.putBoolean("play", true);
            p.setArguments(args);
            a.getFragmentManager().beginTransaction().add(p, "webaaPlay").commitAllowingStateLoss();
        });
    }

    @JavascriptInterface public void change() { a.runOnUiThread(this::pick); }

    private void pick() { a.getFragmentManager().beginTransaction().add(new Picker(), "webaaDrive").commitAllowingStateLoss(); }

    @JavascriptInterface public String account() { return saved(); }

    @JavascriptInterface public void token(final String old) {
        a.runOnUiThread(() -> {
            if (old.length() > 0) AccountManager.get(a).invalidateAuthToken("com.google", old);
            if (saved().length() > 0) { fetch(saved()); return; }
            pick();
        });
    }

    public static class Picker extends Fragment {
        @Override public void onCreate(Bundle b) {
            super.onCreate(b);
            if (b == null) startActivityForResult(AccountManager.newChooseAccountIntent(null, null,
                new String[]{"com.google"}, null, null, null, null), 7301);
        }
        @Override public void onActivityResult(int rq, int rs, Intent d) {
            String n = d == null ? null : d.getStringExtra(AccountManager.KEY_ACCOUNT_NAME);
            Activity act = getActivity();
            boolean play = getArguments() != null && getArguments().getBoolean("play");
            if (current != null && act != null && play) {
                if (n == null) current.sendPlay("", "cancel"); else current.fetchPlay(n, false);
            } else if (current != null && act != null) {
                if (n == null) current.send("", "Hesap se\u00e7ilmedi");
                else { act.getSharedPreferences("webaa", 0).edit().putString("drvAcc", n).apply(); current.fetch(n); }
            }
            getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        }
    }
}
