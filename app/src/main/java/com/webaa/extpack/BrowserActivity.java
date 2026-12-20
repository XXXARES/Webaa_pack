package com.webaa.extpack;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Uygulama ici tarayici: modern ust cubuk, gecmis ve paylas/kopyala/yenile/tarayicidan ac menusu. */
public class BrowserActivity extends Activity {
    private static final String PREF = "webaa_browser";
    private static final String KEY_HIST = "history";
    private static final int MENU_RELOAD = 1;
    private static final int MENU_OPEN_EXT = 2;
    private static final int MENU_COPY = 3;
    private static final int MENU_SHARE = 4;

    private WebView web;
    private View lockIcon;
    private TextView hostView;
    private ProgressBar bar;
    private String currentUrl = "";
    private String currentTitle = "";
    private boolean isDark = false;

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private float dpf(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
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
        String s = u.trim().toLowerCase(Locale.ROOT);
        return s.startsWith("https://") || s.startsWith("http://");
    }

    private void updateHeaderUrl(String u) {
        currentUrl = u;
        if (hostView != null) hostView.setText(hostOf(u));
        if (lockIcon != null) {
            boolean https = u != null && u.trim().toLowerCase(Locale.ROOT).startsWith("https://");
            lockIcon.setVisibility(https ? View.VISIBLE : View.GONE);
        }
    }

