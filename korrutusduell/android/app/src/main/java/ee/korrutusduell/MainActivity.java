package ee.korrutusduell;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

/**
 * Shows the game full screen. When online it loads the latest version from GitHub Pages,
 * so changes pushed to the repository reach the phone without reinstalling.
 * Offline, or if GitHub cannot be reached, it opens the copy bundled in the APK.
 *
 * Also: lets the page pick a photo (file chooser), opens ntfy:// and other outside links
 * in their own apps, and handles invite links korrutusduell://join/1234 from notifications.
 */
public class MainActivity extends Activity {
    private static final String LOCAL_URL = "file:///android_asset/index.html";
    private static final int PICK_FILE = 1;
    private WebView web;
    private boolean fellBack = false;
    private boolean pageReady = false;
    private String pendingJoin = null;
    private ValueCallback<Uri[]> fileCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(Color.rgb(0xff, 0xd9, 0x5a));

        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(0xff, 0xd9, 0x5a));
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setUserAgentString(s.getUserAgentString() + " KorrutusduellApp/" + BuildConfig.VERSION_NAME);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
                String url = req.getUrl().toString();
                if (url.startsWith(BuildConfig.GAME_URL) || url.startsWith("file:")) return false;
                if (url.startsWith("korrutusduell:")) { handleJoin(req.getUrl()); return true; }
                openOutside(req.getUrl());
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                runPendingJoin();
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
                if (req.isForMainFrame()) openLocal();
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest req, WebResourceResponse resp) {
                if (req.isForMainFrame()) openLocal();
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = cb;
                try {
                    startActivityForResult(params.createIntent(), PICK_FILE);
                } catch (ActivityNotFoundException e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
        setContentView(web);

        handleJoin(getIntent() != null ? getIntent().getData() : null);
        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else if (isOnline()) {
            web.loadUrl(BuildConfig.GAME_URL);
        } else {
            openLocal();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleJoin(intent.getData());
    }

    /** korrutusduell://join/1234 → join that game once the page is ready. */
    private void handleJoin(Uri data) {
        if (data == null || !"korrutusduell".equals(data.getScheme())) return;
        String code = data.getLastPathSegment();
        if (code == null || !code.matches("\\d{4}")) return;
        pendingJoin = code;
        runPendingJoin();
    }

    private void runPendingJoin() {
        if (!pageReady || pendingJoin == null) return;
        String code = pendingJoin;
        pendingJoin = null;
        web.evaluateJavascript("window.kdJoin && window.kdJoin('" + code + "')", null);
    }

    private void openOutside(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (ActivityNotFoundException e) {
            if ("ntfy".equals(uri.getScheme())) {
                Toast.makeText(this, "Paigalda enne Play poest rakendus ntfy", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void openLocal() {
        if (fellBack) return;
        fellBack = true;
        pageReady = false;
        web.loadUrl(LOCAL_URL);
    }

    private boolean isOnline() {
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        if (cm == null) return false;
        NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FILE || fileCallback == null) return;
        fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
        fileCallback = null;
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("window.kdBack ? window.kdBack() : 'exit'", value -> {
            if (value == null || value.contains("exit")) {
                MainActivity.super.onBackPressed();
            }
        });
    }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
