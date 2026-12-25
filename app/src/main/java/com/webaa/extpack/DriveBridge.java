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

    @JavascriptInterface public String account() { return saved(); }

    @JavascriptInterface public void token(final String old) {
        a.runOnUiThread(() -> {
            if (old.length() > 0) AccountManager.get(a).invalidateAuthToken("com.google", old);
            if (saved().length() > 0) { fetch(saved()); return; }
            Picker p = new Picker();
            a.getFragmentManager().beginTransaction().add(p, "webaaDrive").commitAllowingStateLoss();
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
            if (current != null && act != null) {
                if (n == null) current.send("", "Hesap se\u00e7ilmedi");
                else { act.getSharedPreferences("webaa", 0).edit().putString("drvAcc", n).apply(); current.fetch(n); }
            }
            getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        }
    }
}
