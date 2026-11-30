package com.darslab.app;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.core.content.FileProvider;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Darslab: shows https://darslab.com/ as an app. The site does everything (lessons, quizzes, sign-in, cabinet);
 * this class gives it a window, the Back button, and the few things a page view lacks compared with a browser:
 * read-aloud voices, printing, sharing, links that open other apps. It also keeps ads and the buy pages out of the app.
 */
public class MainActivity extends Activity {
    private static final String HOST = "darslab.com";
    private static final String START = "https://" + HOST + "/?app=android";
    private static final String OFFLINE = "file:///android_asset/offline.html";
    private static final int INK = 0xFF1C2340;

    private WebView web;
    private WebView popup;                              // a link the page opens "in a new tab"
    private FrameLayout root;
    private ProgressBar bar;
    private View fullView;                              // a video shown full screen by the page
    private WebChromeClient.CustomViewCallback fullCb;
    private String helper = "";                         // assets/app.js
    private boolean helperAtStart;                      // true when the page view runs it before the page's scripts
    private String failedUrl;

    // Top bar: home, accessibility, language, login. Bottom bar: Learn, Watch, Test, Skills.
    // Labels follow the language of the page; Watch shows on the Uzbekistan site only.
    private static final int TAB_ON = 0xFFF5B400, TAB_OFF = 0xFFA3ABCB;
    private static final int[] TAB_ICONS = {R.drawable.tab_learn, R.drawable.tab_video, R.drawable.tab_test, R.drawable.tab_skills};
    private static final String[][] TAB_TEXT = {       // uz, en, ru, ar
            {"O‘rganish", "Learn", "Учёба", "تعلّم"},
            {"Tomosha", "Watch", "Видео", "شاهد"},
            {"Test", "Test", "Тесты", "اختبار"},
            {"Ko‘nikmalar", "Skills", "Навыки", "مهارات"}};
    private static final String[][] LEARN_TEXT = {     // what Learn offers: school "/", Cambridge, language courses, the Journey
            {"Maktab", "School", "Школа", "المدرسة"},
            {"Cambridge", "Cambridge", "Cambridge", "Cambridge"},
            {"Til kurslari", "Language courses", "Языковые курсы", "دورات اللغات"},
            {"Ipak yo‘li sayohati", "Silk Road Journey", "Путешествие по Шёлковому пути", ""}};
    private static final String[][] TOP_TEXT = {       // spoken names of the top buttons (screen readers)
            {"Bosh sahifa", "Home", "Главная", "الرئيسية"},
            {"Maxsus imkoniyatlar", "Accessibility", "Специальные возможности", "إمكانية الوصول"},
            {"Til", "Language", "Язык", "اللغة"},
            {"Kabinet", "Cabinet", "Кабинет", "حسابي"}};
    private LinearLayout tabs, top;
    private final LinearLayout[] tabView = new LinearLayout[4];
    private ImageView topHome, topA11y, topMe;
    private TextView topLang;
    private String lang = "uz";                         // language of the page on screen
    private boolean uzSite = true;                      // false on the Egypt and India sites
    private boolean keyboardUp;

    // opening animation (assets/splash.html) with a short chime (res/raw/open.ogg), on a fresh start only
    private static final int SPLASH_MIN_MS = 2300, SPLASH_MAX_MS = 7000;
    private WebView splash;
    private boolean splashTimeUp, pageShown;
    private MediaPlayer chime;

