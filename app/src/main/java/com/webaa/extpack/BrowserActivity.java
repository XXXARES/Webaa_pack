package com.webaa.extpack;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.ContextThemeWrapper;
import android.widget.FrameLayout;
import android.widget.PopupMenu;
import android.widget.Toast;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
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

import java.util.ArrayList;

/** Gercek uygulama ici tarayici: iframe engeli (ERR_BLOCKED_BY_RESPONSE) olmadan tum https sitelerini acar. */
public class BrowserActivity extends Activity {
    private WebView web;
    private TextView hostView;
    private View lockView;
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

    /** 0: kapat, 1: gecmis (saat), 2: menu (uc nokta), 3: kilit */
    private View icon(final int type, final int color, String desc) {
        View v = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas c) {
                float u = Math.min(getWidth(), getHeight()), x = getWidth() / 2f, y = getHeight() / 2f;
                p.setColor(color);
                p.setStrokeWidth(dp(2));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStyle(Paint.Style.STROKE);
                if (type == 0) {
                    float r = u * 0.16f;
                    c.drawLine(x - r, y - r, x + r, y + r, p);
                    c.drawLine(x - r, y + r, x + r, y - r, p);
                } else if (type == 1) {
                    c.drawCircle(x, y, u * 0.22f, p);
                    c.drawLine(x, y, x, y - u * 0.12f, p);
                    c.drawLine(x, y, x + u * 0.09f, y + u * 0.06f, p);
                } else if (type == 2) {
                    p.setStyle(Paint.Style.FILL);
                    for (int i = -1; i <= 1; i++) c.drawCircle(x, y + i * u * 0.16f, u * 0.05f, p);
                } else {
                    c.drawArc(new RectF(x - u * 0.22f, y - u * 0.45f, x + u * 0.22f, y + u * 0.1f), 180, 180, false, p);
                    c.drawLine(x - u * 0.22f, y - u * 0.18f, x - u * 0.22f, y, p);
                    c.drawLine(x + u * 0.22f, y - u * 0.18f, x + u * 0.22f, y, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawRoundRect(new RectF(x - u * 0.34f, y - u * 0.05f, x + u * 0.34f, y + u * 0.42f), dp(1), dp(1), p);
                }
            }
        };
        v.setContentDescription(desc);
        return v;
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("webaa_browser", MODE_PRIVATE);
    }

    private ArrayList<String> history() {
        ArrayList<String> list = new ArrayList<String>();
        for (String u : prefs().getString("history", "").split("\n")) if (u.length() > 0) list.add(u);
        return list;
    }

    private void remember(String u) {
        if (!safeHttp(u)) return;
        ArrayList<String> list = history();
        list.remove(u);
        list.add(0, u);
        while (list.size() > 50) list.remove(list.size() - 1);
        prefs().edit().putString("history", TextUtils.join("\n", list)).apply();
    }

    private void show(String u) {
        if (!safeHttp(u)) return;
        currentUrl = u;
        hostView.setText(hostOf(u));
        lockView.setVisibility(u.startsWith("https:") ? View.VISIBLE : View.GONE);
    }

    private void showHistory(Context themed) {
        final ArrayList<String> list = history();
        AlertDialog.Builder b = new AlertDialog.Builder(themed).setTitle("Arama ge\u00e7mi\u015fi").setNegativeButton("Kapat", null);
        if (list.isEmpty()) {
            b.setMessage("Hen\u00fcz ge\u00e7mi\u015f yok.");
        } else {
            b.setItems(list.toArray(new String[0]), (d, i) -> web.loadUrl(list.get(i)));
            b.setNeutralButton("Temizle", (d, i) -> prefs().edit().remove("history").apply());
        }
        b.show();
    }

    private void openInBrowser() {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            Intent only = new Intent(Intent.ACTION_VIEW, Uri.parse("http://")).addCategory(Intent.CATEGORY_BROWSABLE);
            i.setSelector(only);
            startActivity(i);
        } catch (Throwable e) {
            openExternal(currentUrl);
        }
    }

    private void showMenu(Context themed, View anchor) {
        PopupMenu m = new PopupMenu(themed, anchor);
        m.getMenu().add(0, 1, 0, "Yenile");
        m.getMenu().add(0, 2, 1, "Taray\u0131c\u0131da A\u00e7");
        m.getMenu().add(0, 3, 2, "Ba\u011flant\u0131y\u0131 kopyala");
        m.getMenu().add(0, 4, 3, "\u015eununla payla\u015f\u2026");
        m.setOnMenuItemClickListener(item -> {
            int id = item.getItemId();
            if (id == 1) {
                web.reload();
            } else if (id == 2) {
                openInBrowser();
            } else if (id == 3) {
                ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cb.setPrimaryClip(ClipData.newPlainText("link", currentUrl));
                Toast.makeText(this, "Ba\u011flant\u0131 kopyaland\u0131", Toast.LENGTH_SHORT).show();
            } else {
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, currentUrl);
                startActivity(Intent.createChooser(send, "\u015eununla payla\u015f"));
            }
            return true;
        });
        m.show();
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
        int barCol = bgCol;
        int fgCol = dark ? Color.parseColor("#EEF2F3") : Color.parseColor("#11181C");
        int subCol = dark ? Color.parseColor("#9BA6AC") : Color.parseColor("#5B6770");
        int accent = Color.parseColor("#0EA56B");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgCol);
        root.setFitsSystemWindows(true);

        final Context themed = new ContextThemeWrapper(this, dark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);

        FrameLayout top = new FrameLayout(this);
        top.setBackgroundColor(barCol);
        top.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60)));

        View closeBtn = icon(0, fgCol, "Kapat");
        closeBtn.setOnClickListener(v -> finish());
        top.addView(closeBtn, new FrameLayout.LayoutParams(dp(56), dp(60), Gravity.START));

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);

        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER);
        lockView = icon(3, fgCol, "G\u00fcvenli ba\u011flant\u0131");
        line.addView(lockView, new LinearLayout.LayoutParams(dp(14), dp(16)));

        hostView = new TextView(this);
        hostView.setTextColor(fgCol);
        hostView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        hostView.setTypeface(Typeface.DEFAULT_BOLD);
        hostView.setSingleLine(true);
        hostView.setEllipsize(TextUtils.TruncateAt.END);
        hostView.setPadding(dp(5), 0, 0, 0);
        line.addView(hostView);

        TextView appView = new TextView(this);
        appView.setText(getApplicationInfo().loadLabel(getPackageManager()));
        appView.setTextColor(subCol);
        appView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        appView.setGravity(Gravity.CENTER);
        appView.setSingleLine(true);

        mid.addView(line);
        mid.addView(appView);
        FrameLayout.LayoutParams midLp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(60));
        midLp.setMargins(dp(100), 0, dp(100), 0);
        top.addView(mid, midLp);

        LinearLayout right = new LinearLayout(this);
        View histBtn = icon(1, fgCol, "Arama ge\u00e7mi\u015fi");
        histBtn.setOnClickListener(v -> showHistory(themed));
        View menuBtn = icon(2, fgCol, "Men\u00fc");
        menuBtn.setOnClickListener(v -> showMenu(themed, v));
        right.addView(histBtn, new LinearLayout.LayoutParams(dp(48), dp(60)));
        right.addView(menuBtn, new LinearLayout.LayoutParams(dp(48), dp(60)));
        top.addView(right, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(60), Gravity.END));
        show(currentUrl);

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
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request != null ? request.getUrl() : null;
                if (u == null) return false;
                String str = u.toString();
                if (safeHttp(str)) {
                    show(str);
                    return false;
                }
                openExternal(str);
                return true;
            }
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String urlStr) {
                if (safeHttp(urlStr)) {
                    show(urlStr);
                    return false;
                }
                openExternal(urlStr);
                return true;
            }
            @Override
            public void onPageFinished(WebView view, String urlStr) {
                remember(urlStr);
                if (urlStr != null && safeHttp(urlStr)) {
                    show(urlStr);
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
