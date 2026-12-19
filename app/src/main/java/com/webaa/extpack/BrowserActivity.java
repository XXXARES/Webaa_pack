package com.webaa.extpack;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Gercek uygulama ici tarayici: iframe engeli (ERR_BLOCKED_BY_RESPONSE) olmadan tum https sitelerini acar. */
public class BrowserActivity extends Activity {
    private WebView web;
    private TextView titleView;
    private TextView hostView;
    private ProgressBar bar;
    private String currentUrl = "";

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private String hostOf(String u) {
        try {
            String h = Uri.parse(u).getHost();
            if (h == null) return u == null ? "" : u;
            return h.startsWith("www.") ? h.substring(4) : h;
        } catch (Throwable e) {
            return u == null ? "" : u;
        }
    }

    private boolean safeHttp(String u) {
        if (u == null) return false;
        String s = u.trim().toLowerCase();
        return s.startsWith("https://") || s.startsWith("http://");
    }

    private void openExternal(String u) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private TextView barBtn(String label, String desc, int textColor) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setContentDescription(desc);
        b.setTextColor(textColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
        b.setLayoutParams(lp);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.TRANSPARENT);
        bg.setCornerRadius(dp(22));
        b.setBackground(bg);
        return b;
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String url = getIntent() != null ? getIntent().getStringExtra("url") : null;
        if (!safeHttp(url)) {
            finish();
            return;
        }
        currentUrl = url.trim();

        boolean dark = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int bgCol = dark ? Color.parseColor("#111618") : Color.parseColor("#FFFFFF");
        int barCol = dark ? Color.parseColor("#1A2124") : Color.parseColor("#F4F6F7");
        int fgCol = dark ? Color.parseColor("#EEF2F3") : Color.parseColor("#11181C");
        int subCol = dark ? Color.parseColor("#9BA6AC") : Color.parseColor("#5B6770");
        int accent = Color.parseColor("#0EA56B");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgCol);
        root.setFitsSystemWindows(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(barCol);
        top.setPadding(dp(4), dp(4), dp(4), dp(4));
        top.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        TextView closeBtn = barBtn("\u2715", "Kapat", fgCol);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        midLp.setMargins(dp(4), 0, dp(4), 0);
        mid.setLayoutParams(midLp);

        titleView = new TextView(this);
        titleView.setText(hostOf(currentUrl));
        titleView.setTextColor(fgCol);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);

        hostView = new TextView(this);
        hostView.setText(hostOf(currentUrl));
        hostView.setTextColor(subCol);
        hostView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hostView.setSingleLine(true);
        hostView.setEllipsize(TextUtils.TruncateAt.END);

        mid.addView(titleView);
        mid.addView(hostView);

        TextView reloadBtn = barBtn("\u21BB", "Yenile", fgCol);
        reloadBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (web != null) web.reload(); }
        });

        TextView extBtn = barBtn("\u2197", "Taray\u0131c\u0131da A\u00E7", fgCol);
        extBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openExternal(currentUrl); }
        });

        top.addView(closeBtn);
        top.addView(mid);
        top.addView(reloadBtn);
        top.addView(extBtn);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            bar.getProgressDrawable().setColorFilter(accent, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        web = new WebView(this);
        web.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        web.setBackgroundColor(bgCol);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        if (Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        try {
            String ua = s.getUserAgentString();
            if (ua != null) s.setUserAgentString(ua.replace("; wv)", ")").replace("Version/4.0 ", ""));
        } catch (Throwable ignored) {}
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(web, true);
        } catch (Throwable ignored) {}

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (bar != null) {
                    bar.setProgress(newProgress);
                    bar.setVisibility(newProgress >= 100 ? View.INVISIBLE : View.VISIBLE);
                }
            }
            @Override
            public void onReceivedTitle(WebView view, String title) {
                if (titleView != null && title != null && title.trim().length() > 0) {
                    titleView.setText(title.trim());
                }
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request != null ? request.getUrl() : null;
                if (u == null) return false;
                String str = u.toString();
                if (safeHttp(str)) {
                    currentUrl = str;
                    if (hostView != null) hostView.setText(hostOf(str));
                    return false;
                }
                openExternal(str);
                return true;
            }
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String urlStr) {
                if (safeHttp(urlStr)) {
                    currentUrl = urlStr;
                    if (hostView != null) hostView.setText(hostOf(urlStr));
                    return false;
                }
                openExternal(urlStr);
                return true;
            }
            @Override
            public void onPageFinished(WebView view, String urlStr) {
                if (urlStr != null && safeHttp(urlStr)) {
                    currentUrl = urlStr;
                    if (hostView != null) hostView.setText(hostOf(urlStr));
                }
            }
        });

        root.addView(top);
        root.addView(bar);
        root.addView(web);
        setContentView(root);
        web.loadUrl(currentUrl);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        try {
            if (web != null) {
                web.stopLoading();
                web.destroy();
                web = null;
            }
        } catch (Throwable ignored) {}
        super.onDestroy();
    }
}
