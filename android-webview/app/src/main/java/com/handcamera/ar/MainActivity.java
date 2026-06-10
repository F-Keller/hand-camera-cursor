package com.handcamera.ar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.util.Base64;
import android.util.Size;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethodManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.webkit.WebViewAssetLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONObject;

public class MainActivity extends Activity implements SensorEventListener {
    private static final int CAMERA_PERMISSION_REQUEST = 101;
    private static final int FILE_CHOOSER_REQUEST = 102;
    private static final int NATIVE_GALLERY_REQUEST = 103;
    private static final int MEDIA_PERMISSION_REQUEST = 104;
    private static final long MAX_BRIDGE_FILE_BYTES = 48L * 1024L * 1024L;
    // YouTube/video frames are rendered by Android WebView in a hardware layer.
    // Capturing WebView.draw(canvas) gets the DOM/audio controls, but not the video frame.
    // Keep the browser as a live native view aligned to the AR panel so video/Shorts render.
    private static final boolean WEB_TEXTURE_MODE = true;
    private static final int BROWSER_CAPTURE_WIDTH = 540;
    private static final int BROWSER_CAPTURE_HEIGHT = 960;
    private static final int BROWSER_CAPTURE_QUALITY = 72;
    private static final long BROWSER_CAPTURE_MIN_INTERVAL_MS = 320L;
    private static final long BROWSER_TAP_MIN_INTERVAL_MS = 900L;
    private static final long BROWSER_TOUCH_SCROLL_MIN_INTERVAL_MS = 70L;
    private static final long BROWSER_SHORTS_SWIPE_MIN_INTERVAL_MS = 700L;
    private FrameLayout rootLayout;
    private FrameLayout browserWindow;
    private FrameLayout browserMirrorWindow;
    private WebView browserWebView;
    private WebView browserMirrorWebView;
    private PointerOverlayView pointerOverlay;
    private int browserLeft = 0;
    private int browserTop = 0;
    private int browserWidth = 1;
    private int browserHeight = 1;
    private boolean browserPanelVisible = false;
    private boolean browserPageReady = false;
    private boolean browserHasContent = false;
    private int browserLoadToken = 0;
    private String browserMode = "portrait";
    private String lastBrowserStateKey = "";
    private volatile boolean browserCaptureEncoding = false;
    private long lastBrowserCaptureAt = 0L;
    private long lastBrowserTapAt = 0L;
    private long lastBrowserTouchScrollAt = 0L;
    private boolean vrSplitEnabled = true;
    private WebView webView;
    private View browserCustomView;
    private WebChromeClient.CustomViewCallback browserCustomViewCallback;
    private SensorManager sensorManager;
    private Sensor rotationSensor;
    private long lastOrientationDispatchAt = 0L;
    private final float[] rotationMatrix = new float[9];
    private PermissionRequest pendingPermissionRequest;
    private ValueCallback<Uri[]> filePathCallback;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        );

        rootLayout = new FrameLayout(this);
        webView = new WebView(this);
        rootLayout.addView(
            webView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        setContentView(rootLayout);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        webView.addJavascriptInterface(new GalleryBridge(), "AndroidGallery");

        WebView.setWebContentsDebuggingEnabled(true);

        WebViewAssetLoader assetLoader = new WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
            .build();

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetLoader.shouldInterceptRequest(request.getUrl());
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handlePermissionRequest(request));
            }

            @Override
            public boolean onShowFileChooser(
                WebView webView,
                ValueCallback<Uri[]> callback,
                FileChooserParams params
            ) {
                if (filePathCallback != null) {
                    filePathCallback.onReceiveValue(null);
                }
                filePathCallback = callback;

                Intent intent = params.createIntent();
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);

                try {
                    startActivityForResult(Intent.createChooser(intent, "Selecionar midia"), FILE_CHOOSER_REQUEST);
                } catch (Exception error) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        setupBrowserWindow();
        setupOrientationSensor();

        ensureCameraPermission();
        ensureMediaPermission();
        webView.loadUrl("https://appassets.androidplatform.net/assets/web/index.html");
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupBrowserWindow() {
        browserWindow = new FrameLayout(this);
        browserWindow.setVisibility(View.GONE);
        browserWindow.setBackgroundColor(Color.TRANSPARENT);
        browserWindow.setClipChildren(true);
        browserWindow.setClipToPadding(true);
        browserWindow.setAlpha(1f);
        if (Build.VERSION.SDK_INT >= 21) {
            browserWindow.setElevation(dp(16));
        }

        browserWebView = new WebView(this);
        WebSettings browserSettings = browserWebView.getSettings();
        browserSettings.setJavaScriptEnabled(true);
        browserSettings.setDomStorageEnabled(true);
        browserSettings.setMediaPlaybackRequiresUserGesture(false);
        browserSettings.setAllowContentAccess(true);
        browserSettings.setAllowFileAccess(false);
        browserSettings.setUseWideViewPort(true);
        browserSettings.setLoadWithOverviewMode(false);
        browserSettings.setSupportZoom(false);
        browserSettings.setBuiltInZoomControls(false);
        browserSettings.setDisplayZoomControls(false);
        browserSettings.setTextZoom(100);
        browserSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        browserSettings.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
        );
        if (Build.VERSION.SDK_INT >= 21) {
            browserSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(browserWebView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        browserWebView.setBackgroundColor(Color.rgb(5, 8, 13));
        browserWebView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        browserWebView.setInitialScale(100);
        browserWebView.setVisibility(View.VISIBLE);
        browserWebView.setVerticalScrollBarEnabled(false);
        browserWebView.setHorizontalScrollBarEnabled(false);
        browserWebView.addJavascriptInterface(new BrowserStateBridge(), "AndroidBrowserState");
        browserWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String embedUrl = toYoutubeEmbedUrl(request.getUrl());
                if (embedUrl == null) return false;
                view.loadUrl(embedUrl);
                return true;
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                browserPageReady = false;
                final int loadToken = ++browserLoadToken;
                view.setVisibility(View.VISIBLE);
                sendBrowserLoadingFrame();
                if (pointerOverlay != null) {
                    pointerOverlay.syncVisibility();
                    pointerOverlay.invalidate();
                }
                view.postDelayed(() -> {
                    if (loadToken != browserLoadToken || browserPageReady || !browserPanelVisible) return;
                    browserPageReady = true;
                    browserHasContent = true;
                    view.setVisibility(View.VISIBLE);
                    scheduleBrowserFrameBurst(0);
                    if (pointerOverlay != null) {
                        pointerOverlay.syncVisibility();
                        pointerOverlay.invalidate();
                    }
                }, 4200);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                injectMobileViewport(view);
                injectBrowserStateProbe(view);
                final int loadToken = browserLoadToken;
                view.postDelayed(() -> {
                    if (loadToken != browserLoadToken || !browserPanelVisible) return;
                    browserPageReady = true;
                    browserHasContent = true;
                    view.setVisibility(View.VISIBLE);
                    injectBrowserStateProbe(view);
                    scheduleBrowserFrameBurst(0);
                    if (pointerOverlay != null) {
                        pointerOverlay.syncVisibility();
                        pointerOverlay.invalidate();
                    }
                }, 900);
            }
        });
        browserWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handlePermissionRequest(request));
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (!browserPanelVisible) return;
                if (newProgress >= 55 && newProgress < 100) {
                    injectBrowserStateProbe(view);
                    scheduleBrowserFrameBurst(220);
                } else if (newProgress >= 100) {
                    browserPageReady = true;
                    browserHasContent = true;
                    injectBrowserStateProbe(view);
                    scheduleBrowserFrameBurst(80);
                }
            }

            @Override
            public void onShowCustomView(View view, WebChromeClient.CustomViewCallback callback) {
                showBrowserCustomView(view, callback);
            }

            @Override
            public void onHideCustomView() {
                hideBrowserCustomView();
            }
        });

        FrameLayout.LayoutParams browserParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        );
        browserWindow.addView(browserWebView, browserParams);

        FrameLayout.LayoutParams windowParams = WEB_TEXTURE_MODE
            ? new FrameLayout.LayoutParams(BROWSER_CAPTURE_WIDTH, BROWSER_CAPTURE_HEIGHT)
            : new FrameLayout.LayoutParams(1, 1);
        windowParams.leftMargin = 0;
        windowParams.topMargin = 0;
        rootLayout.addView(browserWindow, windowParams);
        if (WEB_TEXTURE_MODE) {
            browserWindow.setTranslationX(-BROWSER_CAPTURE_WIDTH - dp(64));
        }

        setupBrowserMirrorWindow();

        pointerOverlay = new PointerOverlayView(this);
        pointerOverlay.setVisibility(View.GONE);
        pointerOverlay.setClickable(false);
        pointerOverlay.setWillNotDraw(false);
        if (Build.VERSION.SDK_INT >= 21) {
            pointerOverlay.setElevation(dp(48));
        }
        rootLayout.addView(
            pointerOverlay,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupBrowserMirrorWindow() {
        browserMirrorWindow = new FrameLayout(this);
        browserMirrorWindow.setVisibility(View.GONE);
        browserMirrorWindow.setBackgroundColor(Color.TRANSPARENT);
        browserMirrorWindow.setClipChildren(true);
        browserMirrorWindow.setClipToPadding(true);
        browserMirrorWindow.setAlpha(1f);
        if (Build.VERSION.SDK_INT >= 21) {
            browserMirrorWindow.setElevation(dp(15));
        }

        browserMirrorWebView = new WebView(this);
        WebSettings mirrorSettings = browserMirrorWebView.getSettings();
        mirrorSettings.setJavaScriptEnabled(true);
        mirrorSettings.setDomStorageEnabled(true);
        mirrorSettings.setMediaPlaybackRequiresUserGesture(false);
        mirrorSettings.setAllowContentAccess(true);
        mirrorSettings.setAllowFileAccess(false);
        mirrorSettings.setUseWideViewPort(true);
        mirrorSettings.setLoadWithOverviewMode(false);
        mirrorSettings.setSupportZoom(false);
        mirrorSettings.setBuiltInZoomControls(false);
        mirrorSettings.setDisplayZoomControls(false);
        mirrorSettings.setTextZoom(100);
        mirrorSettings.setCacheMode(WebSettings.LOAD_DEFAULT);
        mirrorSettings.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
        );
        if (Build.VERSION.SDK_INT >= 21) {
            mirrorSettings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(browserMirrorWebView, true);
        }
        browserMirrorWebView.setBackgroundColor(Color.rgb(5, 8, 13));
        browserMirrorWebView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        browserMirrorWebView.setInitialScale(100);
        browserMirrorWebView.setVisibility(View.VISIBLE);
        browserMirrorWebView.setVerticalScrollBarEnabled(false);
        browserMirrorWebView.setHorizontalScrollBarEnabled(false);
        browserMirrorWebView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (request == null || request.getUrl() == null) return false;
                String embedUrl = toYoutubeEmbedUrl(request.getUrl());
                if (embedUrl == null) return false;
                view.loadUrl(embedUrl);
                return true;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                injectMobileViewport(view);
                injectBrowserStateProbe(view);
            }
        });
        browserMirrorWebView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                runOnUiThread(() -> handlePermissionRequest(request));
            }
        });

        browserMirrorWindow.addView(
            browserMirrorWebView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        rootLayout.addView(browserMirrorWindow, new FrameLayout.LayoutParams(1, 1));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private void closeBrowserWindow() {
        browserPanelVisible = false;
        browserPageReady = false;
        browserHasContent = false;
        browserLoadToken += 1;
        hideBrowserCustomView();
        browserMode = "portrait";
        lastBrowserStateKey = "";
        if (browserWindow != null) {
            browserWindow.setVisibility(View.GONE);
        }
        if (browserMirrorWindow != null) {
            browserMirrorWindow.setVisibility(View.GONE);
        }
        if (browserWebView != null) {
            browserWebView.stopLoading();
            browserWebView.setVisibility(View.INVISIBLE);
            browserWebView.loadUrl("about:blank");
            browserWebView.clearHistory();
        }
        if (browserMirrorWebView != null) {
            browserMirrorWebView.stopLoading();
            browserMirrorWebView.setVisibility(View.INVISIBLE);
            browserMirrorWebView.loadUrl("about:blank");
            browserMirrorWebView.clearHistory();
        }
        if (pointerOverlay != null) {
            pointerOverlay.update(0f, 0f, 0f, 0f, 0f, false);
        }
    }

    private String toYoutubeEmbedUrl(Uri uri) {
        if (uri == null) return null;
        String host = uri.getHost();
        if (host == null) return null;
        host = host.toLowerCase();
        boolean youtubeHost = host.endsWith("youtube.com") || host.endsWith("youtu.be") || host.endsWith("youtube-nocookie.com");
        if (!youtubeHost) return null;

        String path = uri.getPath();
        if (path == null) path = "";
        if (path.startsWith("/embed/")) return null;

        String videoId = null;
        if (host.endsWith("youtu.be")) {
            String[] parts = path.split("/");
            if (parts.length > 1) videoId = parts[1];
        } else if (path.equals("/watch")) {
            videoId = uri.getQueryParameter("v");
        } else if (path.startsWith("/shorts/")) {
            String[] parts = path.split("/");
            if (parts.length > 2) videoId = parts[2];
        }

        if (videoId == null || videoId.length() < 6) return null;
        int end = videoId.indexOf('?');
        if (end >= 0) videoId = videoId.substring(0, end);
        end = videoId.indexOf('&');
        if (end >= 0) videoId = videoId.substring(0, end);
        return "https://www.youtube.com/embed/"
            + Uri.encode(videoId)
            + "?autoplay=1&playsinline=1&controls=1&rel=0&modestbranding=1&enablejsapi=1";
    }

    private void injectMobileViewport(WebView view) {
        view.evaluateJavascript(
            "(function(){"
                + "var host=String(location.hostname||'');"
                + "var spotify=host.indexOf('spotify.com')>=0;"
                + "var youtube=host.indexOf('youtube.')>=0||host.indexOf('youtu.be')>=0;"
                + "var h=document.head||document.getElementsByTagName('head')[0];"
                + "var m=document.querySelector('meta[name=\"viewport\"]');"
                + "if(!m&&h){m=document.createElement('meta');m.name='viewport';h.appendChild(m);}"
                + "if(m){m.setAttribute('content',spotify?'width=760, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover':(youtube?'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover':'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover'));}"
                + "if(document.documentElement){document.documentElement.style.overflowX='hidden';}"
                + "if(document.body){document.body.style.overflowX='hidden';document.body.style.zoom=spotify?'0.72':'1';document.body.style.transformOrigin='0 0';}"
                + "if(spotify&&!document.getElementById('__handArSpotifyFit')){var s=document.createElement('style');s.id='__handArSpotifyFit';s.textContent='html,body{min-width:760px!important;} body{zoom:.72!important;}';(document.head||document.documentElement).appendChild(s);}"
                + "})();",
            null
        );
    }

    private void injectBrowserStateProbe(WebView view) {
        if (view == null) return;
        view.evaluateJavascript(
            "(function(){"
                + "if(window.__handArStateProbeInstalled)return;"
                + "window.__handArStateProbeInstalled=true;"
                + "function report(){try{"
                + "var href=String(location.href||'');"
                + "var path=String(location.pathname||'');"
                + "var video=document.querySelector('video');"
                + "var vw=video?(video.videoWidth||video.clientWidth||0):0;"
                + "var vh=video?(video.videoHeight||video.clientHeight||0):0;"
                + "var shorts=path.indexOf('/shorts/')>=0||!!document.querySelector('ytm-shorts-lockup-view-model,ytd-reel-video-renderer,reel-video-in-sequence-new');"
                + "var watch=path.indexOf('/watch')>=0;"
                + "var fullscreen=!!document.fullscreenElement;"
                + "var aspect=(vw>0&&vh>0)?(vw/vh):(shorts?0.5625:(watch?1.7777778:0.5625));"
                + "var mode=shorts?'shorts':((fullscreen||watch||aspect>1.15)?'wide':'portrait');"
                + "if(window.AndroidBrowserState){AndroidBrowserState.reportState(JSON.stringify({href:href,mode:mode,aspect:aspect,shorts:shorts,fullscreen:fullscreen}));}"
                + "}catch(e){}}"
                + "function embedFromHref(href){try{"
                + "var u=new URL(href,location.href);var h=String(u.hostname||'').toLowerCase();var p=String(u.pathname||'');"
                + "if(!(h.endsWith('youtube.com')||h.endsWith('youtu.be')||h.endsWith('youtube-nocookie.com')))return '';"
                + "if(p.indexOf('/embed/')===0)return '';"
                + "var id='';"
                + "if(h.endsWith('youtu.be')){id=p.split('/')[1]||'';}"
                + "else if(p==='/watch'){id=u.searchParams.get('v')||'';}"
                + "else if(p.indexOf('/shorts/')===0){id=p.split('/')[2]||'';}"
                + "if(!id||id.length<6)return '';"
                + "return 'https://www.youtube.com/embed/'+encodeURIComponent(id)+'?autoplay=1&playsinline=1&controls=1&rel=0&modestbranding=1&enablejsapi=1';"
                + "}catch(e){return '';}}"
                + "function maybeEmbedCurrent(){var e=embedFromHref(location.href);if(e){location.replace(e);return true;}return false;}"
                + "if(!window.__handArYoutubeEmbedClick){window.__handArYoutubeEmbedClick=true;document.addEventListener('click',function(ev){try{var a=ev.target&&ev.target.closest?ev.target.closest('a[href]'):null;if(!a)return;var e=embedFromHref(a.href);if(e){ev.preventDefault();ev.stopImmediatePropagation();location.href=e;}}catch(_){}} ,true);}"
                + "report();"
                + "setTimeout(maybeEmbedCurrent,420);"
                + "setInterval(report,900);"
                + "window.__handArPlayOnce=function(){try{var v=document.querySelector('video');if(v&&v.paused){v.autoplay=true;var p=v.play();if(p&&p.catch)p.catch(function(){});return true;}}catch(e){}return false;};"
                + "window.addEventListener('fullscreenchange',report,true);"
                + "window.addEventListener('yt-navigate-finish',function(){setTimeout(maybeEmbedCurrent,140);report();},true);"
                + "window.addEventListener('popstate',report,true);"
                + "})();",
            null
        );
    }

    private void handleBrowserState(String json) {
        if (json == null || json.length() == 0) return;
        if (json.equals(lastBrowserStateKey)) return;
        lastBrowserStateKey = json;
        try {
            JSONObject state = new JSONObject(json);
            browserMode = state.optString("mode", "portrait");
        } catch (Exception ignored) {
            browserMode = "portrait";
        }
        evaluateJs(
            "window.receiveNativeWebPanelState&&window.receiveNativeWebPanelState(JSON.parse("
                + JSONObject.quote(json)
                + "))"
        );
    }

    private void sendBrowserPanelMode(String mode, double aspect) {
        browserMode = mode;
        String json = "{\"mode\":\"" + mode + "\",\"aspect\":" + aspect + ",\"fullscreen\":true}";
        handleBrowserState(json);
    }

    private void showBrowserCustomView(View view, WebChromeClient.CustomViewCallback callback) {
        if (browserWindow == null) {
            callback.onCustomViewHidden();
            return;
        }
        if (browserCustomView != null) {
            callback.onCustomViewHidden();
            return;
        }
        browserCustomView = view;
        browserCustomViewCallback = callback;
        browserWebView.setVisibility(View.GONE);
        browserWindow.addView(
            browserCustomView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        browserWindow.setVisibility(View.VISIBLE);
        browserPanelVisible = true;
        browserPageReady = true;
        sendBrowserPanelMode("wide", 16.0 / 9.0);
    }

    private void hideBrowserCustomView() {
        if (browserCustomView == null) return;
        if (browserWindow != null) {
            browserWindow.removeView(browserCustomView);
        }
        browserCustomView = null;
        if (browserCustomViewCallback != null) {
            browserCustomViewCallback.onCustomViewHidden();
            browserCustomViewCallback = null;
        }
        if (browserWebView != null && browserPanelVisible) {
            browserWebView.setVisibility(View.VISIBLE);
            injectBrowserStateProbe(browserWebView);
        }
    }

    private class BrowserStateBridge {
        @JavascriptInterface
        public void reportState(String json) {
            runOnUiThread(() -> handleBrowserState(json));
        }
    }

    @Override
    public void onBackPressed() {
        if (browserWindow != null && browserPanelVisible) {
            if (browserWebView != null && browserWebView.canGoBack()) {
                browserWebView.goBack();
            } else {
                closeBrowserWindow();
            }
            return;
        }
        super.onBackPressed();
    }

    private void ensureCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[] { Manifest.permission.CAMERA }, CAMERA_PERMISSION_REQUEST);
        }
    }

    private void setupOrientationSensor() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager == null) return;
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        if (rotationSensor == null) {
            rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensorManager != null && rotationSensor != null) {
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    @Override
    protected void onPause() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
        super.onPause();
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_ROTATION_VECTOR && event.sensor.getType() != Sensor.TYPE_GAME_ROTATION_VECTOR) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastOrientationDispatchAt < 16L) return;
        lastOrientationDispatchAt = now;

        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values);
        float forwardX = -rotationMatrix[2];
        float forwardY = -rotationMatrix[5];
        float forwardZ = -rotationMatrix[8];
        float horizontal = (float) Math.sqrt(forwardX * forwardX + forwardY * forwardY);
        if (horizontal < 0.0001f) return;
        float yaw = (float) Math.toDegrees(Math.atan2(forwardX, forwardY));
        float pitch = (float) Math.toDegrees(Math.atan2(forwardZ, horizontal));
        evaluateJs(
            "window.receiveNativePose&&window.receiveNativePose("
                + yaw
                + ","
                + pitch
                + ",0)"
        );
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        // No-op: low accuracy still gives a better spatial fallback than no rotation.
    }

    private void ensureMediaPermission() {
        List<String> missing = new ArrayList<>();
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_IMAGES);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_VIDEO);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_AUDIO);
            }
            if (
                Build.VERSION.SDK_INT >= 34 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) != PackageManager.PERMISSION_GRANTED
            ) {
                missing.add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED);
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }

        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), MEDIA_PERMISSION_REQUEST);
        }
    }

    private class GalleryBridge {
        @JavascriptInterface
        public void openGallery() {
            runOnUiThread(() -> launchNativeGallery());
        }

        @JavascriptInterface
        public void listGallery(int offset, int limit) {
            new Thread(() -> sendGalleryIndex(offset, limit)).start();
        }

        @JavascriptInterface
        public void listMusic(int offset, int limit) {
            new Thread(() -> sendMusicIndex(offset, limit)).start();
        }

        @JavascriptInterface
        public void loadAsset(String uri, String mode) {
            new Thread(() -> sendGalleryAsset(uri, mode)).start();
        }

        @JavascriptInterface
        public void openWeb(String url) {
            runOnUiThread(() -> MainActivity.this.openWebPanel(url));
        }

        @JavascriptInterface
        public void openWebPanel(String url) {
            runOnUiThread(() -> MainActivity.this.openWebPanel(url));
        }

        @JavascriptInterface
        public boolean isWebTextureMode() {
            return WEB_TEXTURE_MODE;
        }

        @JavascriptInterface
        public void captureWebPanelFrame() {
            runOnUiThread(() -> captureBrowserFrame());
        }

        @JavascriptInterface
        public void tapWebPanelLocal(double xRatio, double yRatio) {
            runOnUiThread(() -> tapBrowserWindowLocal((float) xRatio, (float) yRatio));
        }

        @JavascriptInterface
        public void updateWebPanelFrame(int left, int top, int width, int height, boolean visible) {
            runOnUiThread(() -> updateWebPanelFrameInternal(left, top, width, height, visible));
        }

        @JavascriptInterface
        public void updateWebPanelFrameRatio(double leftRatio, double topRatio, double widthRatio, double heightRatio, boolean visible) {
            runOnUiThread(() -> {
                int rootWidth = rootLayout != null && rootLayout.getWidth() > 0 ? rootLayout.getWidth() : webView.getWidth();
                int rootHeight = rootLayout != null && rootLayout.getHeight() > 0 ? rootLayout.getHeight() : webView.getHeight();
                updateWebPanelFrameInternal(
                    (int) Math.round(leftRatio * rootWidth),
                    (int) Math.round(topRatio * rootHeight),
                    (int) Math.round(widthRatio * rootWidth),
                    (int) Math.round(heightRatio * rootHeight),
                    visible
                );
            });
        }

        @JavascriptInterface
        public void closeWebPanel() {
            runOnUiThread(() -> closeBrowserWindow());
        }

        @JavascriptInterface
        public void tapWebPanel(int x, int y) {
            runOnUiThread(() -> tapBrowserWindow(x, y));
        }

        @JavascriptInterface
        public void tapWebPanelRatio(double xRatio, double yRatio) {
            runOnUiThread(() -> {
                int rootWidth = rootLayout != null && rootLayout.getWidth() > 0 ? rootLayout.getWidth() : webView.getWidth();
                int rootHeight = rootLayout != null && rootLayout.getHeight() > 0 ? rootLayout.getHeight() : webView.getHeight();
                tapBrowserWindow(
                    (int) Math.round(xRatio * rootWidth),
                    (int) Math.round(yRatio * rootHeight)
                );
            });
        }

        @JavascriptInterface
        public void scrollWebPanel(int deltaY) {
            runOnUiThread(() -> scrollBrowserWindow(deltaY));
        }

        @JavascriptInterface
        public void setVrMode(boolean enabled) {
            runOnUiThread(() -> {
                if (vrSplitEnabled == enabled) return;
                vrSplitEnabled = enabled;
                if (browserPanelVisible) {
                    updateWebPanelFrameInternal(browserLeft, browserTop, browserWidth, browserHeight, true);
                }
                if (pointerOverlay != null) {
                    pointerOverlay.invalidate();
                }
            });
        }

        @JavascriptInterface
        public void navigateWebPanel(String direction) {
            runOnUiThread(() -> navigateBrowserItems(direction));
        }

        @JavascriptInterface
        public void updatePointerOverlay(
            double startXRatio,
            double startYRatio,
            double xRatio,
            double yRatio,
            double progress,
            boolean visible
        ) {
            runOnUiThread(() -> {
                if (pointerOverlay == null) return;
                int rootWidth = rootLayout != null && rootLayout.getWidth() > 0 ? rootLayout.getWidth() : webView.getWidth();
                int rootHeight = rootLayout != null && rootLayout.getHeight() > 0 ? rootLayout.getHeight() : webView.getHeight();
                pointerOverlay.update(
                    (float) (startXRatio * rootWidth),
                    (float) (startYRatio * rootHeight),
                    (float) (xRatio * rootWidth),
                    (float) (yRatio * rootHeight),
                    (float) progress,
                    visible
                );
            });
        }
    }

    private void openWebPanel(String url) {
        try {
            browserPageReady = false;
            browserHasContent = false;
            browserPanelVisible = true;
            browserLoadToken += 1;
            browserMode = "portrait";
            lastBrowserStateKey = "";
            browserCaptureEncoding = false;
            lastBrowserCaptureAt = 0L;
            lastBrowserTouchScrollAt = 0L;
            browserWindow.setVisibility(View.VISIBLE);
            browserWebView.setVisibility(View.VISIBLE);
            if (browserMirrorWindow != null) {
                browserMirrorWindow.setVisibility(vrSplitEnabled && !WEB_TEXTURE_MODE ? View.VISIBLE : View.GONE);
            }
            if (browserMirrorWebView != null) {
                browserMirrorWebView.setVisibility(View.VISIBLE);
            }
            ensureBrowserCaptureLayout();
            sendBrowserLoadingFrame();
            browserWebView.stopLoading();
            browserWebView.loadUrl(url);
            if (browserMirrorWebView != null) {
                browserMirrorWebView.stopLoading();
                browserMirrorWebView.loadUrl(url);
            }
            scheduleBrowserFrameBurst(700);
            if (pointerOverlay != null) {
                pointerOverlay.syncVisibility();
                pointerOverlay.invalidate();
            }
        } catch (Exception ignored) {
            // If the embedded browser fails, stay in the AR app.
        }
    }

    private void updateWebPanelFrameInternal(int left, int top, int width, int height, boolean visible) {
        if (browserWindow == null) return;
        if (WEB_TEXTURE_MODE) {
            browserPanelVisible = visible || browserPanelVisible;
            browserLeft = 0;
            browserTop = 0;
            browserWidth = BROWSER_CAPTURE_WIDTH;
            browserHeight = BROWSER_CAPTURE_HEIGHT;
            browserWindow.setVisibility(browserPanelVisible ? View.VISIBLE : View.GONE);
            if (pointerOverlay != null) {
                pointerOverlay.syncVisibility();
                pointerOverlay.invalidate();
            }
            return;
        }
        int nextLeft = left;
        int nextTop = top;
        int nextWidth = Math.max(1, width);
        int nextHeight = Math.max(1, height);
        boolean sizeChanged = Math.abs(nextWidth - browserWidth) > 2 || Math.abs(nextHeight - browserHeight) > 2;
        boolean positionChanged = Math.abs(nextLeft - browserLeft) > 1 || Math.abs(nextTop - browserTop) > 1;

        browserLeft = nextLeft;
        browserTop = nextTop;
        browserWidth = nextWidth;
        browserHeight = nextHeight;
        browserPanelVisible = visible;

        if (!visible) {
            if (browserWindow.getVisibility() != View.GONE) {
                browserWindow.setVisibility(View.GONE);
            }
            if (browserMirrorWindow != null && browserMirrorWindow.getVisibility() != View.GONE) {
                browserMirrorWindow.setVisibility(View.GONE);
            }
            if (pointerOverlay != null) {
                pointerOverlay.syncVisibility();
                pointerOverlay.invalidate();
            }
            return;
        }

        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) browserWindow.getLayoutParams();
        if (sizeChanged || params.width != browserWidth || params.height != browserHeight || params.leftMargin != 0 || params.topMargin != 0) {
            params.width = browserWidth;
            params.height = browserHeight;
            params.leftMargin = 0;
            params.topMargin = 0;
            browserWindow.setLayoutParams(params);
        }
        if (positionChanged || Math.abs(browserWindow.getX() - browserLeft) > 0.5f) {
            browserWindow.setX(browserLeft);
        }
        if (positionChanged || Math.abs(browserWindow.getY() - browserTop) > 0.5f) {
            browserWindow.setY(browserTop);
        }
        if (browserWindow.getVisibility() != View.VISIBLE) {
            browserWindow.setVisibility(View.VISIBLE);
        }
        if (browserMirrorWindow != null) {
            if (vrSplitEnabled) {
                int rootWidth = rootLayout != null && rootLayout.getWidth() > 0 ? rootLayout.getWidth() : webView.getWidth();
                int mirrorLeft = browserLeft + Math.max(1, rootWidth / 2);
                FrameLayout.LayoutParams mirrorParams = (FrameLayout.LayoutParams) browserMirrorWindow.getLayoutParams();
                if (sizeChanged || mirrorParams.width != browserWidth || mirrorParams.height != browserHeight || mirrorParams.leftMargin != 0 || mirrorParams.topMargin != 0) {
                    mirrorParams.width = browserWidth;
                    mirrorParams.height = browserHeight;
                    mirrorParams.leftMargin = 0;
                    mirrorParams.topMargin = 0;
                    browserMirrorWindow.setLayoutParams(mirrorParams);
                }
                if (positionChanged || Math.abs(browserMirrorWindow.getX() - mirrorLeft) > 0.5f) {
                    browserMirrorWindow.setX(mirrorLeft);
                }
                if (positionChanged || Math.abs(browserMirrorWindow.getY() - browserTop) > 0.5f) {
                    browserMirrorWindow.setY(browserTop);
                }
                if (browserMirrorWindow.getVisibility() != View.VISIBLE) {
                    browserMirrorWindow.setVisibility(View.VISIBLE);
                }
            } else if (browserMirrorWindow.getVisibility() != View.GONE) {
                browserMirrorWindow.setVisibility(View.GONE);
            }
        }
        if (pointerOverlay != null && (sizeChanged || positionChanged || pointerOverlay.getVisibility() == View.VISIBLE)) {
            pointerOverlay.syncVisibility();
            pointerOverlay.invalidate();
        }
    }

    private void tapBrowserWindow(int screenX, int screenY) {
        if (browserWebView == null || browserWindow == null || !browserPanelVisible) return;
        float localX = screenX - browserLeft;
        float localY = screenY - browserTop;
        dispatchBrowserTap(localX, localY);
    }

    private void tapBrowserWindowLocal(float xRatio, float yRatio) {
        if (browserWebView == null || !browserPanelVisible) return;
        ensureBrowserCaptureLayout();
        float safeX = Math.max(0f, Math.min(1f, xRatio));
        float safeY = Math.max(0f, Math.min(1f, yRatio));
        View target = getBrowserInteractionView();
        dispatchBrowserTap(safeX * Math.max(1, target.getWidth()), safeY * Math.max(1, target.getHeight()));
    }

    private View getBrowserInteractionView() {
        return browserCustomView != null ? browserCustomView : browserWebView;
    }

    private void dispatchBrowserTap(float localX, float localY) {
        if (browserWebView == null || !browserPanelVisible) return;
        if (!WEB_TEXTURE_MODE) {
            ensureLiveBrowserFrame();
        }
        View target = getBrowserInteractionView();
        int width = Math.max(1, target.getWidth());
        int height = Math.max(1, target.getHeight());
        if (localX < 0 || localY < 0 || localX > width || localY > height) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastBrowserTapAt < BROWSER_TAP_MIN_INTERVAL_MS) return;
        lastBrowserTapAt = now;
        target.setFocusable(true);
        target.setFocusableInTouchMode(true);
        target.requestFocus();
        long downTime = now;
        MotionEvent down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, localX, localY, 0);
        MotionEvent up = MotionEvent.obtain(downTime, downTime + 44, MotionEvent.ACTION_UP, localX, localY, 0);
        target.dispatchTouchEvent(down);
        target.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
        if (vrSplitEnabled && browserMirrorWebView != null && browserMirrorWindow != null && browserMirrorWindow.getVisibility() == View.VISIBLE && browserCustomView == null) {
            browserMirrorWebView.requestFocus();
            MotionEvent mirrorDown = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, localX, localY, 0);
            MotionEvent mirrorUp = MotionEvent.obtain(downTime, downTime + 44, MotionEvent.ACTION_UP, localX, localY, 0);
            browserMirrorWebView.dispatchTouchEvent(mirrorDown);
            browserMirrorWebView.dispatchTouchEvent(mirrorUp);
            mirrorDown.recycle();
            mirrorUp.recycle();
        }
        ensureVideoPlaybackAfterTap(localX, localY);
        if (browserCustomView == null) {
            updateKeyboardForTap(localX, localY);
        }
        scheduleBrowserFrameBurst(90);
    }

    private void ensureVideoPlaybackAfterTap(float localX, float localY) {
        if (browserWebView == null || !browserPanelVisible) return;
        if (browserCustomView != null) return;
        float xRatio = Math.max(0f, Math.min(1f, localX / Math.max(1f, browserWebView.getWidth())));
        float yRatio = Math.max(0f, Math.min(1f, localY / Math.max(1f, browserWebView.getHeight())));
        String script =
            "(function(rx,ry){"
                + "try{"
                + "var href=String(location.href||'');"
                + "if(href.indexOf('youtube.')<0&&href.indexOf('youtu.be')<0)return false;"
                + "var x=Math.max(0,Math.min(window.innerWidth-1,rx*window.innerWidth));"
                + "var y=Math.max(0,Math.min(window.innerHeight-1,ry*window.innerHeight));"
                + "var el=document.elementFromPoint(x,y);"
                + "var video=(el&&el.closest&&el.closest('video'))||document.querySelector('video');"
                + "if(video){video.autoplay=true;var p=video.play();if(p&&p.catch)p.catch(function(){});return true;}"
                + "if(window.__handArPlayOnce){return window.__handArPlayOnce();}"
                + "}catch(e){}"
                + "return false;"
                + "})(" + xRatio + "," + yRatio + ");";
        browserWebView.evaluateJavascript(script, null);
        browserWebView.postDelayed(() -> browserWebView.evaluateJavascript(script, null), 260);
        if (vrSplitEnabled && browserMirrorWebView != null) {
            browserMirrorWebView.evaluateJavascript(script, null);
            browserMirrorWebView.postDelayed(() -> browserMirrorWebView.evaluateJavascript(script, null), 260);
        }
    }

    private void updateKeyboardForTap(float localX, float localY) {
        if (browserWebView == null) return;
        float xRatio = Math.max(0f, Math.min(1f, localX / Math.max(1f, browserWebView.getWidth())));
        float yRatio = Math.max(0f, Math.min(1f, localY / Math.max(1f, browserWebView.getHeight())));
        String script =
            "(function(rx,ry){"
                + "var x=Math.max(0,Math.min(window.innerWidth-1,rx*window.innerWidth));"
                + "var y=Math.max(0,Math.min(window.innerHeight-1,ry*window.innerHeight));"
                + "var el=document.elementFromPoint(x,y);"
                + "var target=el&&el.closest?el.closest('input,textarea,select,[contenteditable=\"true\"],[role=\"textbox\"]'):null;"
                + "if(target){try{target.focus({preventScroll:true});}catch(e){try{target.focus();}catch(_){}}return true;}"
                + "return false;"
                + "})(" + xRatio + "," + yRatio + ");";
        browserWebView.postDelayed(() -> browserWebView.evaluateJavascript(script, value -> {
            InputMethodManager inputManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (inputManager == null) return;
            if ("true".equals(value)) {
                browserWebView.requestFocus();
                inputManager.showSoftInput(browserWebView, InputMethodManager.SHOW_IMPLICIT);
            } else {
                inputManager.hideSoftInputFromWindow(browserWebView.getWindowToken(), 0);
            }
        }), 90);
    }

    private void scrollBrowserWindow(int deltaY) {
        if (browserWebView == null || browserWindow == null || !browserPanelVisible) return;
        if (!WEB_TEXTURE_MODE) {
            if ("shorts".equals(browserMode)) {
                dispatchBrowserShortsSwipe(deltaY);
            } else {
                scrollBrowserDom(deltaY);
            }
            return;
        }
        int safeDelta = Math.max(-72, Math.min(72, deltaY));
        browserWebView.evaluateJavascript(
            "(function(d){"
                + "var cx=window.innerWidth/2,cy=window.innerHeight/2;"
                + "var under=document.elementsFromPoint?document.elementsFromPoint(cx,cy):[];"
                + "var all=[].slice.call(document.querySelectorAll('*'));"
                + "var best=null,bestScore=-1;"
                + "function score(el){"
                + "if(!el||el===document.documentElement)return -1;"
                + "var st=getComputedStyle(el);"
                + "var can=/(auto|scroll|overlay)/.test(st.overflowY)&&el.scrollHeight>el.clientHeight+8;"
                + "if(!can)return -1;"
                + "var r=el.getBoundingClientRect();"
                + "var area=Math.max(0,Math.min(r.right,innerWidth)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,innerHeight)-Math.max(r.top,0));"
                + "return area+(under.indexOf(el)>=0?innerWidth*innerHeight:0);"
                + "}"
                + "for(var i=0;i<all.length;i++){var s=score(all[i]);if(s>bestScore){bestScore=s;best=all[i];}}"
                + "var root=document.scrollingElement||document.documentElement||document.body;"
                + "var el=best||root;"
                + "try{el.scrollBy({top:d,left:0,behavior:'auto'});}catch(e){el.scrollTop+=d;}"
                + "try{root.scrollBy(0,d);}catch(e){}"
                + "try{window.dispatchEvent(new WheelEvent('wheel',{deltaY:d,bubbles:true,cancelable:true}));}catch(e){}"
                + "})(\"" + safeDelta + "\"*1);",
            null
        );
        browserWebView.scrollBy(0, safeDelta);
        scheduleBrowserFrameBurst(70);
    }

    private void navigateBrowserItems(String direction) {
        if (browserWebView == null || browserWindow == null || !browserPanelVisible) return;
        String safeDirection = direction == null ? "down" : direction.toLowerCase();
        if (!"up".equals(safeDirection) && !"down".equals(safeDirection) && !"left".equals(safeDirection) && !"right".equals(safeDirection)) {
            safeDirection = "down";
        }
        if ("shorts".equals(browserMode) && ("up".equals(safeDirection) || "down".equals(safeDirection))) {
            dispatchBrowserShortsSwipe("down".equals(safeDirection) ? 1 : -1);
            return;
        }

        String script = "(function(dir){"
            + "function q(s){return [].slice.call(document.querySelectorAll(s));}"
            + "function visible(el){if(!el||!el.getBoundingClientRect)return false;var r=el.getBoundingClientRect();var st=getComputedStyle(el);return r.width>34&&r.height>22&&r.bottom>0&&r.right>0&&r.top<innerHeight&&r.left<innerWidth&&st.display!=='none'&&st.visibility!=='hidden'&&Number(st.opacity)!==0;}"
            + "function key(el){var r=el.getBoundingClientRect();return Math.round(r.left)+'/'+Math.round(r.top)+'/'+Math.round(r.width)+'/'+Math.round(r.height);}"
            + "function selectors(){var h=location.hostname;var list=[];"
            + "if(/youtube|youtu\\.be/.test(h)){list=['ytd-rich-item-renderer','ytd-video-renderer','ytd-compact-video-renderer','ytm-rich-item-renderer','ytm-compact-video-renderer','yt-lockup-view-model','a[href*=\"/watch\"]','a[href*=\"/shorts\"]','button','[role=\"button\"]','input'];}"
            + "else if(/spotify/.test(h)){list=['[data-testid=\"tracklist-row\"]','[role=\"row\"]','a[href*=\"/track/\"]','a[href*=\"/playlist/\"]','a[href*=\"/album/\"]','button','[role=\"button\"]'];}"
            + "else if(/google/.test(h)){list=['.g','.MjjYud','[data-sokoban-container]','a[href]','button','input','textarea','[role=\"button\"]'];}"
            + "else{list=['article','li','a[href]','button','input','textarea','select','[role=\"button\"]','[role=\"link\"]'];}"
            + "return list.join(',');}"
            + "function collect(){var raw=q(selectors());var seen={};var out=[];for(var i=0;i<raw.length;i++){var el=raw[i];if(!visible(el))continue;var r=el.getBoundingClientRect();var k=key(el);if(seen[k])continue;seen[k]=1;out.push(el);}out.sort(function(a,b){var ar=a.getBoundingClientRect(),br=b.getBoundingClientRect();return Math.abs(ar.top-br.top)>18?ar.top-br.top:ar.left-br.left;});return out;}"
            + "function clear(){q('[data-hand-ar-focus=\"1\"]').forEach(function(el){el.removeAttribute('data-hand-ar-focus');el.style.outline='';el.style.outlineOffset='';el.style.boxShadow='';el.style.borderRadius='';});}"
            + "function paint(el){clear();el.setAttribute('data-hand-ar-focus','1');el.style.outline='3px solid #1edcff';el.style.outlineOffset='4px';el.style.boxShadow='0 0 0 6px rgba(30,220,255,.22)';el.style.borderRadius='10px';try{el.focus({preventScroll:true});}catch(e){try{el.focus();}catch(_){}}try{el.scrollIntoView({block:'center',inline:'center',behavior:'smooth'});}catch(e){el.scrollIntoView(false);}}"
            + "var items=collect();if(!items.length){try{window.scrollBy({top:(dir==='up'?-220:220),left:(dir==='left'?-220:(dir==='right'?220:0)),behavior:'smooth'});}catch(e){window.scrollBy(0,dir==='up'?-220:220);}return false;}"
            + "var current=window.__handArFocusedElement||document.querySelector('[data-hand-ar-focus=\"1\"]');var idx=items.indexOf(current);if(idx<0&&window.__handArItemIndex>=0&&window.__handArItemIndex<items.length){idx=window.__handArItemIndex;}"
            + "var step=(dir==='up'||dir==='left')?-1:1;if(idx<0){idx=step>0?0:items.length-1;}else{idx=Math.max(0,Math.min(items.length-1,idx+step));}"
            + "window.__handArItemIndex=idx;window.__handArFocusedElement=items[idx];paint(items[idx]);return true;"
            + "})(" + JSONObject.quote(safeDirection) + ");";
        browserWebView.evaluateJavascript(script, null);
        if (vrSplitEnabled && browserMirrorWebView != null) {
            browserMirrorWebView.evaluateJavascript(script, null);
        }
        scheduleBrowserFrameBurst(90);
    }

    private void scrollBrowserDom(int deltaY) {
        if (browserWebView == null || !browserPanelVisible) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastBrowserTouchScrollAt < BROWSER_TOUCH_SCROLL_MIN_INTERVAL_MS) return;
        lastBrowserTouchScrollAt = now;
        int safeDelta = Math.max(-14, Math.min(14, deltaY));
        browserWebView.evaluateJavascript(
            "(function(d){"
                + "d=Number(d)||0;"
                + "var cx=window.innerWidth/2,cy=window.innerHeight/2;"
                + "var under=document.elementsFromPoint?document.elementsFromPoint(cx,cy):[];"
                + "var all=[].slice.call(document.querySelectorAll('*'));"
                + "var best=null,bestScore=-1;"
                + "function score(el){"
                + "if(!el||el===document.documentElement)return -1;"
                + "var st=getComputedStyle(el);"
                + "var can=/(auto|scroll|overlay)/.test(st.overflowY)&&el.scrollHeight>el.clientHeight+8;"
                + "if(!can)return -1;"
                + "var r=el.getBoundingClientRect();"
                + "var area=Math.max(0,Math.min(r.right,innerWidth)-Math.max(r.left,0))*Math.max(0,Math.min(r.bottom,innerHeight)-Math.max(r.top,0));"
                + "return area+(under.indexOf(el)>=0?innerWidth*innerHeight:0);"
                + "}"
                + "for(var i=0;i<all.length;i++){var s=score(all[i]);if(s>bestScore){bestScore=s;best=all[i];}}"
                + "var root=document.scrollingElement||document.documentElement||document.body;"
                + "var el=best||root;"
                + "try{el.scrollBy({top:d,left:0,behavior:'auto'});}catch(e){try{el.scrollTop+=d;}catch(_){}}"
                + "if(el!==root){try{root.scrollBy(0,d);}catch(e){}}"
                + "})(\"" + safeDelta + "\"*1);",
            null
        );
        browserWebView.scrollBy(0, safeDelta);
        if (vrSplitEnabled && browserMirrorWebView != null) {
            browserMirrorWebView.evaluateJavascript(
                "(function(d){"
                    + "d=Number(d)||0;"
                    + "var root=document.scrollingElement||document.documentElement||document.body;"
                    + "try{root.scrollBy({top:d,left:0,behavior:'auto'});}catch(e){try{root.scrollTop+=d;}catch(_){}}"
                    + "})(\"" + safeDelta + "\"*1);",
                null
            );
            browserMirrorWebView.scrollBy(0, safeDelta);
        }
    }

    private void dispatchBrowserShortsSwipe(int deltaY) {
        if (browserWebView == null || !browserPanelVisible) return;
        ensureLiveBrowserFrame();
        long now = SystemClock.uptimeMillis();
        if (now - lastBrowserTouchScrollAt < BROWSER_SHORTS_SWIPE_MIN_INTERVAL_MS) return;
        lastBrowserTouchScrollAt = now;

        int width = Math.max(1, browserWebView.getWidth());
        int height = Math.max(1, browserWebView.getHeight());
        float x = width * 0.52f;
        boolean down = deltaY >= 0;
        float startY = height * (down ? 0.78f : 0.24f);
        float endY = height * (down ? 0.18f : 0.82f);

        long downTime = now;
        MotionEvent downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, startY, 0);
        browserWebView.dispatchTouchEvent(downEvent);
        downEvent.recycle();
        int steps = 6;
        for (int i = 1; i <= steps; i += 1) {
            long eventTime = downTime + 18L * i;
            float t = i / (float) steps;
            float y = startY + (endY - startY) * t;
            MotionEvent move = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_MOVE, x, y, 0);
            browserWebView.dispatchTouchEvent(move);
            move.recycle();
        }
        long upTime = downTime + 18L * (steps + 1);
        MotionEvent up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, endY, 0);
        browserWebView.dispatchTouchEvent(up);
        up.recycle();
        if (vrSplitEnabled && browserMirrorWebView != null && browserMirrorWindow != null && browserMirrorWindow.getVisibility() == View.VISIBLE) {
            MotionEvent mirrorDown = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, startY, 0);
            browserMirrorWebView.dispatchTouchEvent(mirrorDown);
            mirrorDown.recycle();
            for (int i = 1; i <= steps; i += 1) {
                long eventTime = downTime + 18L * i;
                float t = i / (float) steps;
                float y = startY + (endY - startY) * t;
                MotionEvent mirrorMove = MotionEvent.obtain(downTime, eventTime, MotionEvent.ACTION_MOVE, x, y, 0);
                browserMirrorWebView.dispatchTouchEvent(mirrorMove);
                mirrorMove.recycle();
            }
            MotionEvent mirrorUp = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, endY, 0);
            browserMirrorWebView.dispatchTouchEvent(mirrorUp);
            mirrorUp.recycle();
        }
    }

    private void ensureBrowserCaptureLayout() {
        if (browserWindow == null || browserWebView == null || !WEB_TEXTURE_MODE) return;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) browserWindow.getLayoutParams();
        if (params.width != BROWSER_CAPTURE_WIDTH || params.height != BROWSER_CAPTURE_HEIGHT) {
            params.width = BROWSER_CAPTURE_WIDTH;
            params.height = BROWSER_CAPTURE_HEIGHT;
            params.leftMargin = 0;
            params.topMargin = 0;
            browserWindow.setLayoutParams(params);
        }
        browserLeft = 0;
        browserTop = 0;
        browserWidth = BROWSER_CAPTURE_WIDTH;
        browserHeight = BROWSER_CAPTURE_HEIGHT;
        browserWindow.setTranslationX(-BROWSER_CAPTURE_WIDTH - dp(64));
        browserWindow.setTranslationY(0);
        browserWindow.setVisibility(browserPanelVisible ? View.VISIBLE : View.GONE);
        int widthSpec = View.MeasureSpec.makeMeasureSpec(BROWSER_CAPTURE_WIDTH, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(BROWSER_CAPTURE_HEIGHT, View.MeasureSpec.EXACTLY);
        browserWindow.measure(widthSpec, heightSpec);
        browserWindow.layout(0, 0, BROWSER_CAPTURE_WIDTH, BROWSER_CAPTURE_HEIGHT);
        browserWebView.measure(widthSpec, heightSpec);
        browserWebView.layout(0, 0, BROWSER_CAPTURE_WIDTH, BROWSER_CAPTURE_HEIGHT);
    }

    private void ensureLiveBrowserFrame() {
        if (browserWindow == null || browserWebView == null || WEB_TEXTURE_MODE) return;
        int width = Math.max(1, browserWidth);
        int height = Math.max(1, browserHeight);
        int widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY);
        int heightSpec = View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY);
        browserWindow.measure(widthSpec, heightSpec);
        browserWebView.measure(widthSpec, heightSpec);
        if (browserMirrorWindow != null && browserMirrorWebView != null && vrSplitEnabled) {
            browserMirrorWindow.measure(widthSpec, heightSpec);
            browserMirrorWebView.measure(widthSpec, heightSpec);
        }
    }

    private void sendBrowserLoadingFrame() {
        if (!WEB_TEXTURE_MODE || webView == null) return;
        evaluateJs("window.receiveNativeWebPanelFrame&&window.receiveNativeWebPanelFrame({loading:true})");
    }

    private void scheduleBrowserFrameBurst(long initialDelayMs) {
        if (!WEB_TEXTURE_MODE || browserWebView == null || !browserPanelVisible) return;
        long[] offsets = new long[] {
            Math.max(0L, initialDelayMs),
            Math.max(0L, initialDelayMs) + 260L,
            Math.max(0L, initialDelayMs) + 760L,
            Math.max(0L, initialDelayMs) + 1500L,
            Math.max(0L, initialDelayMs) + 2600L
        };
        for (long offset : offsets) {
            browserWebView.postDelayed(() -> captureBrowserFrame(), offset);
        }
    }

    private void captureBrowserFrame() {
        if (!WEB_TEXTURE_MODE || browserWebView == null || !browserPanelVisible) return;
        if (!browserPageReady) {
            sendBrowserLoadingFrame();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (browserCaptureEncoding || now - lastBrowserCaptureAt < BROWSER_CAPTURE_MIN_INTERVAL_MS) return;
        browserCaptureEncoding = true;
        lastBrowserCaptureAt = now;

        try {
            ensureBrowserCaptureLayout();
            final Bitmap bitmap = Bitmap.createBitmap(BROWSER_CAPTURE_WIDTH, BROWSER_CAPTURE_HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.rgb(5, 8, 13));
            browserWebView.draw(canvas);
            new Thread(() -> {
                try {
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, BROWSER_CAPTURE_QUALITY, output);
                    bitmap.recycle();
                    String dataUrl = "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
                    evaluateJs(
                        "window.receiveNativeWebPanelFrame&&window.receiveNativeWebPanelFrame({\"width\":"
                            + BROWSER_CAPTURE_WIDTH
                            + ",\"height\":"
                            + BROWSER_CAPTURE_HEIGHT
                            + ",\"dataUrl\":\""
                            + dataUrl
                            + "\"})"
                    );
                } catch (Exception ignored) {
                    runOnUiThread(() -> sendBrowserLoadingFrame());
                } finally {
                    browserCaptureEncoding = false;
                }
            }).start();
        } catch (Exception ignored) {
            browserCaptureEncoding = false;
            sendBrowserLoadingFrame();
        }
    }

    private class PointerOverlayView extends View {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint loadingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF browserRect = new RectF();
        private float startX = 0f;
        private float startY = 0f;
        private float x = 0f;
        private float y = 0f;
        private float progress = 0f;
        private boolean active = false;

        PointerOverlayView(Activity activity) {
            super(activity);
            fillPaint.setColor(Color.argb(132, 5, 8, 14));
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setColor(Color.argb(230, 255, 255, 255));
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(dp(2));
            progressPaint.setColor(Color.rgb(30, 220, 255));
            progressPaint.setStyle(Paint.Style.STROKE);
            progressPaint.setStrokeWidth(dp(4));
            progressPaint.setStrokeCap(Paint.Cap.ROUND);
            dotPaint.setColor(Color.WHITE);
            dotPaint.setStyle(Paint.Style.FILL);
            linePaint.setColor(Color.rgb(30, 220, 255));
            linePaint.setAlpha(230);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(dp(3));
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            textPaint.setColor(Color.WHITE);
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTextSize(dp(13));
            textPaint.setFakeBoldText(true);
            loadingPaint.setColor(Color.argb(232, 5, 8, 14));
            loadingPaint.setStyle(Paint.Style.FILL);
        }

        void update(float nextStartX, float nextStartY, float nextX, float nextY, float nextProgress, boolean visible) {
            startX = nextStartX;
            startY = nextStartY;
            x = nextX;
            y = nextY;
            progress = Math.max(0f, Math.min(1f, nextProgress));
            active = visible;
            syncVisibility();
            invalidate();
            bringToFront();
        }

        void syncVisibility() {
            setVisibility(active || (!WEB_TEXTURE_MODE && browserPanelVisible) ? View.VISIBLE : View.GONE);
            if (getVisibility() == View.VISIBLE) {
                bringToFront();
            }
        }

        private float controlX() {
            float radius = dp(20);
            float xRight = browserLeft + browserWidth + dp(34);
            if (xRight + radius > getWidth() - dp(8)) {
                xRight = browserLeft - dp(34);
            }
            if (xRight - radius < dp(8)) {
                xRight = Math.max(dp(28), Math.min(getWidth() - dp(28), browserLeft + browserWidth - dp(26)));
            }
            return xRight;
        }

        private float controlY(boolean down) {
            return browserTop + browserHeight * (down ? 0.74f : 0.25f);
        }

        private float controlMidY() {
            float radius = dp(20);
            return Math.max(radius + dp(8), Math.min(getHeight() - radius - dp(8), browserTop + browserHeight * 0.5f));
        }

        private float controlSpread() {
            return dp(60);
        }

        private float controlUpY() {
            float radius = dp(20);
            return Math.max(radius + dp(8), Math.min(getHeight() - radius - dp(8), controlMidY() - controlSpread()));
        }

        private float controlDownY() {
            float radius = dp(20);
            return Math.max(radius + dp(8), Math.min(getHeight() - radius - dp(8), controlMidY() + controlSpread()));
        }

        private float controlLeftX() {
            float radius = dp(20);
            return Math.max(radius + dp(8), Math.min(getWidth() - radius - dp(8), controlX() - controlSpread()));
        }

        private float controlRightX() {
            float radius = dp(20);
            return Math.max(radius + dp(8), Math.min(getWidth() - radius - dp(8), controlX() + controlSpread()));
        }

        private float closeControlX() {
            return browserLeft + browserWidth / 2f;
        }

        private float closeControlY() {
            float radius = dp(20);
            float yTop = browserTop - dp(34);
            if (yTop - radius < dp(8)) {
                yTop = browserTop + dp(28);
            }
            return Math.max(radius + dp(8), Math.min(getHeight() - radius - dp(8), yTop));
        }

        private int browserControlDirectionAt(float pointX, float pointY) {
            if (!browserPanelVisible) return 0;
            float xControl = controlX();
            float radius = dp(28);
            float upDistance = (float) Math.hypot(pointX - xControl, pointY - controlY(false));
            if (upDistance <= radius) return -1;
            float downDistance = (float) Math.hypot(pointX - xControl, pointY - controlY(true));
            if (downDistance <= radius) return 1;
            return 0;
        }

        private void maybeScrollBrowserControl() {
            int direction = browserControlDirectionAt(x, y);
            if (active && browserPageReady && direction != 0) {
                scrollBrowserWindow(direction * dp(5));
            }
        }

        private void drawBrowserFrame(Canvas canvas) {
            if (!browserPanelVisible) return;
            browserRect.set(browserLeft, browserTop, browserLeft + browserWidth, browserTop + browserHeight);
            strokePaint.setColor(Color.rgb(30, 220, 255));
            strokePaint.setStrokeWidth(dp(2));
            canvas.drawRoundRect(browserRect, dp(8), dp(8), strokePaint);
            strokePaint.setStrokeWidth(dp(1.2f));
            float[][] handlePoints = new float[][] {
                { browserRect.left, browserRect.top },
                { browserRect.right, browserRect.top },
                { browserRect.right, browserRect.bottom },
                { browserRect.left, browserRect.bottom },
                { browserRect.centerX(), browserRect.top },
                { browserRect.right, browserRect.centerY() },
                { browserRect.centerX(), browserRect.bottom },
                { browserRect.left, browserRect.centerY() }
            };
            for (int index = 0; index < handlePoints.length; index += 1) {
                boolean corner = index < 4;
                fillPaint.setColor(corner ? Color.rgb(30, 220, 255) : Color.rgb(250, 204, 80));
                canvas.drawCircle(handlePoints[index][0], handlePoints[index][1], corner ? dp(7) : dp(5), fillPaint);
            }
            fillPaint.setColor(Color.argb(132, 5, 8, 14));
            strokePaint.setColor(Color.argb(230, 255, 255, 255));
            strokePaint.setStrokeWidth(dp(2));
        }

        private void drawBrowserLoading(Canvas canvas) {
            if (!browserPanelVisible || browserPageReady) return;
            browserRect.set(browserLeft, browserTop, browserLeft + browserWidth, browserTop + browserHeight);
            canvas.drawRoundRect(browserRect, dp(8), dp(8), loadingPaint);
            strokePaint.setColor(Color.argb(190, 30, 220, 255));
            strokePaint.setStrokeWidth(dp(2));
            canvas.drawRoundRect(browserRect, dp(8), dp(8), strokePaint);
            float spinnerRadius = dp(19);
            float spinnerTop = browserRect.centerY() - dp(58);
            float spinnerLeft = browserRect.centerX() - spinnerRadius;
            float spinnerProgress = (SystemClock.uptimeMillis() % 900L) / 900f;
            progressPaint.setStrokeWidth(dp(4));
            canvas.drawArc(
                spinnerLeft,
                spinnerTop,
                spinnerLeft + spinnerRadius * 2,
                spinnerTop + spinnerRadius * 2,
                -90 + 360 * spinnerProgress,
                250,
                false,
                progressPaint
            );
            strokePaint.setColor(Color.argb(230, 255, 255, 255));
            strokePaint.setStrokeWidth(dp(2));
            textPaint.setTextSize(dp(14));
            canvas.drawText("Carregando pagina...", browserRect.centerX(), browserRect.centerY() - dp(10), textPaint);
            textPaint.setTextSize(dp(11));
            textPaint.setFakeBoldText(false);
            canvas.drawText("Aguarde ate o conteudo aparecer", browserRect.centerX(), browserRect.centerY() + dp(14), textPaint);
            textPaint.setFakeBoldText(true);
        }

        private void drawBrowserControls(Canvas canvas) {
            if (!browserPanelVisible) return;
            float xControl = controlX();
            drawBrowserControl(canvas, closeControlX(), closeControlY(), "x");
            drawBrowserControl(canvas, xControl, controlUpY(), "^");
            drawBrowserControl(canvas, xControl, controlDownY(), "v");
            drawBrowserControl(canvas, controlLeftX(), controlMidY(), "<");
            drawBrowserControl(canvas, controlRightX(), controlMidY(), ">");
        }

        private void drawBrowserControl(Canvas canvas, float centerX, float centerY, String label) {
            float radius = dp(26);
            canvas.drawCircle(centerX, centerY, radius, fillPaint);
            strokePaint.setColor(Color.rgb(30, 220, 255));
            strokePaint.setStrokeWidth(dp(2));
            canvas.drawCircle(centerX, centerY, radius, strokePaint);
            strokePaint.setColor(Color.argb(230, 255, 255, 255));
            strokePaint.setStrokeWidth(dp(2));
            textPaint.setTextSize(dp(24));
            textPaint.setFakeBoldText(true);
            float baseline = centerY + dp(8);
            if (label.equals("^")) {
                baseline = centerY + dp(9);
            } else if (label.equals("v")) {
                baseline = centerY - dp(3);
            }
            canvas.drawText(label, centerX, baseline, textPaint);
        }

        private void drawPointer(Canvas canvas) {
            canvas.drawLine(startX, startY, x, y, linePaint);
            canvas.drawCircle(x, y, dp(16), fillPaint);
            canvas.drawCircle(x, y, dp(16), strokePaint);
            if (progress > 0f) {
                canvas.drawArc(x - dp(21), y - dp(21), x + dp(21), y + dp(21), -90, 360 * progress, false, progressPaint);
            }
            canvas.drawCircle(x, y, dp(3.5f), dotPaint);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!WEB_TEXTURE_MODE) {
                drawBrowserFrame(canvas);
                drawBrowserLoading(canvas);
                drawBrowserControls(canvas);
                if (vrSplitEnabled) {
                    canvas.save();
                    canvas.translate(getWidth() / 2f, 0f);
                    drawBrowserFrame(canvas);
                    drawBrowserLoading(canvas);
                    drawBrowserControls(canvas);
                    canvas.restore();
                }
            }
            if (!WEB_TEXTURE_MODE && browserPanelVisible && !browserPageReady) {
                postInvalidateOnAnimation();
            }
            if (!active) return;
            drawPointer(canvas);
            if (vrSplitEnabled) {
                canvas.save();
                canvas.translate(getWidth() / 2f, 0f);
                drawPointer(canvas);
                canvas.restore();
            }
        }
    }

    private void launchNativeGallery() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "image/*", "video/*", "audio/*" });
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(intent, "Selecionar midia"), NATIVE_GALLERY_REQUEST);
        } catch (Exception error) {
            webView.evaluateJavascript("window.receiveNativeGalleryFiles([])", null);
        }
    }

    private boolean hasMediaPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED
                || (
                    Build.VERSION.SDK_INT >= 34 &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
                );
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private static class MediaItem {
        String id;
        String name;
        String type;
        String nativeUri;
        String thumbDataUrl;
        long size;
        long dateAdded;
        long durationMs;
    }

    private void sendGalleryIndex(int offset, int limit) {
        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(20, Math.min(limit, 120));
        if (!hasMediaPermission()) {
            evaluateJs("window.receiveNativeGalleryIndex({items:[],hasMore:false,nextOffset:" + safeOffset + ",permission:false})");
            return;
        }

        int targetCount = safeOffset + safeLimit + 1;
        List<MediaItem> items = new ArrayList<>();
        items.addAll(queryMediaCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/jpeg", targetCount, false));
        items.addAll(queryMediaCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/mp4", targetCount, true));
        items.addAll(queryMediaCollection(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/mpeg", targetCount, true));
        Collections.sort(items, (first, second) -> Long.compare(second.dateAdded, first.dateAdded));

        int end = Math.min(items.size(), safeOffset + safeLimit);
        boolean hasMore = items.size() > end;
        StringBuilder json = new StringBuilder();
        json.append("{\"items\":[");
        boolean first = true;
        for (int index = safeOffset; index < end; index += 1) {
            if (!first) json.append(",");
            appendGalleryItemJson(json, items.get(index));
            first = false;
        }
        json.append("],\"hasMore\":").append(hasMore ? "true" : "false");
        json.append(",\"nextOffset\":").append(end);
        json.append(",\"permission\":true}");
        evaluateJs("window.receiveNativeGalleryIndex(" + json + ")");
    }

    private void sendMusicIndex(int offset, int limit) {
        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(20, Math.min(limit, 120));
        if (!hasMediaPermission()) {
            evaluateJs("window.receiveNativeMusicIndex({items:[],hasMore:false,nextOffset:" + safeOffset + ",permission:false})");
            return;
        }

        List<MediaItem> items = queryMediaCollection(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/mpeg", safeOffset + safeLimit + 1, true);
        int end = Math.min(items.size(), safeOffset + safeLimit);
        boolean hasMore = items.size() > end;
        StringBuilder json = new StringBuilder();
        json.append("{\"items\":[");
        boolean first = true;
        for (int index = safeOffset; index < end; index += 1) {
            if (!first) json.append(",");
            appendGalleryItemJson(json, items.get(index));
            first = false;
        }
        json.append("],\"hasMore\":").append(hasMore ? "true" : "false");
        json.append(",\"nextOffset\":").append(end);
        json.append(",\"permission\":true}");
        evaluateJs("window.receiveNativeMusicIndex(" + json + ")");
    }

    private List<MediaItem> queryMediaCollection(Uri collection, String fallbackType, int targetCount, boolean includeDuration) {
        List<MediaItem> items = new ArrayList<>();
        String[] projection = includeDuration
            ? new String[] {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED,
                MediaStore.MediaColumns.DURATION
            }
            : new String[] {
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_ADDED
            };

        try (Cursor cursor = getContentResolver().query(
            collection,
            projection,
            null,
            null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC"
        )) {
            if (cursor == null) return items;
            int idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int typeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE);
            int sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE);
            int dateIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED);
            int durationIndex = includeDuration ? cursor.getColumnIndex(MediaStore.MediaColumns.DURATION) : -1;

            while (cursor.moveToNext() && items.size() < targetCount) {
                long id = cursor.getLong(idIndex);
                Uri uri = ContentUris.withAppendedId(collection, id);
                MediaItem item = new MediaItem();
                item.nativeUri = uri.toString();
                item.id = "gallery:" + item.nativeUri;
                item.name = cursor.getString(nameIndex);
                item.type = cursor.getString(typeIndex);
                if (item.type == null || item.type.isEmpty()) item.type = fallbackType;
                item.size = Math.max(0L, cursor.getLong(sizeIndex));
                item.dateAdded = cursor.getLong(dateIndex);
                item.durationMs = durationIndex >= 0 ? Math.max(0L, cursor.getLong(durationIndex)) : 0L;
                item.thumbDataUrl = item.type.startsWith("audio/") ? "" : createThumbnailDataUrl(uri);
                items.add(item);
            }
        } catch (Exception ignored) {
            // Return the items that were readable.
        }
        return items;
    }

    private String createThumbnailDataUrl(Uri uri) {
        if (Build.VERSION.SDK_INT < 29) return "";
        try {
            Bitmap bitmap = getContentResolver().loadThumbnail(uri, new Size(512, 512), null);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output);
            bitmap.recycle();
            return "data:image/jpeg;base64," + Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP);
        } catch (Exception ignored) {
            return "";
        }
    }

    private void sendGalleryAsset(String uriValue, String mode) {
        try {
            Uri uri = Uri.parse(uriValue);
            byte[] bytes = readUriBytes(uri);
            String type = getContentResolver().getType(uri);
            if (type == null) type = "application/octet-stream";
            String name = getDisplayName(uri);
            String dataUrl = "data:" + type + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
            StringBuilder json = new StringBuilder();
            appendFileJson(json, "gallery:" + uriValue, name, type, bytes.length, dataUrl, uriValue);
            evaluateJs("window.receiveNativeGalleryAsset(" + json + ",\"" + jsonEscape(mode == null ? "select" : mode) + "\")");
        } catch (Exception ignored) {
            evaluateJs("window.receiveNativeGalleryAsset({},\"" + jsonEscape(mode == null ? "select" : mode) + "\")");
        }
    }

    private void appendGalleryItemJson(StringBuilder json, MediaItem item) {
        json.append("{");
        json.append("\"id\":\"").append(jsonEscape(item.id)).append("\",");
        json.append("\"name\":\"").append(jsonEscape(item.name == null ? "midia-da-galeria" : item.name)).append("\",");
        json.append("\"type\":\"").append(jsonEscape(item.type == null ? "application/octet-stream" : item.type)).append("\",");
        json.append("\"size\":").append(item.size).append(",");
        json.append("\"durationMs\":").append(item.durationMs).append(",");
        json.append("\"nativeUri\":\"").append(jsonEscape(item.nativeUri)).append("\",");
        json.append("\"thumbDataUrl\":\"").append(jsonEscape(item.thumbDataUrl == null ? "" : item.thumbDataUrl)).append("\"");
        json.append("}");
    }

    private void evaluateJs(String script) {
        runOnUiThread(() -> webView.evaluateJavascript(script, null));
    }

    private void handlePermissionRequest(PermissionRequest request) {
        boolean cameraGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED;
        if (cameraGranted) {
            request.grant(request.getResources());
            return;
        }

        pendingPermissionRequest = request;
        ActivityCompat.requestPermissions(this, new String[] { Manifest.permission.CAMERA }, CAMERA_PERMISSION_REQUEST);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == MEDIA_PERMISSION_REQUEST) {
            evaluateJs("window.requestNativeGalleryIndex && window.requestNativeGalleryIndex(true)");
            return;
        }

        if (requestCode != CAMERA_PERMISSION_REQUEST || pendingPermissionRequest == null) return;

        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            pendingPermissionRequest.grant(pendingPermissionRequest.getResources());
        } else {
            pendingPermissionRequest.deny();
        }
        pendingPermissionRequest = null;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == NATIVE_GALLERY_REQUEST) {
            handleNativeGalleryResult(resultCode, data);
            return;
        }
        if (requestCode != FILE_CHOOSER_REQUEST || filePathCallback == null) return;

        Uri[] results = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                results = new Uri[count];
                for (int index = 0; index < count; index += 1) {
                    results[index] = data.getClipData().getItemAt(index).getUri();
                }
            } else if (data.getData() != null) {
                results = new Uri[] { data.getData() };
            }
        }

        filePathCallback.onReceiveValue(results);
        filePathCallback = null;
    }

    private void handleNativeGalleryResult(int resultCode, @Nullable Intent data) {
        if (resultCode != RESULT_OK || data == null) {
            webView.evaluateJavascript("window.receiveNativeGalleryFiles([])", null);
            return;
        }

        List<Uri> uris = new ArrayList<>();
        if (data.getClipData() != null) {
            int count = data.getClipData().getItemCount();
            for (int index = 0; index < count; index += 1) {
                uris.add(data.getClipData().getItemAt(index).getUri());
            }
        } else if (data.getData() != null) {
            uris.add(data.getData());
        }

        StringBuilder json = new StringBuilder("[");
        boolean first = true;
        for (Uri uri : uris) {
            try {
                byte[] bytes = readUriBytes(uri);
                String type = getContentResolver().getType(uri);
                if (type == null) type = "application/octet-stream";
                String name = getDisplayName(uri);
                String dataUrl = "data:" + type + ";base64," + Base64.encodeToString(bytes, Base64.NO_WRAP);
                if (!first) json.append(",");
                appendFileJson(json, "native:" + uri.toString(), name, type, bytes.length, dataUrl, uri.toString());
                first = false;
            } catch (Exception ignored) {
                // Ignore files that are too large or unreadable in this prototype bridge.
            }
        }
        json.append("]");
        webView.evaluateJavascript("window.receiveNativeGalleryFiles(" + json + ")", null);
    }

    private byte[] readUriBytes(Uri uri) throws Exception {
        try (InputStream input = getContentResolver().openInputStream(uri);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (input == null) throw new IllegalStateException("Sem acesso ao arquivo");
            byte[] buffer = new byte[8192];
            long total = 0L;
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BRIDGE_FILE_BYTES) {
                    throw new IllegalStateException("Arquivo muito grande");
                }
                output.write(buffer, 0, read);
            }
            return output.toByteArray();
        }
    }

    private String getDisplayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIndex >= 0) {
                    String name = cursor.getString(nameIndex);
                    if (name != null && !name.isEmpty()) return name;
                }
            }
        } catch (Exception ignored) {
            // Fallback below.
        }
        String fallback = uri.getLastPathSegment();
        return fallback == null || fallback.isEmpty() ? "midia-da-galeria" : fallback;
    }

    private void appendFileJson(
        StringBuilder json,
        String id,
        String name,
        String type,
        long size,
        String dataUrl,
        String nativeUri
    ) {
        json.append("{");
        json.append("\"id\":\"").append(jsonEscape(id)).append("\",");
        json.append("\"name\":\"").append(jsonEscape(name)).append("\",");
        json.append("\"type\":\"").append(jsonEscape(type)).append("\",");
        json.append("\"size\":").append(size).append(",");
        json.append("\"nativeUri\":\"").append(jsonEscape(nativeUri == null ? "" : nativeUri)).append("\",");
        json.append("\"dataUrl\":\"").append(jsonEscape(dataUrl)).append("\"");
        json.append("}");
    }

    private String jsonEscape(String value) {
        StringBuilder escaped = new StringBuilder();
        for (int index = 0; index < value.length(); index += 1) {
            char c = value.charAt(index);
            switch (c) {
                case '\\':
                    escaped.append("\\\\");
                    break;
                case '"':
                    escaped.append("\\\"");
                    break;
                case '\n':
                    escaped.append("\\n");
                    break;
                case '\r':
                    escaped.append("\\r");
                    break;
                case '\t':
                    escaped.append("\\t");
                    break;
                default:
                    escaped.append(c);
                    break;
            }
        }
        return escaped.toString();
    }

    @Override
    protected void onDestroy() {
        if (webView != null) {
            webView.destroy();
        }
        super.onDestroy();
    }
}
