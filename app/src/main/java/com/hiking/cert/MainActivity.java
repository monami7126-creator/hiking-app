
package com.hiking.cert;

import android.Manifest;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;

import java.io.*;
import java.nio.file.Files;
import java.util.HashMap;

public class MainActivity extends Activity {

    private static final String HOME = "https://app.local/";
    private static final String HOST = "app.local";

    private WebView web;
    private ValueCallback<Uri[]> picker;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        web = new WebView(this);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);

        web.addJavascriptInterface(new Bridge(), "Android");

        web.setWebViewClient(new WebViewClient() {

            @Override
            public WebResourceResponse shouldInterceptRequest(
                    WebView v, WebResourceRequest r) {

                Uri u = r.getUrl();

                if (!HOST.equals(u.getHost())) return null;

                String path = u.getPath();

                if (path == null || path.isEmpty()
                        || path.equals("/")
                        || path.equals("/index.html")) {
                    try {
                        return new WebResourceResponse(
                                "text/html",
                                "utf-8",
                                getAssets().open("index.html")
                        );
                    } catch (IOException e) {
                        return null;
                    }
                }

                return new WebResourceResponse(
                        "text/plain",
                        "utf-8",
                        new ByteArrayInputStream(new byte[0])
                );
            }

            @Override
            public boolean shouldOverrideUrlLoading(
                    WebView v, WebResourceRequest r) {

                return !HOST.equals(r.getUrl().getHost());
            }
        });

        web.setWebChromeClient(new WebChromeClient() {

            @Override
            public boolean onShowFileChooser(
                    WebView v,
                    ValueCallback<Uri[]> cb,
                    FileChooserParams p) {

                if (picker != null) {
                    picker.onReceiveValue(null);
                }

                picker = cb;

                boolean image = false;

                if (p.getAcceptTypes() != null) {
                    for (String type : p.getAcceptTypes()) {
                        if (type != null && type.startsWith("image")) {
                            image = true;
                            break;
                        }
                    }
                }

                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(Intent.CATEGORY_OPENABLE);
                i.setType(image ? "image/*" : "*/*");

                try {
                    startActivityForResult(i, 1);
                } catch (Exception e) {
                    picker.onReceiveValue(null);
                    picker = null;
                }

                return true;
            }
        });

        setContentView(web);
        web.loadUrl(HOME + "index.html");
    }

    @Override
    protected void onActivityResult(
            int req, int res, Intent data) {

        super.onActivityResult(req, res, data);

        if (req == 1 && picker != null) {

            Uri[] result = null;

            if (res == RESULT_OK && data != null
                    && data.getData() != null) {
                result = new Uri[]{data.getData()};
            }

            picker.onReceiveValue(result);
            picker = null;
        }
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode,
            String[] permissions,
            int[] grantResults) {

        super.onRequestPermissionsResult(
                requestCode, permissions, grantResults);

        if (requestCode == 2) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                toast("위치 권한이 허용되었습니다. 기록 시작을 다시 눌러주세요.");
            } else {
                toast("정확한 위치 권한이 필요합니다.");
            }
        }
    }

    private void toast(String t) {
        runOnUiThread(() ->
                Toast.makeText(this, t, Toast.LENGTH_LONG).show()
        );
    }

    class Bridge {

        @JavascriptInterface
        public String startTrack() {

            if (checkSelfPermission(
                    Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {

                runOnUiThread(() -> requestPermissions(
                        new String[]{
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                        }, 2
                ));

                return "위치 권한을 정확한 위치로 허용한 뒤 다시 눌러주세요.";
            }

            LocationManager lm =
                    getSystemService(LocationManager.class);

            if (lm == null ||
                    !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                return "휴대폰의 위치(GPS)를 켜주세요.";
            }

            try {
                startForegroundService(
                        new Intent(MainActivity.this, TrackService.class)
                );
                return "ok";

            } catch (Exception e) {
                return "GPS 서비스 시작에 실패했습니다. 권한과 설정을 확인해주세요.";
            }
        }

        @JavascriptInterface
        public void stopTrack() {
            stopService(
                    new Intent(MainActivity.this, TrackService.class)
            );
        }

        @JavascriptInterface
        public boolean isTracking() {
            return TrackService.running;
        }

        @JavascriptInterface
        public String readTrack() {
            try {
                File f = TrackService.file(MainActivity.this);

                if (!f.exists()) return "";

                return new String(
                        Files.readAllBytes(f.toPath()),
                        "UTF-8"
                );

            } catch (Exception e) {
                return "";
            }
        }

        @JavascriptInterface
        public void clearTrack() {
            TrackService.file(MainActivity.this).delete();
        }

        @JavascriptInterface
        public boolean saveFile(
                String name, String mime, String base64) {

            Uri uri = null;

            try {
                ContentValues v = new ContentValues();

                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, "Download");

                uri = getContentResolver().insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        v
                );

                if (uri == null) throw new IOException("파일 생성 실패");

                byte[] data = Base64.decode(base64, Base64.DEFAULT);

                try (OutputStream out =
                             getContentResolver().openOutputStream(uri)) {

                    if (out == null) throw new IOException("파일 저장 실패");

                    out.write(data);
                    out.flush();
                }

                toast("다운로드 폴더에 저장했어요: " + name);
                return true;

            } catch (Exception e) {

                if (uri != null) {
                    getContentResolver().delete(uri, null, null);
                }

                toast("파일을 저장하지 못했어요.");
                return false;
            }
        }
    }

    @Override
    protected void onDestroy() {

        if (picker != null) {
            picker.onReceiveValue(null);
            picker = null;
        }

        if (web != null) {
            web.removeJavascriptInterface("Android");
            web.destroy();
        }

        super.onDestroy();
    }
}