    // read-aloud
    private final Object ttsLock = new Object();
    private TextToSpeech tts;
    private boolean ttsStarted, ttsReady, ttsFailed;
    private String ttsLangs = "[]";
    private final List<Object[]> ttsWaiting = new ArrayList<>();

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        root = new FrameLayout(this);
        root.setBackgroundColor(INK);
        LinearLayout col = new LinearLayout(this);       // top bar, the page, bottom bar
        col.setOrientation(LinearLayout.VERTICAL);
        FrameLayout page = new FrameLayout(this);
        web = new WebView(this);
        web.setBackgroundColor(0xFFFFFFFF);
        page.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        page.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
        buildTop();
        col.addView(top, 0, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50)));
        col.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        buildTabs();
        col.addView(tabs, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        // Android 15+ draws apps under the status and navigation bars: keep the page clear of them and of the keyboard.
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets s = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(s.left, s.top, s.right, s.bottom);
                keyboardUp = in.isVisible(WindowInsets.Type.ime());
                showTabs();
            } else {
                v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            }
            return in;
        });

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setSupportZoom(false);
        s.setAllowFileAccess(false);
        s.setSupportMultipleWindows(true);              // so "new tab" links reach onCreateWindow instead of replacing the page
        s.setUserAgentString(s.getUserAgentString() + " DarslabApp/1.0");
        CookieManager.getInstance().setAcceptCookie(true);   // the sign-in is a cookie of darslab.com

        web.addJavascriptInterface(new Bridge(), "DarslabApp");
        helper = readAsset("app.js");
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                Set<String> ours = new HashSet<>(Arrays.asList("https://" + HOST, "https://www." + HOST));
                WebViewCompat.addDocumentStartJavaScript(web, helper, ours);
                helperAtStart = true;
            }
        } catch (Exception e) { helperAtStart = false; }

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (isShop(u)) return true;             // buying is not offered inside the app
                if (isOurs(u)) return false;
                openOutside(u);
                return true;                            // nothing outside darslab.com opens inside the app
            }
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (isAd(r.getUrl())) return new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
                return null;
            }
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) { lateHelper(url); }
            @Override
            public void onPageFinished(WebView v, String url) { lateHelper(url); }
            @Override
            public void onPageCommitVisible(WebView v, String url) { pageShown = true; endSplash(); }
            @Override
            public void doUpdateVisitedHistory(WebView v, String url, boolean reload) { where(url); }
            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) { failedUrl = r.getUrl().toString(); v.loadUrl(OFFLINE); pageShown = true; endSplash(); }
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                bar.setProgress(p);
                bar.setVisibility(p >= 100 ? View.GONE : View.VISIBLE);
            }
            @Override
            public void onShowCustomView(View view, CustomViewCallback cb) {
                if (fullView != null) { cb.onCustomViewHidden(); return; }
                fullView = view; fullCb = cb;
                root.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                web.setVisibility(View.GONE);
                bars(false);
                showTabs();
            }
            @Override
            public void onHideCustomView() { leaveFull(); }
            @Override
            public boolean onCreateWindow(WebView view, boolean dialog, boolean userGesture, Message msg) {
                if (!userGesture) return false;
                dropPopup();
                final WebView tmp = new WebView(MainActivity.this);
                popup = tmp;
                tmp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { if (popup == v) hop(r.getUrl()); return true; }
                    @Override
                    public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                        if (popup == v && url != null && !url.startsWith("about:")) { v.stopLoading(); hop(Uri.parse(url)); }
                    }
                });
                tmp.setWebChromeClient(new WebChromeClient() {
                    @Override
                    public void onCloseWindow(WebView w) { dropPopup(); }
                });
                ((WebView.WebViewTransport) msg.obj).setWebView(tmp);
                msg.sendToTarget();
                return true;
            }
        });

        if (saved != null && web.restoreState(saved) != null) { /* restored */ } else { web.loadUrl(START); showSplash(); }
        web.requestFocus();
    }

    // ---- top and bottom bars ----

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private int li() { return "en".equals(lang) ? 1 : "ru".equals(lang) ? 2 : "ar".equals(lang) ? 3 : 0; }

    private String site(String path) { return "https://" + HOST + path; }

    private void ripple(View v) {
        TypedValue t = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, t, true);
        if (t.resourceId != 0) v.setBackgroundResource(t.resourceId);
        v.setClickable(true); v.setFocusable(true);
    }

    private ImageView topIcon(int res) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        v.setPadding(dp(12), dp(13), dp(12), dp(13));
        ripple(v);
        return v;
    }

    private void buildTop() {
        top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setBackgroundColor(INK);
        top.setPadding(dp(4), 0, dp(4), 0);
        topHome = topIcon(R.drawable.tab_home);
        topHome.setOnClickListener(v -> web.loadUrl(START));
        top.addView(topHome, new LinearLayout.LayoutParams(dp(48), dp(50)));
        TextView name = new TextView(this);
        name.setText("Darslab");
        name.setTextColor(0xFFFFFFFF);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setOnClickListener(v -> web.loadUrl(START));
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        topA11y = topIcon(R.drawable.top_a11y);
        topA11y.setOnClickListener(v -> web.evaluateJavascript("(function(){var b=document.getElementById('a11y-btn');if(b)b.click()})()", null));
        top.addView(topA11y, new LinearLayout.LayoutParams(dp(48), dp(50)));
        topLang = new TextView(this);
        topLang.setTextColor(0xFFFFFFFF);
        topLang.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        topLang.setTypeface(Typeface.DEFAULT_BOLD);
        topLang.setGravity(Gravity.CENTER);
        ripple(topLang);
        topLang.setOnClickListener(v -> pickLanguage());
        top.addView(topLang, new LinearLayout.LayoutParams(dp(48), dp(50)));
        topMe = topIcon(R.drawable.tab_cabinet);
        topMe.setOnClickListener(v -> web.loadUrl(site("/" + lang + "/kabinet.html")));
        top.addView(topMe, new LinearLayout.LayoutParams(dp(48), dp(50)));
    }

    /** The languages this page exists in, taken from the page's own language menu; choosing one presses that menu's link. */
    private void pickLanguage() {
        String find = "(function(){var o=[],seen={};window.__dlL=[];[].slice.call(document.querySelectorAll('a[hreflang][href]')).forEach(function(x){"
                + "if(seen[x.href])return;seen[x.href]=1;var c=x.querySelector('.code'),t=(x.textContent||'').replace(/\\s+/g,' ').trim();"
                + "if(c){var k=c.textContent.trim();t=t.slice(k.length).trim()+' ('+k+')'}if(!t)return;window.__dlL.push(x);o.push(t)});return JSON.stringify(o)})()";
        web.evaluateJavascript(find, v -> {
            PopupMenu m = new PopupMenu(this, topLang);
            int n = 0;
            try {
                Object inner = new JSONTokener(v == null ? "null" : v).nextValue();
                if (inner instanceof String) {
                    JSONArray a = new JSONArray((String) inner);
                    for (; n < a.length() && n < 12; n++) m.getMenu().add(0, n, n, a.getString(n));
                }
            } catch (Exception e) { n = 0; m.getMenu().clear(); }
            final boolean fromPage = n > 0;
            if (!fromPage) {                            // a page without a language menu: offer the three home pages
                m.getMenu().add(0, 0, 0, "O‘zbekcha (UZ)"); m.getMenu().add(0, 1, 1, "Русский (RU)"); m.getMenu().add(0, 2, 2, "English (EN)");
            }
            m.setOnMenuItemClickListener(it -> {
                int i = it.getItemId();
                if (fromPage) web.evaluateJavascript("window.__dlL&&__dlL[" + i + "]&&__dlL[" + i + "].click()", null);
                else web.loadUrl(site(i == 0 ? "/uz/" : i == 1 ? "/ru/" : "/en/"));
                return true;
            });
            m.show();
        });
    }

    private void buildTabs() {
        tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(INK);
        for (int i = 0; i < 4; i++) {
            final int n = i;
            LinearLayout t = new LinearLayout(this);
            t.setOrientation(LinearLayout.VERTICAL);
            t.setGravity(Gravity.CENTER);
            ripple(t);
            ImageView ic = new ImageView(this);
            ic.setImageResource(TAB_ICONS[i]);
            t.addView(ic, new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView tx = new TextView(this);
            tx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tx.setSingleLine(true);
            tx.setPadding(0, dp(3), 0, 0);
            t.addView(tx, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            t.setOnClickListener(v -> openTab(n));
            tabView[i] = t;
            tabs.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        }
        paint(0, false);
    }

    private void openTab(int n) {
        if (n == 0) {                                   // Learn: school and the other ways to learn
            PopupMenu m = new PopupMenu(this, tabView[0]);
            int l = li();
            for (int i = 0; i < LEARN_TEXT.length; i++)
                if (i != 3 || (uzSite && l != 3)) m.getMenu().add(0, i, i, LEARN_TEXT[i][l]);   // the Journey is on the Uzbekistan site only
            m.setOnMenuItemClickListener(it -> {
                int i = it.getItemId();
                web.loadUrl(i == 0 ? START : site(i == 1 ? "/en/cambridge/" : "/" + lang + (i == 2 ? "/languages/" : "/sayohat/")));
                return true;
            });
            m.show();
        }
        else if (n == 1) web.loadUrl(site("/tv/"));     // Watch: lesson videos
        else if (n == 3) web.loadUrl(site("/" + ("ar".equals(lang) ? "en" : lang) + "/life/"));   // Skills: life skills
        else {                                          // Test: exam preparation
            PopupMenu m = new PopupMenu(this, tabView[2]);
            final boolean dtm = uzSite && ("uz".equals(lang) || "ru".equals(lang));   // DTM exists in Uzbek and Russian
            if (dtm) m.getMenu().add(0, 0, 0, "DTM");
            m.getMenu().add(0, 1, 1, "SAT");
            m.getMenu().add(0, 2, 2, "IELTS");
            m.setOnMenuItemClickListener(it -> {
                int i = it.getItemId();
                web.loadUrl(site(i == 0 ? "/" + lang + "/dtm/" : i == 1 ? "/en/sat/" : "/en/ielts/"));
                return true;
            });
            m.show();
        }
    }

    /** Labels in the page's language, the open section in yellow. on = -1: no section of the bottom bar is open. */
    private void paint(int on, boolean cabinet) {
        int l = li();
        int dir = l == 3 ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        tabs.setLayoutDirection(dir); top.setLayoutDirection(dir);
        for (int i = 0; i < 4; i++) {
            int c = i == on ? TAB_ON : TAB_OFF;
            ((ImageView) tabView[i].getChildAt(0)).setImageTintList(ColorStateList.valueOf(c));
            TextView tx = (TextView) tabView[i].getChildAt(1);
            tx.setText(TAB_TEXT[i][l]); tx.setTextColor(c);
            tabView[i].setContentDescription(TAB_TEXT[i][l]);
        }
        tabView[1].setVisibility(uzSite ? View.VISIBLE : View.GONE);
        topHome.setContentDescription(TOP_TEXT[0][l]); topA11y.setContentDescription(TOP_TEXT[1][l]);
        topLang.setContentDescription(TOP_TEXT[2][l]); topMe.setContentDescription(TOP_TEXT[3][l]);
        topLang.setText(lang.toUpperCase(Locale.ROOT));
        topMe.setImageTintList(ColorStateList.valueOf(cabinet ? TAB_ON : 0xFFFFFFFF));
    }

    /** The bottom bar hides while a video is full screen and while the keyboard is up. */
    private void showTabs() {
        if (tabs != null) tabs.setVisibility(fullView != null || keyboardUp ? View.GONE : View.VISIBLE);
    }

    /** Called for every page: works out the language, the country site and which section is open. */
    private void where(String url) {
        if (url == null) return;
        Uri u = Uri.parse(url);
        if (!isOurs(u)) return;
        String p = u.getPath() == null ? "/" : u.getPath();
        if (p.startsWith("/eg/") || p.startsWith("/in/") || p.startsWith("/ar/")) uzSite = false;
        else if (p.startsWith("/uz/") || p.startsWith("/ru/") || p.startsWith("/tv/") || p.equals("/en/") || p.matches("^/en/\\d.*")) uzSite = true;
        String[] seg = p.split("/");
        String a = seg.length > 1 ? seg[1] : "", b = seg.length > 2 ? seg[2] : "";
        if (a.equals("uz") || a.equals("en") || a.equals("ru") || a.equals("ar")) lang = a;
        else if ((a.equals("eg") || a.equals("in")) && (b.equals("en") || b.equals("ar"))) lang = b;
        boolean cabinet = p.endsWith("/kabinet.html") || p.endsWith("/nishonlar.html");
        int on = 0;
        if (cabinet || p.endsWith("/haqida.html")) on = -1;
        else if (p.startsWith("/tv/")) on = 1;
        else if (p.contains("/dtm/") || p.contains("/sat/") || p.contains("/ielts/")) on = 2;
        else if (p.contains("/life/")) on = 3;
        paint(on, cabinet);
    }

    // ---- opening animation ----

    /** The flask fills up over the loading page; it leaves when the animation has played and the home page is on screen. */
    private void showSplash() {
        try {
            splash = new WebView(this);
            splash.setBackgroundColor(INK);
            splash.setVerticalScrollBarEnabled(false);
            splash.setOnTouchListener((v, e) -> true);   // taps do not reach the page underneath
            splash.loadUrl("file:///android_asset/splash.html");
            root.addView(splash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Exception e) { splash = null; return; }
        root.postDelayed(this::playChime, 300);
        root.postDelayed(() -> { splashTimeUp = true; endSplash(); }, SPLASH_MIN_MS);
        root.postDelayed(() -> { splashTimeUp = true; pageShown = true; endSplash(); }, SPLASH_MAX_MS);   // slow internet: do not wait for ever
    }

    private void endSplash() {
        final WebView s = splash;
        if (s == null || !splashTimeUp || !pageShown) return;
        splash = null;
        s.animate().alpha(0f).setDuration(350).withEndAction(() -> { root.removeView(s); s.destroy(); web.requestFocus(); });
    }

    /** One soft chime. Silent when the phone is on silent or vibrate. */
    private void playChime() {
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null || am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL || isFinishing()) return;
            AudioAttributes aa = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            chime = MediaPlayer.create(this, R.raw.open, aa, am.generateAudioSessionId());
            if (chime == null) return;
            chime.setVolume(0.7f, 0.7f);
            chime.setOnCompletionListener(mp -> { mp.release(); if (chime == mp) chime = null; });
            chime.start();
        } catch (Exception e) { /* no sound is fine */ }
    }

    // ---- where a link may go ----

    private static boolean isOurs(Uri u) {
        String h = u.getHost();
        return "https".equals(u.getScheme()) && h != null && (h.equals(HOST) || h.equals("www." + HOST));
    }

    /** Pages where something is bought or paid: not shown in the app (README, "Store rules"). */
    private static boolean isShop(Uri u) {
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        String p = u.getPath() == null ? "" : u.getPath();
        if (h.equals("paycom.uz") || h.endsWith(".paycom.uz") || h.equals("payme.uz") || h.endsWith(".payme.uz")) return true;
        return isOurs(u) && (p.endsWith("/plus.html") || p.endsWith("/yordam.html"));
    }

    private static boolean isAd(Uri u) {
        String h = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        return h.endsWith("googlesyndication.com") || h.endsWith("doubleclick.net") || h.endsWith("googleadservices.com")
                || h.endsWith("adtrafficquality.google");
    }

    private void openOutside(Uri u) {
        String sc = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
        if (!(sc.equals("https") || sc.equals("http") || sc.equals("mailto") || sc.equals("tel") || sc.equals("tg"))) return;
        try { startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception e) { /* no app for it */ }
    }

    /** A link from a "new tab": ours opens in the app, anything else in the phone's browser or its own app. */
    private void hop(Uri u) {
        dropPopup();
        if (isShop(u)) return;
        if (isOurs(u)) web.loadUrl(u.toString()); else openOutside(u);
    }

    private void dropPopup() {
        final WebView p = popup; popup = null;
        if (p != null) root.post(p::destroy);          // not inside its own callback
    }

    /** Older page views cannot run the helper before the page's scripts: run it as early as they allow. */
    private void lateHelper(String url) {
        if (helperAtStart || url == null || helper.isEmpty()) return;
        if (isOurs(Uri.parse(url))) web.evaluateJavascript(helper, null);
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    // ---- full-screen video, Back ----

    private void bars(boolean show) {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c == null) return;
            if (show) c.show(WindowInsets.Type.systemBars());
            else { c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE); c.hide(WindowInsets.Type.systemBars()); }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(show ? 0
                    : View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private boolean leaveFull() {
        if (fullView == null) return false;
        root.removeView(fullView); fullView = null;
        web.setVisibility(View.VISIBLE);
        bars(true);
        showTabs();
        if (fullCb != null) { fullCb.onCustomViewHidden(); fullCb = null; }
        web.requestFocus();
        return true;
    }

    /** Back: first the full-screen video, then the previous page, and from the first page the app closes. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                if (leaveFull()) return true;
                // the Videos page keeps its own screens (player, subject list): let it step back first
                web.evaluateJavascript("(function(){try{return !!(window.DarslabTV&&DarslabTV.back())}catch(e){return false}})()", v -> {
                    if ("true".equals(v)) return;
                    String now = web.getUrl();
                    if (web.canGoBack() && (now == null || !now.startsWith("file:"))) web.goBack(); else finish();
                });
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); web.saveState(out); }
    @Override protected void onPause() { super.onPause(); web.onPause(); CookieManager.getInstance().flush(); stopSpeaking(); }
    @Override protected void onResume() { super.onResume(); web.onResume(); }
    @Override protected void onDestroy() {
        synchronized (ttsLock) { if (tts != null) { try { tts.shutdown(); } catch (Exception e) { /* gone */ } tts = null; } }
        dropPopup();
        if (chime != null) { try { chime.release(); } catch (Exception e) { /* gone */ } chime = null; }
        if (splash != null) { splash.destroy(); splash = null; }
        root.removeAllViews(); web.destroy();
        super.onDestroy();
    }

    // ---- read-aloud with the phone's own voices ----

    private void startTts() {
        synchronized (ttsLock) { if (ttsStarted) return; ttsStarted = true; }
        runOnUiThread(() -> {
            try {
                tts = new TextToSpeech(getApplicationContext(), status -> {
                    List<Object[]> waiting;
                    synchronized (ttsLock) {
                        ttsReady = status == TextToSpeech.SUCCESS; ttsFailed = !ttsReady;
                        if (ttsReady) {
                            JSONArray a = new JSONArray();
                            try { Set<Locale> ls = tts.getAvailableLanguages(); if (ls != null) for (Locale l : ls) a.put(l.toLanguageTag()); } catch (Exception e) { /* engine without a list */ }
                            ttsLangs = a.toString();
                            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                                @Override public void onStart(String id) { tell(id, "start"); }
                                @Override public void onDone(String id) { tell(id, "end"); }
                                @Override public void onError(String id) { tell(id, "error"); }
                                @Override public void onStop(String id, boolean interrupted) { /* cancelled by the page */ }
                            });
                        }
                        waiting = new ArrayList<>(ttsWaiting); ttsWaiting.clear();
                    }
                    for (Object[] w : waiting) speakNow((String) w[0], (String) w[1], (String) w[2], (Float) w[3], (Float) w[4]);
                    js("window.__dlVoices&&__dlVoices()");
                });
            } catch (Exception e) { synchronized (ttsLock) { ttsFailed = true; } }
        });
    }

    private void speakNow(String id, String text, String lang, float rate, float pitch) {
        synchronized (ttsLock) {
            if (!ttsReady || tts == null) { tell(id, "error"); return; }
            try {
                Locale loc = lang == null || lang.isEmpty() ? Locale.getDefault() : Locale.forLanguageTag(lang.replace('_', '-'));
                int r = tts.setLanguage(loc);
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) { tell(id, "error"); return; }
                tts.setSpeechRate(Math.max(0.3f, Math.min(3f, rate)));
                tts.setPitch(Math.max(0.3f, Math.min(2f, pitch)));
                int max = TextToSpeech.getMaxSpeechInputLength() - 1;
                if (text.length() > max) text = text.substring(0, max);
                if (tts.speak(text, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) tell(id, "error");
            } catch (Exception e) { tell(id, "error"); }
        }
    }

    private void stopSpeaking() {
        synchronized (ttsLock) { ttsWaiting.clear(); if (tts != null && ttsReady) { try { tts.stop(); } catch (Exception e) { /* gone */ } } }
    }

    private void tell(String id, String what) { js("window.__dlTts&&__dlTts(" + JSONObject.quote(id) + ",'" + what + "')"); }

    private void js(String code) { runOnUiThread(() -> { if (web != null) { try { web.evaluateJavascript(code, null); } catch (Exception e) { /* closing */ } } }); }

    /** What the pages may ask of the app. Called by the page's scripts, off the main thread. */
    private class Bridge {
        @JavascriptInterface public void retry() { runOnUiThread(() -> web.loadUrl(failedUrl != null ? failedUrl : START)); }
        @JavascriptInterface public String version() { return "1.0"; }

        @JavascriptInterface public void print() {
            runOnUiThread(() -> {
                try {
                    PrintManager pm = (PrintManager) MainActivity.this.getSystemService(Context.PRINT_SERVICE);
                    if (pm != null) pm.print("Darslab", web.createPrintDocumentAdapter("Darslab"), new PrintAttributes.Builder().build());
                } catch (Exception e) { /* no print service */ }
            });
        }

        @JavascriptInterface public void share(String title, String text, String url) {
            String body = (text == null ? "" : text.trim());
            if (url != null && !url.isEmpty() && !body.contains(url)) body = (body + " " + url).trim();
            if (body.isEmpty()) return;
            final Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body);
            if (title != null && !title.isEmpty()) i.putExtra(Intent.EXTRA_SUBJECT, title);
            runOnUiThread(() -> { try { startActivity(Intent.createChooser(i, null)); } catch (Exception e) { /* nothing to share with */ } });
        }

        @JavascriptInterface public void shareFile(String name, String base64, String mime) {
            try {
                if (base64 == null || base64.length() > 9_000_000) return;
                if (mime == null || !mime.startsWith("image/")) return;
                String safe = (name == null ? "darslab.png" : name).replaceAll("[^A-Za-z0-9._-]", "_");
                if (safe.isEmpty() || safe.startsWith(".")) safe = "darslab.png";
                File dir = new File(getCacheDir(), "share");
                if (!dir.exists() && !dir.mkdirs()) return;
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) f.delete();
                File f = new File(dir, safe);
                try (FileOutputStream out = new FileOutputStream(f)) { out.write(Base64.decode(base64, Base64.DEFAULT)); }
                Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".share", f);
                final Intent i = new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                i.setClipData(ClipData.newRawUri("Darslab", u));
                runOnUiThread(() -> { try { startActivity(Intent.createChooser(i, null)); } catch (Exception e) { /* nothing to share with */ } });
            } catch (Exception e) { /* could not write the picture */ }
        }

        /** Languages the phone can read aloud, as a JSON list ("en-US", "ru-RU" …). Empty until the engine has started. */
        @JavascriptInterface public String ttsVoices() {
            startTts();
            synchronized (ttsLock) { return ttsLangs; }
        }

        @JavascriptInterface public void ttsSpeak(String id, String text, String lang, float rate, float pitch) {
            if (id == null || text == null) return;
            startTts();
            synchronized (ttsLock) {
                if (ttsFailed) { tell(id, "error"); return; }
                if (!ttsReady) { ttsWaiting.add(new Object[]{id, text, lang, rate, pitch}); return; }
            }
            speakNow(id, text, lang, rate, pitch);
        }

        @JavascriptInterface public void ttsStop() { stopSpeaking(); }
    }
}