    private void openExternal(String u) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(u)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) { }
    }

    private void copyUrl(String u) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("url", u));
                Toast.makeText(this, "Bağlantı kopyalandı", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) { }
    }

    private void shareUrl(String u) {
        try {
            Intent s = new Intent(Intent.ACTION_SEND);
            s.setType("text/plain");
            s.putExtra(Intent.EXTRA_TEXT, u);
            startActivity(Intent.createChooser(s, "Şununla paylaş..."));
        } catch (Throwable ignored) { }
    }

    private void saveHistory(String u, String title) {
        if (!safeHttp(u)) return;
        try {
            SharedPreferences p = getSharedPreferences(PREF, 0);
            JSONArray old = new JSONArray(p.getString(KEY_HIST, "[]"));
            JSONArray out = new JSONArray();
            String cleanTitle = (title != null && title.trim().length() > 0) ? title.trim() : hostOf(u);
            out.put(new JSONObject()
                    .put("url", u)
                    .put("title", cleanTitle)
                    .put("ts", System.currentTimeMillis()));
            for (int i = 0; i < old.length() && out.length() < 50; i++) {
                JSONObject o = old.optJSONObject(i);
                if (o != null && !u.equals(o.optString("url"))) out.put(o);
            }
            p.edit().putString(KEY_HIST, out.toString()).apply();
        } catch (Throwable ignored) { }
    }

    private void showHistory() {
        try {
            final SharedPreferences p = getSharedPreferences(PREF, 0);
            final JSONArray arr = new JSONArray(p.getString(KEY_HIST, "[]"));
            int style = isDark ? android.R.style.Theme_DeviceDefault_Dialog_Alert : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert;
            AlertDialog.Builder b = new AlertDialog.Builder(this, style);
            b.setTitle("Geçmiş");
            if (arr.length() == 0) {
                b.setMessage("Henüz açılan bağlantı yok.");
                b.setPositiveButton("Tamam", null);
                b.show();
                return;
            }
            final String[] labels = new String[arr.length()];
            final String[] urls = new String[arr.length()];
            SimpleDateFormat df = new SimpleDateFormat("dd MMM HH:mm", new Locale("tr", "TR"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                String u = o != null ? o.optString("url") : "";
                String t = o != null ? o.optString("title") : "";
                long ts = o != null ? o.optLong("ts") : 0;
                urls[i] = u;
                String head = (t.length() > 0 && !t.equals(hostOf(u))) ? t : hostOf(u);
                labels[i] = head + "\n" + hostOf(u) + (ts > 0 ? "  •  " + df.format(new Date(ts)) : "");
            }
            b.setItems(labels, new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) {
                    if (which >= 0 && which < urls.length && safeHttp(urls[which]) && web != null) {
                        updateHeaderUrl(urls[which]);
                        web.loadUrl(urls[which]);
                    }
                }
            });
            b.setNeutralButton("Temizle", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface dialog, int which) {
                    p.edit().putString(KEY_HIST, "[]").apply();
                    Toast.makeText(BrowserActivity.this, "Geçmiş temizlendi", Toast.LENGTH_SHORT).show();
                }
            });
            b.setNegativeButton("Kapat", null);
            b.show();
        } catch (Throwable ignored) { }
    }

    private void showMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu menu = pm.getMenu();
        menu.add(0, MENU_RELOAD, 0, "Yenile");
        menu.add(0, MENU_OPEN_EXT, 1, "Tarayıcıdan Aç");
        menu.add(0, MENU_COPY, 2, "Bağlantıyı kopyala");
        menu.add(0, MENU_SHARE, 3, "Şununla paylaş...");
        pm.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            @Override
            public boolean onMenuItemClick(MenuItem item) {
                int id = item.getItemId();
                if (id == MENU_RELOAD) {
                    if (web != null) web.reload();
                    return true;
                } else if (id == MENU_OPEN_EXT) {
                    openExternal(currentUrl);
                    return true;
                } else if (id == MENU_COPY) {
                    copyUrl(currentUrl);
                    return true;
                } else if (id == MENU_SHARE) {
                    shareUrl(currentUrl);
                    return true;
                }
                return false;
            }
        });
        pm.show();
    }

    /** Kucuk cizim tabanli ikonlar (ek dosya/vektor gerektirmez, her cihazda keskin gorunur). */
    private View iconBtn(final int type, String desc, final int color) {
        View v = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas c) {
                super.onDraw(c);
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                p.setColor(color);
                if (type == 0) { // Kapat (X)
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dpf(2f));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    float r = dpf(7f);
                    c.drawLine(cx - r, cy - r, cx + r, cy + r, p);
                    c.drawLine(cx + r, cy - r, cx - r, cy + r, p);
                } else if (type == 1) { // Gecmis (saat)
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(dpf(1.8f));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    p.setStrokeJoin(Paint.Join.ROUND);
                    float r = dpf(8.5f);
                    c.drawCircle(cx, cy, r, p);
                    c.drawLine(cx, cy - dpf(4.2f), cx, cy, p);
                    c.drawLine(cx, cy, cx + dpf(3.2f), cy + dpf(2.2f), p);
                } else if (type == 2) { // Uc nokta (dikey)
                    p.setStyle(Paint.Style.FILL);
                    float dot = dpf(1.9f);
                    float gap = dpf(5.5f);
                    c.drawCircle(cx, cy - gap, dot, p);
                    c.drawCircle(cx, cy, dot, p);
                    c.drawCircle(cx, cy + gap, dot, p);
                }
            }
        };
        v.setContentDescription(desc);
        v.setClickable(true);
        v.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
        v.setLayoutParams(lp);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.TRANSPARENT);
        bg.setCornerRadius(dp(22));
        v.setBackground(bg);
        return v;
    }

    private View makeLockIcon(final int color) {
        View v = new View(this) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override
            protected void onDraw(Canvas c) {
                super.onDraw(c);
                float cx = getWidth() / 2f;
                float cy = getHeight() / 2f;
                p.setColor(color);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(dpf(1.3f));
                RectF sh = new RectF(cx - dpf(2.8f), cy - dpf(5.2f), cx + dpf(2.8f), cy - dpf(0.2f));
                c.drawArc(sh, 180, 180, false, p);
                p.setStyle(Paint.Style.FILL);
                RectF body = new RectF(cx - dpf(4.2f), cy - dpf(1.2f), cx + dpf(4.2f), cy + dpf(5.0f));
                c.drawRoundRect(body, dpf(1.5f), dpf(1.5f), p);
            }
        };
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lp.setMargins(0, 0, dp(4), 0);
        v.setLayoutParams(lp);
        return v;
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

        isDark = (getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        int bgCol = isDark ? Color.parseColor("#111315") : Color.parseColor("#FFFFFF");
        int barCol = isDark ? Color.parseColor("#16181A") : Color.parseColor("#F5F7F9");
        int divCol = isDark ? Color.parseColor("#262A2E") : Color.parseColor("#E2E6EA");
        int fgCol = isDark ? Color.parseColor("#F1F3F5") : Color.parseColor("#11181C");
        int subCol = isDark ? Color.parseColor("#9AA0A6") : Color.parseColor("#5B6770");
        int accent = Color.parseColor("#0EA56B");

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bgCol);
        root.setFitsSystemWindows(true);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(barCol);
        top.setPadding(dp(4), 0, dp(4), 0);
        top.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        View closeBtn = iconBtn(0, "Kapat", fgCol);
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        midLp.setMargins(dp(4), 0, dp(4), 0);
        mid.setLayoutParams(midLp);

        LinearLayout hostRow = new LinearLayout(this);
        hostRow.setOrientation(LinearLayout.HORIZONTAL);
        hostRow.setGravity(Gravity.CENTER);

        lockIcon = makeLockIcon(fgCol);
        lockIcon.setVisibility(currentUrl.toLowerCase(Locale.ROOT).startsWith("https://") ? View.VISIBLE : View.GONE);

        hostView = new TextView(this);
        hostView.setText(hostOf(currentUrl));
        hostView.setTextColor(fgCol);
        hostView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        hostView.setTypeface(Typeface.DEFAULT_BOLD);
        hostView.setSingleLine(true);
        hostView.setEllipsize(TextUtils.TruncateAt.END);
        hostView.setGravity(Gravity.CENTER);

        hostRow.addView(lockIcon);
        hostRow.addView(hostView);

        TextView brandView = new TextView(this);
        brandView.setText("Webaa");
        brandView.setTextColor(subCol);
        brandView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        brandView.setSingleLine(true);
        brandView.setGravity(Gravity.CENTER);

        mid.addView(hostRow);
        mid.addView(brandView);

        View histBtn = iconBtn(1, "Geçmiş", fgCol);
        histBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHistory(); }
        });

        final View moreBtn = iconBtn(2, "Menü", fgCol);
        moreBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMenu(moreBtn); }
        });

        top.addView(closeBtn);
        top.addView(mid);
        top.addView(histBtn);
        top.addView(moreBtn);

        View divider = new View(this);
        divider.setBackgroundColor(divCol);
        divider.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        if (Build.VERSION.SDK_INT >= 21) {
            bar.getProgressDrawable().setColorFilter(accent, android.graphics.PorterDuff.Mode.SRC_IN);
        }
        bar.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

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
                if (title != null && title.trim().length() > 0) {
                    currentTitle = title.trim();
                    saveHistory(currentUrl, currentTitle);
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
                    updateHeaderUrl(str);
                    return false;
                }
                openExternal(str);
                return true;
            }
            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String urlStr) {
                if (safeHttp(urlStr)) {
                    updateHeaderUrl(urlStr);
                    return false;
                }
                openExternal(urlStr);
                return true;
            }
            @Override
            public void onPageFinished(WebView view, String urlStr) {
                if (urlStr != null && safeHttp(urlStr)) {
                    updateHeaderUrl(urlStr);
                    String t = view != null ? view.getTitle() : currentTitle;
                    saveHistory(urlStr, t);
                }
            }
        });

        root.addView(top);
        root.addView(divider);
        root.addView(bar);
        root.addView(web);
        setContentView(root);
        saveHistory(currentUrl, "");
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
