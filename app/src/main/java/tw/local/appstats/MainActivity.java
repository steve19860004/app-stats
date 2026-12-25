package tw.local.appstats;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.json.JSONObject;

/** App 熱度：WebView 顯示查詢畫面；外部連結（搜尋、登入）一律用手機瀏覽器開，登入狀態才會共用。 */
public class MainActivity extends Activity {
    private static final String BASE = "https://appstats.local/";
    private WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // Token、關鍵字、登入記號存這裡
        s.setSupportMultipleWindows(false);     // target=_blank 交給下面攔截
        s.setTextZoom(100);
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("appstats.local".equals(u.getHost())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true;
            }
        });
        web.addJavascriptInterface(new Net(), "Native");
        web.loadDataWithBaseURL(BASE, readAsset("index.html"), "text/html", "utf-8", null);
        setContentView(web);
    }

    /**
     * 給網頁用的 POST：搜尋 API（Tavily）和 Gemini 由手機直接連線，不受瀏覽器 CORS 限制。
     * 只允許固定兩個網址，結果用 window.__netDone(id, 狀態碼, 內容) 回傳。
     */
    private class Net {
        @JavascriptInterface
        public void blackbox() {
            runOnUiThread(() -> tw.local.blackbox.BlackBox.open(MainActivity.this));
        }

        @JavascriptInterface
        public void post(final String id, final String url, final String body, final String auth) {
            new Thread(() -> {
                int code = 0;
                String text;
                HttpURLConnection c = null;
                try {
                    if (!url.startsWith("https://api.tavily.com/")
                            && !url.startsWith("https://generativelanguage.googleapis.com/")) {
                        throw new IllegalArgumentException("不允許的網址");
                    }
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setRequestMethod("POST");
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(60000);
                    c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json");
                    if (auth != null && !auth.isEmpty()) c.setRequestProperty("Authorization", auth);
                    try (OutputStream o = c.getOutputStream()) { o.write(body.getBytes(StandardCharsets.UTF_8)); }
                    code = c.getResponseCode();
                    InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    text = in == null ? "" : readAll(in);
                } catch (Exception e) {
                    text = "連線失敗：" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
                } finally {
                    if (c != null) c.disconnect();
                }
                final String js = "window.__netDone(" + JSONObject.quote(id) + "," + code + "," + JSONObject.quote(text) + ")";
                runOnUiThread(() -> web.evaluateJavascript(js, null));
            }).start();
        }
    }

    private static String readAll(InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    private String readAsset(String name) {
        try (InputStream in = getAssets().open(name)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "<p>讀取畫面失敗</p>";
        }
    }

    @Override
    public void onBackPressed() {
        if (web.canGoBack()) web.goBack(); else super.onBackPressed();
    }
}
