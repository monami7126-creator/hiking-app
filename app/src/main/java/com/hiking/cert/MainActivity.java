package com.hiking.cert;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;
import java.nio.file.Files;

public class MainActivity extends Activity {
    private static final String HOME = "https://app.local/";
    private WebView web;
    private ValueCallback<Uri[]> picker;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        web.setFitsSystemWindows(true);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            // 앱 안의 화면만 연다
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                if (!"app.local".equals(r.getUrl().getHost())) return null;
                try {
                    return new WebResourceResponse("text/html", "utf-8", getAssets().open("index.html"));
                } catch (IOException e) { return null; }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !"app.local".equals(r.getUrl().getHost());
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (picker != null) picker.onReceiveValue(null);
                picker = cb;
                boolean image = String.join(",", p.getAcceptTypes()).startsWith("image");
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(image ? "image/*" : "*/*");
                startActivityForResult(i, 1);
                return true;
            }
        });
        web.loadUrl(HOME + "index.html");
        if (checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION}, 3);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 1 && picker != null) {
            picker.onReceiveValue(res == RESULT_OK && data != null && data.getData() != null ? new Uri[]{data.getData()} : null);
            picker = null;
        }
    }

    private void toast(String t) { runOnUiThread(() -> Toast.makeText(this, t, Toast.LENGTH_LONG).show()); }

    class Bridge {
        /** "ok"면 기록 시작, 그 밖에는 화면에 보여줄 안내 */
        @JavascriptInterface public String startTrack() {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                String[] p = Build.VERSION.SDK_INT >= 33
                        ? new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}
                        : new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION};
                requestPermissions(p, 2);
                return "위치 권한을 '정확한 위치'로 허용한 뒤 다시 눌러주세요.";
            }
            if (!getSystemService(LocationManager.class).isProviderEnabled(LocationManager.GPS_PROVIDER))
                return "휴대폰의 위치(GPS)를 켠 뒤 다시 눌러주세요.";
            startForegroundService(new Intent(MainActivity.this, TrackService.class));
            return "ok";
        }
        @JavascriptInterface public void stopTrack() { stopService(new Intent(MainActivity.this, TrackService.class)); }
        @JavascriptInterface public boolean isTracking() { return TrackService.running; }
        @JavascriptInterface public String readTrack() {
            try { return new String(Files.readAllBytes(TrackService.file(MainActivity.this).toPath())); }
            catch (IOException e) { return ""; }
        }
        @JavascriptInterface public void clearTrack() { TrackService.file(MainActivity.this).delete(); }

        /** 다운로드 폴더에 저장 */
        @JavascriptInterface public boolean saveFile(String name, String mime, String base64) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, mime);
            try {
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(Base64.decode(base64, Base64.DEFAULT)); }
                toast("다운로드 폴더에 저장했어요: " + name);
                return true;
            } catch (Exception e) {
                toast("저장하지 못했어요.");
                return false;
            }
        }
    }
}
