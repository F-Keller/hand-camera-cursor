package com.handcamera.ar;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Presentation;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.YuvImage;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.MediaPlayer;
import android.graphics.ImageFormat;
import android.net.Uri;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.Range;
import android.util.Size;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.view.Display;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebResourceRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.google.cardboard.sdk.CardboardViewApi;
import com.google.cardboard.sdk.nativetypes.EyeTextureDescription;
import com.google.cardboard.sdk.nativetypes.EyeType;
import com.google.cardboard.sdk.nativetypes.Mesh;
import com.google.cardboard.sdk.utils.MathUtils;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class CardboardVrActivity extends Activity {
    private static final int CAMERA_PERMISSION_REQUEST = 42;
    private static final int MEDIA_PERMISSION_REQUEST = 43;
    private static final int YOUTUBE_PORTRAIT_WIDTH = 720;
    private static final int YOUTUBE_PORTRAIT_HEIGHT = 1280;
    private static final int YOUTUBE_LANDSCAPE_WIDTH = 1280;
    private static final int YOUTUBE_LANDSCAPE_HEIGHT = 720;
    private static final String VERIFIED_YOUTUBE_VR_PANEL_MODE =
        "YOUTUBE_LIVE_WEBVIEW_VR_PANEL_VERIFIED_2026_06_11";
    private static final String[] WEB_KINDS = {
        "youtube",
        "google",
        "spotify",
        "meet",
        "tiktok",
        "whatsapp"
    };
    private static final String[] WEB_URLS = {
        "https://m.youtube.com/?app=m&persist_app=1",
        "https://www.google.com/",
        "https://open.spotify.com/",
        "https://meet.google.com/",
        "https://www.tiktok.com/",
        "https://web.whatsapp.com/"
    };

    private GLSurfaceView glView;
    private FrameLayout rootLayout;
    private WebView youtubeWebView;
    private WebView youtubeRightWebView;
    private FrameLayout youtubeVrLayer;
    private Surface youtubeVirtualSurface;
    private VirtualDisplay youtubeVirtualDisplay;
    private Presentation youtubePresentation;
    private VrInteractionOverlayView interactionOverlayView;
    private NativeVrRenderer renderer;
    private Handler uiHandler;
    private HandlerThread cameraThread;
    private Handler cameraHandler;
    private HandlerThread handThread;
    private Handler handHandler;
    private CameraDevice cameraDevice;
    private CameraCaptureSession captureSession;
    private Surface cameraSurface;
    private ImageReader handImageReader;
    private HandFrameAnalyzer handAnalyzer;
    private int cameraSensorOrientation = 90;
    private Size cameraPreviewSize = new Size(1920, 1080);
    private Size handAnalysisSize = new Size(480, 360);
    private CameraCharacteristics activeCameraCharacteristics;
    private String[] galleryItems = new String[] {"Permissao da galeria pendente"};
    private String[] musicItems = new String[] {"Permissao de musicas pendente"};
    private Bitmap[] galleryThumbnails = new Bitmap[0];
    private Uri[] galleryUris = new Uri[0];
    private Uri[] musicUris = new Uri[0];
    private boolean youtubeCaptureActive;
    private boolean youtubePanelRequested;
    private boolean youtubeHadUsableFrame;
    private int youtubeCaptureWidth = 540;
    private int youtubeCaptureHeight = 960;
    private int youtubeVirtualWidth = YOUTUBE_PORTRAIT_WIDTH;
    private int youtubeVirtualHeight = YOUTUBE_PORTRAIT_HEIGHT;
    private boolean youtubeVirtualDisplayCreating;
    private String youtubeMode = "home";
    private final Runnable youtubeCaptureRunnable = this::captureYoutubeFrameLoop;
    private final WebSurfaceSlot[] webSlots = new WebSurfaceSlot[WEB_KINDS.length];
    private float lastYoutubeOverlayCenterX = Float.NaN;
    private float lastYoutubeOverlayCenterY = Float.NaN;
    private float lastYoutubeOverlayHalfWidth = Float.NaN;
    private float lastYoutubeOverlayHalfHeight = Float.NaN;
    private boolean lastYoutubeOverlayVisible;
    private String lastYoutubeOverlayMode = "";
    private float lastPointerClipX = Float.NaN;
    private float lastPointerClipY = Float.NaN;
    private boolean lastPointerVisible;
    private boolean lastPointerPinch;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setImmersiveSticky();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams layout = getWindow().getAttributes();
        layout.screenBrightness = 1f;
        getWindow().setAttributes(layout);

        uiHandler = new Handler(Looper.getMainLooper());
        initWebSlots();
        renderer = new NativeVrRenderer(this, new YoutubeBrowserController());
        rootLayout = new FrameLayout(this);
        glView = new GLSurfaceView(this);
        glView.setEGLContextClientVersion(2);
        glView.setPreserveEGLContextOnPause(true);
        glView.setRenderer(renderer);
        glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        rootLayout.addView(
            glView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setupYoutubeWebView();
        interactionOverlayView = new VrInteractionOverlayView(this);
        interactionOverlayView.setVisibility(View.GONE);
        rootLayout.addView(
            interactionOverlayView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(rootLayout);
    }

    @Override
    protected void onResume() {
        super.onResume();
        setImmersiveSticky();
        startCameraThread();
        glView.onResume();
        renderer.resumeHeadTracker();
        renderer.setCameraStarter(this::startCameraWhenTextureReady);
        requestMediaPermissionsIfNeeded();
        loadMediaItemsAsync();
        preloadCoreWebApps();
    }

    @Override
    protected void onPause() {
        renderer.setCameraStarter(null);
        closeCamera();
        renderer.pauseHeadTracker();
        glView.onPause();
        pauseAllWebMedia();
        stopCameraThread();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (glView != null && renderer != null) {
            glView.queueEvent(renderer::shutdown);
        }
        if (youtubeWebView != null) {
            youtubeWebView.destroy();
            youtubeWebView = null;
        }
        if (youtubeRightWebView != null) {
            youtubeRightWebView.destroy();
            youtubeRightWebView = null;
        }
        releaseAllWebVirtualDisplays(true);
        releaseYoutubeVirtualDisplay(true);
        super.onDestroy();
    }

    private void initWebSlots() {
        for (int i = 0; i < WEB_KINDS.length; i += 1) {
            WebSurfaceSlot slot = new WebSurfaceSlot();
            slot.kind = WEB_KINDS[i];
            slot.url = WEB_URLS[i];
            slot.width = YOUTUBE_PORTRAIT_WIDTH;
            slot.height = YOUTUBE_PORTRAIT_HEIGHT;
            slot.mode = "home";
            webSlots[i] = slot;
        }
    }

    private static int webSlotIndex(String kind) {
        if (kind == null) return -1;
        String normalized = "chrome".equals(kind) ? "google" : kind;
        for (int i = 0; i < WEB_KINDS.length; i += 1) {
            if (WEB_KINDS[i].equals(normalized)) return i;
        }
        return -1;
    }

    private static boolean isWebKind(String kind) {
        return webSlotIndex(kind) >= 0;
    }

    private WebSurfaceSlot webSlotFor(String kind) {
        int index = webSlotIndex(kind);
        return index < 0 ? null : webSlots[index];
    }

    private static boolean isBlankWebUrl(String url) {
        if (url == null) return true;
        String normalized = url.trim().toLowerCase(Locale.US);
        return normalized.isEmpty()
            || "about:blank".equals(normalized)
            || normalized.startsWith("data:text/html");
    }

    private void preloadCoreWebApps() {
        ensureWebLoaded("youtube", false);
    }

    private static final class WebSurfaceSlot {
        String kind;
        String url;
        String mode;
        WebView webView;
        FrameLayout container;
        View customView;
        WebChromeClient.CustomViewCallback customViewCallback;
        Surface surface;
        VirtualDisplay virtualDisplay;
        Presentation presentation;
        boolean creating;
        boolean panelRequested;
        int width;
        int height;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private void setupYoutubeWebView() {
        youtubeVrLayer = new FrameLayout(this);
        youtubeVrLayer.setVisibility(View.GONE);
        youtubeVrLayer.setClipChildren(false);
        youtubeVrLayer.setClipToPadding(false);
        rootLayout.addView(
            youtubeVrLayer,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        hideYoutubeOverlay();
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createYoutubeWebView(Context webContext, boolean mirror) {
        WebView webView = new WebView(webContext);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccess(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setTextZoom(76);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36");
        if (Build.VERSION.SDK_INT >= 21) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        webView.setBackgroundColor(Color.BLACK);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setInitialScale(86);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                if (!mirror) {
                    updateYoutubeModeFromUrl(url);
                    renderer.setYoutubeLoading(true);
                    youtubeHadUsableFrame = false;
                    syncYoutubeMirrorTo(url);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (mirror) {
                    injectYoutubeTvNavigation(view);
                    muteYoutubeMirror();
                    return;
                }
                updateYoutubeModeFromUrl(url);
                renderer.setYoutubeLoading(false);
                injectYoutubeTvNavigation();
                syncYoutubeMirrorTo(url);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onShowCustomView(View view, WebChromeClient.CustomViewCallback callback) {
                // The VR panel already changes to 16:9 for long videos. Letting
                // YouTube move playback to a fullscreen View breaks our texture.
                if (callback != null) callback.onCustomViewHidden();
            }
        });
        return webView;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createWebAppView(Context webContext, WebSurfaceSlot slot) {
        WebView webView = new WebView(webContext);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccess(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        settings.setBlockNetworkLoads(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setDisplayZoomControls(false);
        settings.setTextZoom(textZoomForKind(slot.kind));
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setUserAgentString(userAgentForKind(slot.kind, WebSettings.getDefaultUserAgent(webContext)));
        if (Build.VERSION.SDK_INT >= 21) {
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        }
        CookieManager.getInstance().setAcceptCookie(true);
        webView.setBackgroundColor(Color.BLACK);
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        webView.setInitialScale(initialScaleForKind(slot.kind));
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request == null || request.getUrl() == null ? null : request.getUrl().toString();
                return shouldLoadInSameWebView(view, slot, url);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return shouldLoadInSameWebView(view, slot, url);
            }

            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                updateWebModeFromUrl(slot, url);
                if (renderer != null) renderer.setWebLoading(slot.kind, true);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                updateWebModeFromUrl(slot, url);
                if (renderer != null) renderer.setWebLoading(slot.kind, false);
                injectWebTvNavigation(view, slot.kind);
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest request) {
                if (request == null) return;
                uiHandler.post(() -> {
                    try {
                        request.grant(request.getResources());
                    } catch (RuntimeException ignored) {
                    }
                });
            }

            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message resultMsg) {
                if (view == null || resultMsg == null) return false;
                WebView popup = new WebView(view.getContext());
                popup.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView popupView, WebResourceRequest request) {
                        String url = request == null || request.getUrl() == null ? null : request.getUrl().toString();
                        return shouldLoadInSameWebView(view, slot, url);
                    }

                    @Override
                    public boolean shouldOverrideUrlLoading(WebView popupView, String url) {
                        return shouldLoadInSameWebView(view, slot, url);
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(popup);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onShowCustomView(View view, WebChromeClient.CustomViewCallback callback) {
                showWebCustomView(slot, view, callback);
            }

            @Override
            public void onHideCustomView() {
                hideWebCustomView(slot, false);
            }
        });
        return webView;
    }

    private boolean shouldLoadInSameWebView(WebView view, WebSurfaceSlot slot, String url) {
        String normalized = normalizeWebUrlForKind(slot == null ? null : slot.kind, url);
        if (normalized == null) return true;
        if (!normalized.equals(url)) {
            view.loadUrl(normalized);
            return true;
        }
        return false;
    }

    private void showWebCustomView(WebSurfaceSlot slot, View view, WebChromeClient.CustomViewCallback callback) {
        if (slot == null || view == null || slot.container == null) {
            if (callback != null) callback.onCustomViewHidden();
            return;
        }
        hideWebCustomView(slot, true);
        slot.customView = view;
        slot.customViewCallback = callback;
        if (slot.webView != null) slot.webView.setVisibility(View.GONE);
        slot.container.addView(
            view,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        slot.mode = "video";
        if (renderer != null && glView != null) {
            glView.queueEvent(() -> renderer.setWebMode(slot.kind, "video"));
        }
    }

    private void hideWebCustomView(WebSurfaceSlot slot) {
        hideWebCustomView(slot, true);
    }

    private void hideWebCustomView(WebSurfaceSlot slot, boolean notifyCallback) {
        if (slot == null) return;
        if (slot.customView != null && slot.container != null) {
            slot.container.removeView(slot.customView);
        }
        if (slot.webView != null) slot.webView.setVisibility(View.VISIBLE);
        if (notifyCallback && slot.customViewCallback != null) {
            try {
                slot.customViewCallback.onCustomViewHidden();
            } catch (RuntimeException ignored) {
            }
        }
        slot.customView = null;
        slot.customViewCallback = null;
    }

    private static String userAgentForKind(String kind, String defaultUserAgent) {
        String modernMobile = defaultUserAgent == null || defaultUserAgent.trim().isEmpty()
            ? "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
            : defaultUserAgent.replace("; wv", "").replace("Version/4.0 ", "");
        if ("youtube".equals(kind) || "tiktok".equals(kind) || "meet".equals(kind) || "google".equals(kind)) {
            return modernMobile;
        }
        if ("whatsapp".equals(kind) || "spotify".equals(kind)) {
            return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36";
        }
        return modernMobile;
    }

    private static String normalizeWebUrlForKind(String kind, String url) {
        if (url == null) return null;
        String clean = url.trim();
        if (clean.isEmpty()) return null;
        String lower = clean.toLowerCase(Locale.US);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            Uri uri = Uri.parse(clean);
            String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.US);
            if ("youtube".equals(kind) && "youtu.be".equals(host)) {
                String id = uri.getLastPathSegment();
                return id == null || id.trim().isEmpty()
                    ? "https://m.youtube.com/"
                    : "https://m.youtube.com/watch?v=" + id;
            }
            return clean;
        }
        if (lower.startsWith("intent://")) {
            try {
                Intent intent = Intent.parseUri(clean, Intent.URI_INTENT_SCHEME);
                String fallback = intent.getStringExtra("browser_fallback_url");
                if (fallback != null && !fallback.trim().isEmpty()) {
                    return normalizeWebUrlForKind(kind, fallback);
                }
            } catch (Exception ignored) {
            }
            return "youtube".equals(kind) ? "https://m.youtube.com/" : null;
        }
        if ("youtube".equals(kind)
            && (lower.startsWith("youtube://") || lower.startsWith("vnd.youtube:") || lower.startsWith("market:"))) {
            return "https://m.youtube.com/";
        }
        return null;
    }

    private static int textZoomForKind(String kind) {
        if ("spotify".equals(kind) || "whatsapp".equals(kind)) return 68;
        if ("google".equals(kind) || "meet".equals(kind)) return 74;
        return 76;
    }

    private static int initialScaleForKind(String kind) {
        if ("spotify".equals(kind) || "whatsapp".equals(kind)) return 74;
        if ("google".equals(kind) || "meet".equals(kind)) return 82;
        return 86;
    }

    private void openWebApp(String kind) {
        ensureWebLoaded(kind, true);
    }

    private void ensureWebLoaded(String kind, boolean panelRequested) {
        WebSurfaceSlot slot = webSlotFor(kind);
        if (slot == null) return;
        uiHandler.post(() -> {
            slot.panelRequested = slot.panelRequested || panelRequested;
            updateWebModeFromUrl(slot, slot.webView == null ? slot.url : slot.webView.getUrl());
            ensureWebVirtualDisplay(slot);
            if (slot.webView == null) return;
            slot.webView.onResume();
            slot.webView.resumeTimers();
            String current = slot.webView.getUrl();
            if (isBlankWebUrl(current)) {
                if (renderer != null) renderer.setWebLoading(slot.kind, true);
                slot.webView.loadUrl(slot.url);
            } else {
                if (renderer != null) renderer.setWebLoading(slot.kind, false);
                injectWebTvNavigation(slot.webView, slot.kind);
            }
        });
    }

    private void ensureWebVirtualDisplay(WebSurfaceSlot slot) {
        if (slot.virtualDisplay != null || slot.creating) return;
        slot.creating = true;
        uiHandler.post(() -> {
            try {
                SurfaceTexture surfaceTexture = renderer == null ? null : renderer.getWebSurfaceTexture(slot.kind);
                if (surfaceTexture == null) {
                    slot.creating = false;
                    uiHandler.postDelayed(() -> ensureWebVirtualDisplay(slot), 120L);
                    return;
                }
                createWebVirtualDisplay(slot, surfaceTexture, slot.width, slot.height, null);
            } finally {
                slot.creating = false;
            }
        });
    }

    private void recreateWebVirtualDisplayForMode(WebSurfaceSlot slot, int width, int height) {
        uiHandler.post(() -> {
            SurfaceTexture surfaceTexture = renderer == null ? null : renderer.getWebSurfaceTexture(slot.kind);
            if (surfaceTexture == null) return;
            // Verified functional: YouTube/Shorts must resize the live WebView surface.
            // Recreating or replacing it with a Canvas mock breaks playback and navigation.
            resizeWebVirtualDisplay(slot, surfaceTexture, width, height);
        });
    }

    private void resizeWebVirtualDisplay(WebSurfaceSlot slot, SurfaceTexture surfaceTexture, int width, int height) {
        if (slot == null || surfaceTexture == null) return;
        slot.width = width;
        slot.height = height;
        surfaceTexture.setDefaultBufferSize(width, height);
        int density = Math.max(320, getResources().getDisplayMetrics().densityDpi);
        if (slot.virtualDisplay != null) {
            slot.virtualDisplay.resize(width, height, density);
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT);
        if (slot.webView != null) {
            slot.webView.setLayoutParams(params);
            slot.webView.requestLayout();
            injectWebTvNavigation(slot.webView, slot.kind);
        }
        if (slot.container != null) {
            slot.container.requestLayout();
        }
    }

    private void createWebVirtualDisplay(WebSurfaceSlot slot, SurfaceTexture surfaceTexture, int width, int height, String initialUrl) {
        releaseWebVirtualDisplay(slot, true);
        slot.width = width;
        slot.height = height;
        surfaceTexture.setDefaultBufferSize(width, height);
        slot.surface = new Surface(surfaceTexture);
        DisplayManager displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (displayManager == null) return;
        slot.virtualDisplay = displayManager.createVirtualDisplay(
            "HandCameraWeb-" + slot.kind,
            width,
            height,
            Math.max(320, getResources().getDisplayMetrics().densityDpi),
            slot.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        if (slot.virtualDisplay == null) return;
        Display display = slot.virtualDisplay.getDisplay();
        slot.presentation = new Presentation(this, display);
        FrameLayout container = new FrameLayout(slot.presentation.getContext());
        container.setBackgroundColor(Color.BLACK);
        slot.container = container;
        slot.webView = createWebAppView(slot.presentation.getContext(), slot);
        container.addView(
            slot.webView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        slot.presentation.setContentView(container);
        slot.presentation.show();
        String targetUrl = initialUrl == null || initialUrl.trim().isEmpty() ? slot.url : initialUrl;
        slot.webView.loadUrl(targetUrl);
    }

    private void releaseAllWebVirtualDisplays(boolean destroyWebView) {
        for (WebSurfaceSlot slot : webSlots) {
            releaseWebVirtualDisplay(slot, destroyWebView);
        }
    }

    private void releaseWebVirtualDisplay(WebSurfaceSlot slot, boolean destroyWebView) {
        if (slot == null) return;
        pauseWebMedia(slot);
        hideWebCustomView(slot);
        if (slot.presentation != null) {
            slot.presentation.dismiss();
            slot.presentation = null;
        }
        if (destroyWebView && slot.webView != null) {
            slot.webView.destroy();
        }
        slot.webView = null;
        if (slot.virtualDisplay != null) {
            slot.virtualDisplay.release();
            slot.virtualDisplay = null;
        }
        if (slot.surface != null) {
            slot.surface.release();
            slot.surface = null;
        }
        slot.container = null;
        slot.mode = "home";
    }

    private void pauseWebMedia(WebSurfaceSlot slot) {
        if (slot == null || slot.webView == null) return;
        pauseWebViewMedia(slot.webView);
    }

    private void pauseWebViewMedia(WebView webView) {
        if (webView == null) return;
        try {
            webView.evaluateJavascript(
                "(function(){try{Array.prototype.forEach.call(document.querySelectorAll('video,audio'),function(v){try{v.pause();v.muted=true;v.src='';v.load&&v.load();}catch(e){}});}catch(e){}})();",
                null);
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.onPause();
            webView.pauseTimers();
        } catch (RuntimeException ignored) {
        }
    }

    private void pauseAllWebMedia() {
        for (WebSurfaceSlot slot : webSlots) {
            pauseWebMedia(slot);
        }
        pauseWebViewMedia(youtubeWebView);
        pauseWebViewMedia(youtubeRightWebView);
    }

    private void sendWebCommand(String kind, String command) {
        WebSurfaceSlot slot = webSlotFor(kind);
        if (slot == null) return;
        uiHandler.post(() -> {
            if (slot.webView == null) {
                ensureWebLoaded(kind, true);
                return;
            }
            injectWebTvNavigation(slot.webView, slot.kind);
            String escaped = command.replace("\\", "\\\\").replace("'", "\\'");
            slot.webView.evaluateJavascript("window.__hcVrNav && window.__hcVrNav('" + escaped + "');", value -> {
                probeWebUrl(slot);
            });
        });
    }

    private void tapWeb(String kind, float xRatio, float yRatio) {
        WebSurfaceSlot slot = webSlotFor(kind);
        if (slot == null) return;
        uiHandler.post(() -> {
            if (slot.webView == null) return;
            dispatchWebTap(slot.webView, xRatio, yRatio);
            uiHandler.postDelayed(() -> probeWebUrl(slot), 350L);
        });
    }

    private void closeWebIfUnused(String kind) {
        WebSurfaceSlot slot = webSlotFor(kind);
        if (slot == null) return;
        uiHandler.post(() -> {
            slot.panelRequested = false;
            releaseWebVirtualDisplay(slot, true);
            if (renderer != null) renderer.setWebLoading(slot.kind, true);
        });
    }

    private void probeWebUrl(WebSurfaceSlot slot) {
        if (slot == null || slot.webView == null) return;
        slot.webView.evaluateJavascript("location.href", value -> {
            if (value == null) return;
            String clean = value;
            if (clean.length() >= 2 && clean.startsWith("\"") && clean.endsWith("\"")) {
                clean = clean.substring(1, clean.length() - 1).replace("\\/", "/");
            }
            updateWebModeFromUrl(slot, clean);
        });
    }

    private void updateWebModeFromUrl(WebSurfaceSlot slot, String url) {
        if (slot == null) return;
        String nextMode = "home";
        String value = url == null ? "" : url;
        if ("youtube".equals(slot.kind)) {
            if (value.contains("/shorts/")) {
                nextMode = "shorts";
            } else if (value.contains("/watch") || value.contains("/embed/")) {
                nextMode = "video";
            }
        } else if ("tiktok".equals(slot.kind)) {
            nextMode = "shorts";
        }
        slot.mode = nextMode;
        int nextWidth = "video".equals(nextMode) ? YOUTUBE_LANDSCAPE_WIDTH : YOUTUBE_PORTRAIT_WIDTH;
        int nextHeight = "video".equals(nextMode) ? YOUTUBE_LANDSCAPE_HEIGHT : YOUTUBE_PORTRAIT_HEIGHT;
        if (nextWidth != slot.width || nextHeight != slot.height) {
            slot.width = nextWidth;
            slot.height = nextHeight;
            if (slot.virtualDisplay != null) {
                recreateWebVirtualDisplayForMode(slot, nextWidth, nextHeight);
            }
        }
        if (renderer != null && glView != null) {
            glView.queueEvent(() -> renderer.setWebMode(slot.kind, slot.mode));
        }
    }

    private void injectWebTvNavigation(WebView targetWebView, String kind) {
        if (targetWebView == null) return;
        targetWebView.evaluateJavascript(
            "(function(){"
                + "if(window.__hcVrNav)return;"
                + "window.__hcVrFocusIndex=0;"
                + "window.__hcVrLastJump=0;"
                + "function key(name){try{document.dispatchEvent(new KeyboardEvent('keydown',{key:name,bubbles:true,cancelable:true}));}catch(e){}}"
                + "function prepareLinks(){try{Array.prototype.forEach.call(document.querySelectorAll('a[target]'),function(a){a.target='_self';});}catch(e){}}"
                + "function clickable(el){try{return el.closest('a[href],button,[role=\"button\"],input,textarea,select,video')||el.querySelector('a[href],button,[role=\"button\"],input,textarea,select,video')||el;}catch(e){return el;}}"
                + "function visible(el){var r=el.getBoundingClientRect();var s=getComputedStyle(el);return r.width>24&&r.height>18&&r.bottom>16&&r.top<innerHeight-16&&s.visibility!=='hidden'&&s.display!=='none'&&s.opacity!=='0';}"
                + "function nodes(){prepareLinks();var q='a[href*=\"/watch\"],a[href*=\"/shorts\"],a[href],button,input,textarea,select,[role=\"button\"],[tabindex],video,ytm-rich-item-renderer,ytm-video-with-context-renderer,ytd-rich-item-renderer,ytd-video-renderer,ytd-reel-item-renderer';var raw=Array.prototype.slice.call(document.querySelectorAll(q)).filter(visible);var seen=[];return raw.filter(function(el){var c=clickable(el),r=(c||el).getBoundingClientRect();var k=Math.round(r.left/8)+\":\"+Math.round(r.top/8)+\":\"+Math.round(r.width/8)+\":\"+Math.round(r.height/8);if(seen.indexOf(k)>=0)return false;seen.push(k);return true;});}"
                + "function clear(list){list.forEach(function(e){e.style.outline='';e.style.outlineOffset='';});}"
                + "function mark(el){var c=clickable(el)||el;c.style.outline='4px solid #1edcff';c.style.outlineOffset='3px';try{c.scrollIntoView({block:'center',inline:'center',behavior:'smooth'});}catch(e){c.scrollIntoView(false);}}"
                + "function maxScroll(){var d=document.documentElement,b=document.body;return Math.max(0,Math.max(d.scrollHeight,b?b.scrollHeight:0)-innerHeight);}"
                + "function safeScroll(delta){var next=Math.max(0,Math.min(maxScroll(),scrollY+delta));if(Math.abs(next-scrollY)<3)return false;window.scrollTo({top:next,behavior:'smooth'});return true;}"
                + "function fitVideo(){try{if(location.hostname.indexOf('youtube')<0)return;prepareLinks();var st=document.getElementById('__hcVrVideoFit');if(!st){st=document.createElement('style');st.id='__hcVrVideoFit';document.head.appendChild(st);}var watch=location.href.indexOf('/watch')>=0;st.textContent='html,body{background:#000!important;} ytm-app{background:#000!important;} video{object-fit:contain!important;max-width:100vw!important;max-height:100vh!important;} '+(watch?'#player,ytm-watch,ytm-single-column-watch-next-results-renderer{max-width:100vw!important;overflow:hidden!important;}':'');Array.prototype.forEach.call(document.querySelectorAll('video'),function(v){try{v.style.objectFit='contain';v.style.maxWidth='100vw';v.style.maxHeight='100vh';}catch(e){}});}catch(e){}}"
                + "setInterval(fitVideo,900);fitVideo();"
                + "window.__hcVrNav=function(cmd){"
                + "var verticalVideo=location.href.indexOf('/shorts/')>=0||location.hostname.indexOf('tiktok')>=0;"
                + "if(verticalVideo&&(cmd==='down'||cmd==='up')){var n=Date.now();if(n-window.__hcVrLastJump<700)return true;window.__hcVrLastJump=n;key(cmd==='down'?'ArrowDown':'ArrowUp');safeScroll((cmd==='down'?1:-1)*innerHeight*0.92);return true;}"
                + "var list=nodes();if(!list.length){safeScroll(cmd==='up'?-innerHeight*0.45:innerHeight*0.45);return false;}"
                + "var idx=Math.max(0,Math.min(list.length-1,window.__hcVrFocusIndex||0));"
                + "if(cmd==='down'||cmd==='right'){idx+=1;if(idx>=list.length){if(safeScroll(innerHeight*0.42)){window.__hcVrFocusIndex=Math.max(0,list.length-1);return true;}idx=list.length-1;}}"
                + "if(cmd==='up'||cmd==='left'){idx-=1;if(idx<0){if(safeScroll(-innerHeight*0.42)){window.__hcVrFocusIndex=0;return true;}idx=0;}}"
                + "window.__hcVrFocusIndex=Math.max(0,Math.min(list.length-1,idx));"
                + "clear(list);var el=list[window.__hcVrFocusIndex||0];if(!el)return false;mark(el);"
                + "if(cmd==='select'){var c=clickable(el)||el;try{c.focus&&c.focus({preventScroll:true});}catch(e){try{c.focus&&c.focus();}catch(x){}}setTimeout(function(){try{c.click&&c.click();}catch(e){}try{var v=c.tagName==='VIDEO'?c:document.querySelector('video');if(v){v.muted=false;v.play&&v.play();}}catch(e){}fitVideo();},30);}"
                + "return true;};"
                + "})();",
            null);
    }

    private void openYoutubeHome() {
        ensureYoutubeLoaded(true);
    }

    private void preloadYoutubeHome() {
        ensureYoutubeLoaded(false);
    }

    private void ensureYoutubeLoaded(boolean panelRequested) {
        uiHandler.post(() -> {
            youtubePanelRequested = youtubePanelRequested || panelRequested;
            updateYoutubeMode("home");
            ensureYoutubeVirtualDisplay();
            if (youtubeWebView == null) return;
            String current = youtubeWebView.getUrl();
            if (current == null || !current.contains("youtube.")) {
                youtubeWebView.loadUrl("https://m.youtube.com/");
            } else {
                renderer.setYoutubeLoading(false);
                injectYoutubeTvNavigation();
                syncYoutubeMirrorTo(current);
            }
        });
    }

    private void ensureYoutubeVirtualDisplay() {
        if (youtubeVirtualDisplay != null || youtubeVirtualDisplayCreating) return;
        youtubeVirtualDisplayCreating = true;
        uiHandler.post(() -> {
            try {
                SurfaceTexture surfaceTexture = renderer == null ? null : renderer.getYoutubeSurfaceTexture();
                if (surfaceTexture == null) {
                    youtubeVirtualDisplayCreating = false;
                    uiHandler.postDelayed(this::ensureYoutubeVirtualDisplay, 120L);
                    return;
                }
                createYoutubeVirtualDisplay(surfaceTexture, youtubeVirtualWidth, youtubeVirtualHeight, null);
            } finally {
                youtubeVirtualDisplayCreating = false;
            }
        });
    }

    private void recreateYoutubeVirtualDisplayForMode(int width, int height) {
        uiHandler.post(() -> {
            String currentUrl = youtubeWebView == null ? null : youtubeWebView.getUrl();
            SurfaceTexture surfaceTexture = renderer == null ? null : renderer.getYoutubeSurfaceTexture();
            if (surfaceTexture == null) return;
            releaseYoutubeVirtualDisplay(true);
            createYoutubeVirtualDisplay(surfaceTexture, width, height, currentUrl);
        });
    }

    private void createYoutubeVirtualDisplay(SurfaceTexture surfaceTexture, int width, int height, String initialUrl) {
        releaseYoutubeVirtualDisplay(true);
        youtubeVirtualWidth = width;
        youtubeVirtualHeight = height;
        surfaceTexture.setDefaultBufferSize(width, height);
        youtubeVirtualSurface = new Surface(surfaceTexture);
        DisplayManager displayManager = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        if (displayManager == null) return;
        youtubeVirtualDisplay = displayManager.createVirtualDisplay(
            "HandCameraYoutube",
            width,
            height,
            Math.max(320, getResources().getDisplayMetrics().densityDpi),
            youtubeVirtualSurface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        if (youtubeVirtualDisplay == null) return;
        Display display = youtubeVirtualDisplay.getDisplay();
        youtubePresentation = new Presentation(this, display);
        FrameLayout container = new FrameLayout(youtubePresentation.getContext());
        container.setBackgroundColor(Color.BLACK);
        youtubeWebView = createYoutubeWebView(youtubePresentation.getContext(), false);
        youtubeRightWebView = null;
        container.addView(
            youtubeWebView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        youtubePresentation.setContentView(container);
        youtubePresentation.show();
        String targetUrl = initialUrl == null || initialUrl.trim().isEmpty()
            ? "https://m.youtube.com/"
            : initialUrl;
        youtubeWebView.loadUrl(targetUrl);
    }

    private void releaseYoutubeVirtualDisplay(boolean destroyWebView) {
        uiHandler.removeCallbacks(youtubeCaptureRunnable);
        pauseWebViewMedia(youtubeWebView);
        pauseWebViewMedia(youtubeRightWebView);
        if (youtubePresentation != null) {
            youtubePresentation.dismiss();
            youtubePresentation = null;
        }
        if (destroyWebView && youtubeWebView != null) {
            youtubeWebView.destroy();
        }
        youtubeWebView = null;
        youtubeRightWebView = null;
        if (youtubeVirtualDisplay != null) {
            youtubeVirtualDisplay.release();
            youtubeVirtualDisplay = null;
        }
        if (youtubeVirtualSurface != null) {
            youtubeVirtualSurface.release();
            youtubeVirtualSurface = null;
        }
    }

    private void sendYoutubeCommand(String command) {
        uiHandler.post(() -> {
            if (youtubeWebView == null) return;
            injectYoutubeTvNavigation();
            String escaped = command.replace("\\", "\\\\").replace("'", "\\'");
            youtubeWebView.evaluateJavascript("window.__hcVrYoutubeNav && window.__hcVrYoutubeNav('" + escaped + "');", value -> {
                probeYoutubeUrl();
                syncYoutubeMirrorFromMasterDelayed(460L);
            });
            if (youtubeRightWebView != null) {
                youtubeRightWebView.evaluateJavascript("window.__hcVrYoutubeNav && window.__hcVrYoutubeNav('" + escaped + "');", value -> muteYoutubeMirror());
            }
            if ("select".equals(command)) {
                uiHandler.postDelayed(() -> resumeYoutubeVideos(youtubeWebView), 900L);
            }
        });
    }

    private void tapYoutube(float xRatio, float yRatio) {
        uiHandler.post(() -> {
            if (youtubeWebView == null) return;
            dispatchWebTap(youtubeWebView, xRatio, yRatio);
            dispatchWebTap(youtubeRightWebView, xRatio, yRatio);
            muteYoutubeMirror();
            uiHandler.postDelayed(this::probeYoutubeUrl, 350L);
            syncYoutubeMirrorFromMasterDelayed(520L);
        });
    }

    private void dispatchWebTap(WebView webView, float xRatio, float yRatio) {
        if (webView == null) return;
        int width = Math.max(1, webView.getWidth());
        int height = Math.max(1, webView.getHeight());
        float x = Math.max(0f, Math.min(1f, xRatio)) * width;
        float y = Math.max(0f, Math.min(1f, yRatio)) * height;
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 70L, MotionEvent.ACTION_UP, x, y, 0);
        webView.dispatchTouchEvent(down);
        webView.dispatchTouchEvent(up);
        down.recycle();
        up.recycle();
    }

    private void resumeYoutubeVideos(WebView webView) {
        if (webView == null) return;
        webView.evaluateJavascript(
            "(function(){Array.prototype.forEach.call(document.querySelectorAll('video'),function(v){try{v.muted=false;if(v.paused)v.play();}catch(e){}});})();",
            null);
    }

    private void muteYoutubeMirror() {
        if (youtubeRightWebView == null) return;
        youtubeRightWebView.evaluateJavascript(
            "(function(){Array.prototype.forEach.call(document.querySelectorAll('video'),function(v){try{v.muted=true;v.volume=0;}catch(e){}});})();",
            null);
    }

    private void syncYoutubeMirrorFromMasterDelayed(long delayMs) {
        uiHandler.postDelayed(() -> {
            if (youtubeWebView == null) return;
            syncYoutubeMirrorTo(youtubeWebView.getUrl());
        }, delayMs);
    }

    private void syncYoutubeMirrorTo(String url) {
        if (youtubeRightWebView == null || url == null || url.trim().isEmpty()) return;
        String current = youtubeRightWebView.getUrl();
        if (!url.equals(current)) {
            youtubeRightWebView.loadUrl(url);
        } else {
            muteYoutubeMirror();
        }
    }

    private void updateYoutubeOverlay(float centerX, float centerY, float halfWidth, float halfHeight, boolean visible, String mode) {
        lastYoutubeOverlayVisible = visible;
        lastYoutubeOverlayCenterX = centerX;
        lastYoutubeOverlayCenterY = centerY;
        lastYoutubeOverlayHalfWidth = halfWidth;
        lastYoutubeOverlayHalfHeight = halfHeight;
        lastYoutubeOverlayMode = String.valueOf(mode);
    }

    private void applyYoutubeOverlay(float centerX, float centerY, float halfWidth, float halfHeight, boolean visible, String mode) {
        updateYoutubeOverlay(centerX, centerY, halfWidth, halfHeight, visible, mode);
    }

    private void layoutEyeWebView(WebView webView, int left, int top, int width, int height) {
        if (webView == null || rootLayout == null) return;
        int screenWidth = Math.max(1, rootLayout.getWidth());
        int screenHeight = Math.max(1, rootLayout.getHeight());
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, height);
        params.leftMargin = Math.max(-width / 2, Math.min(left, screenWidth - width / 2));
        params.topMargin = Math.max(-height / 2, Math.min(top, screenHeight - height / 2));
        webView.setLayoutParams(params);
        webView.setVisibility(View.VISIBLE);
    }

    private void hideYoutubeOverlay() {
        lastYoutubeOverlayVisible = false;
        if (youtubeVrLayer != null) {
            youtubeVrLayer.setVisibility(View.GONE);
        }
    }

    private void updateInteractionOverlay(float clipX, float clipY, boolean visible, boolean pinch) {
        // Cursor is rendered in the VR scene. Keeping the old Android overlay
        // active creates a second interaction dot in headset mode.
    }

    private void closeYoutubeIfUnused() {
        uiHandler.post(() -> {
            youtubePanelRequested = false;
            hideYoutubeOverlay();
            uiHandler.removeCallbacks(youtubeCaptureRunnable);
        });
    }

    private void updateYoutubeModeFromUrl(String url) {
        if (url == null) return;
        if (url.contains("/shorts/")) {
            updateYoutubeMode("shorts");
        } else if (url.contains("/watch") || url.contains("/embed/")) {
            updateYoutubeMode("video");
        } else {
            updateYoutubeMode("home");
        }
    }

    private void updateYoutubeMode(String mode) {
        youtubeMode = mode == null ? "home" : mode;
        int nextWidth = "video".equals(youtubeMode) ? YOUTUBE_LANDSCAPE_WIDTH : YOUTUBE_PORTRAIT_WIDTH;
        int nextHeight = "video".equals(youtubeMode) ? YOUTUBE_LANDSCAPE_HEIGHT : YOUTUBE_PORTRAIT_HEIGHT;
        if (nextWidth != youtubeCaptureWidth || nextHeight != youtubeCaptureHeight) {
            youtubeCaptureWidth = nextWidth;
            youtubeCaptureHeight = nextHeight;
            if (youtubeVirtualDisplay != null) {
                recreateYoutubeVirtualDisplayForMode(nextWidth, nextHeight);
            }
        }
        if (glView != null && renderer != null) {
            glView.queueEvent(() -> renderer.setYoutubeMode(youtubeMode));
        }
    }

    private void layoutYoutubeWebView(int width, int height) {
        // Legacy overlay path intentionally disabled. YouTube now renders into a
        // VirtualDisplay-backed SurfaceTexture consumed by the VR renderer.
    }

    private void scheduleYoutubeCaptureBurst() {
        uiHandler.removeCallbacks(youtubeCaptureRunnable);
        if (renderer != null) {
            renderer.setYoutubeLoading(false);
        }
    }

    private void captureYoutubeFrameLoop() {
        if (!youtubeCaptureActive || youtubeWebView == null || glView == null || renderer == null) return;
        int width = Math.max(1, youtubeCaptureWidth);
        int height = Math.max(1, youtubeCaptureHeight);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.rgb(5, 8, 13));
        youtubeWebView.draw(canvas);
        if (isMostlyBlankYoutubeFrame(bitmap)) {
            if (youtubeHadUsableFrame) {
                bitmap.recycle();
                uiHandler.postDelayed(youtubeCaptureRunnable, youtubePanelRequested ? 620L : 1800L);
                return;
            }
            drawYoutubeFallbackFrame(bitmap, "Carregando YouTube", "aguardando conteudo renderizar");
        } else {
            youtubeHadUsableFrame = true;
        }
        glView.queueEvent(() -> renderer.setYoutubeFrame(bitmap));
        uiHandler.postDelayed(youtubeCaptureRunnable, youtubePanelRequested ? 620L : 1800L);
    }

    private static boolean isMostlyBlankYoutubeFrame(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int total = 0;
        int visible = 0;
        int stepX = Math.max(12, width / 28);
        int stepY = Math.max(12, height / 28);
        for (int y = stepY / 2; y < height; y += stepY) {
            for (int x = stepX / 2; x < width; x += stepX) {
                int color = bitmap.getPixel(x, y);
                int r = Color.red(color);
                int g = Color.green(color);
                int b = Color.blue(color);
                int max = Math.max(r, Math.max(g, b));
                int min = Math.min(r, Math.min(g, b));
                if (max > 44 || max - min > 34) {
                    visible += 1;
                }
                total += 1;
            }
        }
        return total > 0 && visible < Math.max(5, total / 70);
    }

    private static void drawYoutubeFallbackFrame(Bitmap bitmap, String title, String subtitle) {
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.drawColor(Color.rgb(5, 8, 13));
        float width = bitmap.getWidth();
        float height = bitmap.getHeight();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb(180, 15, 24, 36));
        canvas.drawRoundRect(new RectF(width * 0.09f, height * 0.34f, width * 0.91f, height * 0.66f), 28, 28, paint);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setTextSize(Math.max(26f, width * 0.064f));
        paint.setColor(Color.WHITE);
        canvas.drawText(title, width * 0.5f, height * 0.48f, paint);
        paint.setFakeBoldText(false);
        paint.setTextSize(Math.max(18f, width * 0.04f));
        paint.setColor(Color.rgb(190, 215, 228));
        canvas.drawText(subtitle, width * 0.5f, height * 0.56f, paint);
    }

    private void probeYoutubeUrl() {
        if (youtubeWebView == null) return;
        youtubeWebView.evaluateJavascript("location.href", value -> {
            if (value == null) return;
            String clean = value;
            if (clean.length() >= 2 && clean.startsWith("\"") && clean.endsWith("\"")) {
                clean = clean.substring(1, clean.length() - 1).replace("\\/", "/");
            }
            updateYoutubeModeFromUrl(clean);
        });
    }

    private void injectYoutubeTvNavigation() {
        injectYoutubeTvNavigation(youtubeWebView);
        injectYoutubeTvNavigation(youtubeRightWebView);
    }

    private void injectYoutubeTvNavigation(WebView targetWebView) {
        if (targetWebView == null) return;
        targetWebView.evaluateJavascript(
            "(function(){"
                + "if(window.__hcVrYoutubeNav)return;"
                + "window.__hcVrFocusIndex=0;"
                + "window.__hcVrLastShortJump=0;"
                + "function maxScroll(){var d=document.documentElement,b=document.body;return Math.max(0,Math.max(d.scrollHeight,b?b.scrollHeight:0)-innerHeight);}"
                + "function safeScroll(delta){var next=Math.max(0,Math.min(maxScroll(),scrollY+delta));if(Math.abs(next-scrollY)<3)return false;window.scrollTo({top:next,behavior:'smooth'});return true;}"
                + "function key(name){try{document.dispatchEvent(new KeyboardEvent('keydown',{key:name,bubbles:true,cancelable:true}));}catch(e){}}"
                + "function visible(el){var r=el.getBoundingClientRect();var s=getComputedStyle(el);return r.width>44&&r.height>26&&r.bottom>20&&r.top<innerHeight-20&&s.visibility!=='hidden'&&s.display!=='none'&&s.opacity!=='0';}"
                + "function nodes(){var q='a[href*=\"/watch\"],a[href*=\"/shorts\"],ytm-rich-item-renderer,ytm-video-with-context-renderer,ytd-rich-item-renderer,ytd-video-renderer,ytd-reel-item-renderer,button[aria-label],button,[role=\"button\"],input';var raw=Array.prototype.slice.call(document.querySelectorAll(q)).filter(visible);var seen=[];return raw.filter(function(el){var r=el.getBoundingClientRect();var k=Math.round(r.left/10)+\":\"+Math.round(r.top/10)+\":\"+Math.round(r.width/10)+\":\"+Math.round(r.height/10);if(seen.indexOf(k)>=0)return false;seen.push(k);return true;});}"
                + "function clear(list){list.forEach(function(e){e.style.outline='';e.style.outlineOffset='';});}"
                + "function mark(el){el.style.outline='4px solid #1edcff';el.style.outlineOffset='3px';try{el.scrollIntoView({block:'center',inline:'center',behavior:'smooth'});}catch(e){el.scrollIntoView(false);}}"
                + "window.__hcVrYoutubeNav=function(cmd){"
                + "var shorts=location.href.indexOf('/shorts/')>=0;"
                + "if(shorts&&(cmd==='down'||cmd==='up')){var n=Date.now();if(n-window.__hcVrLastShortJump<700)return true;window.__hcVrLastShortJump=n;key(cmd==='down'?'ArrowDown':'ArrowUp');safeScroll((cmd==='down'?1:-1)*innerHeight*0.92);return true;}"
                + "var list=nodes();if(!list.length){safeScroll(cmd==='up'?-innerHeight*0.45:innerHeight*0.45);return false;}"
                + "var idx=Math.max(0,Math.min(list.length-1,window.__hcVrFocusIndex||0));"
                + "if(cmd==='down'||cmd==='right'){idx+=1;if(idx>=list.length){if(safeScroll(innerHeight*0.52)){window.__hcVrFocusIndex=Math.max(0,list.length-1);return true;}idx=list.length-1;}}"
                + "if(cmd==='up'||cmd==='left'){idx-=1;if(idx<0){if(safeScroll(-innerHeight*0.52)){window.__hcVrFocusIndex=0;return true;}idx=0;}}"
                + "window.__hcVrFocusIndex=Math.max(0,Math.min(list.length-1,idx));"
                + "clear(list);var el=list[window.__hcVrFocusIndex||0];if(!el)return false;mark(el);"
                + "if(cmd==='select'){try{el.focus&&el.focus({preventScroll:true});}catch(e){el.focus&&el.focus();}setTimeout(function(){el.click&&el.click();},30);}"
                + "return true;};"
                + "})();",
            null);
    }

    private class YoutubeBrowserController implements BrowserController {
        @Override
        public void openWeb(String kind) {
            openWebApp(kind);
        }

        @Override
        public void commandWeb(String kind, String command) {
            sendWebCommand(kind, command);
        }

        @Override
        public void tapWeb(String kind, float xRatio, float yRatio) {
            CardboardVrActivity.this.tapWeb(kind, xRatio, yRatio);
        }

        @Override
        public void closeWebIfUnused(String kind) {
            CardboardVrActivity.this.closeWebIfUnused(kind);
        }

        @Override
        public void updateYoutubeOverlay(float centerX, float centerY, float halfWidth, float halfHeight, boolean visible, String mode) {
            CardboardVrActivity.this.updateYoutubeOverlay(centerX, centerY, halfWidth, halfHeight, visible, mode);
        }

        @Override
        public void updatePointer(float clipX, float clipY, boolean visible, boolean pinch) {
            CardboardVrActivity.this.updateInteractionOverlay(clipX, clipY, visible, pinch);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            setImmersiveSticky();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                renderer.setCameraDenied(false);
                startCameraWhenTextureReady();
            } else {
                renderer.setCameraDenied(true);
                Toast.makeText(this, "Permissao da camera negada", Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == MEDIA_PERMISSION_REQUEST) {
            loadMediaItemsAsync();
        }
    }

    private void requestMediaPermissionsIfNeeded() {
        List<String> missing = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_IMAGES);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_VIDEO);
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                missing.add(Manifest.permission.READ_MEDIA_AUDIO);
            }
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toArray(new String[0]), MEDIA_PERMISSION_REQUEST);
        }
    }

    private void loadMediaItemsAsync() {
        Handler targetHandler = handHandler;
        if (targetHandler == null) return;
        targetHandler.post(() -> {
            GallerySnapshot galleries = queryGallerySnapshot();
            AudioSnapshot musics = queryAudioSnapshot();
            galleryItems = galleries.names.length == 0 ? new String[] {"Nenhuma midia encontrada"} : galleries.names;
            galleryThumbnails = galleries.names.length == 0 ? new Bitmap[0] : galleries.thumbnails;
            galleryUris = galleries.names.length == 0 ? new Uri[0] : galleries.uris;
            musicItems = musics.names.length == 0 ? new String[] {"Nenhuma musica encontrada"} : musics.names;
            musicUris = musics.uris;
            if (renderer != null) {
                renderer.setMediaItems(galleryItems, musicItems, galleryThumbnails, galleryUris, musicUris);
            }
        });
    }

    private GallerySnapshot queryGallerySnapshot() {
        if (!hasAnyMediaPermission()) {
            return new GallerySnapshot(new String[0], new Bitmap[0], new Uri[0]);
        }
        List<String> names = new ArrayList<>();
        List<Bitmap> thumbnails = new ArrayList<>();
        List<Uri> uris = new ArrayList<>();
        queryImageCollectionWithThumbnails(names, thumbnails, uris, 18);
        queryCollectionNames(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, names, thumbnails, 6);
        while (uris.size() < names.size()) {
            uris.add(null);
        }
        return new GallerySnapshot(names.toArray(new String[0]), thumbnails.toArray(new Bitmap[0]), uris.toArray(new Uri[0]));
    }

    private String[] queryMediaNames(boolean audioOnly) {
        if (!hasAnyMediaPermission()) {
            return new String[0];
        }
        List<String> names = new ArrayList<>();
        if (audioOnly) {
            queryCollectionNames(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, names, 24);
        } else {
            queryCollectionNames(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, names, 16);
            queryCollectionNames(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, names, 8);
        }
        return names.toArray(new String[0]);
    }

    private AudioSnapshot queryAudioSnapshot() {
        if (!hasAnyMediaPermission()) {
            return new AudioSnapshot(new String[0], new Uri[0]);
        }
        List<String> names = new ArrayList<>();
        List<Uri> uris = new ArrayList<>();
        String[] projection = new String[] {
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION
        };
        try (Cursor cursor = getContentResolver().query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cursor == null) return new AudioSnapshot(new String[0], new Uri[0]);
            int idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int durationIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);
            while (cursor.moveToNext() && names.size() < 32) {
                long id = cursor.getLong(idIndex);
                String name = cursor.getString(nameIndex);
                long duration = cursor.getLong(durationIndex);
                if (name == null || name.trim().isEmpty()) continue;
                names.add(name + "  " + formatDuration(duration));
                uris.add(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id));
            }
        } catch (RuntimeException ignored) {
        }
        return new AudioSnapshot(names.toArray(new String[0]), uris.toArray(new Uri[0]));
    }

    private static String formatDuration(long millis) {
        if (millis <= 0) return "0:00";
        long totalSeconds = millis / 1000L;
        long minutes = totalSeconds / 60L;
        long seconds = totalSeconds % 60L;
        return minutes + ":" + (seconds < 10 ? "0" : "") + seconds;
    }

    private boolean hasAnyMediaPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void queryCollectionNames(Uri uri, List<String> names, int limit) {
        queryCollectionNames(uri, names, null, limit);
    }

    private void queryCollectionNames(Uri uri, List<String> names, List<Bitmap> thumbnails, int limit) {
        String[] projection = new String[] {MediaStore.MediaColumns.DISPLAY_NAME};
        try (Cursor cursor = getContentResolver().query(
            uri,
            projection,
            null,
            null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cursor == null) return;
            int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int added = 0;
            while (cursor.moveToNext() && added < limit) {
                String name = cursor.getString(nameIndex);
                if (name != null && !name.trim().isEmpty()) {
                    names.add(name);
                    added += 1;
                    if (thumbnails != null) {
                        thumbnails.add(null);
                    }
                }
            }
        } catch (RuntimeException ignored) {
        }
    }

    private void queryImageCollectionWithThumbnails(List<String> names, List<Bitmap> thumbnails, List<Uri> uris, int limit) {
        String[] projection = new String[] {
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME
        };
        try (Cursor cursor = getContentResolver().query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            if (cursor == null) return;
            int idIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID);
            int nameIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            while (cursor.moveToNext() && names.size() < limit) {
                long id = cursor.getLong(idIndex);
                String name = cursor.getString(nameIndex);
                if (name == null || name.trim().isEmpty()) continue;
                Uri imageUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
                Bitmap thumbnail = null;
                if (Build.VERSION.SDK_INT >= 29) {
                    try {
                        thumbnail = getContentResolver().loadThumbnail(imageUri, new Size(520, 360), null);
                    } catch (Exception ignored) {
                    }
                }
                names.add(name);
                thumbnails.add(thumbnail);
                uris.add(imageUri);
            }
        } catch (RuntimeException ignored) {
        }
    }

    private static class GallerySnapshot {
        final String[] names;
        final Bitmap[] thumbnails;
        final Uri[] uris;

        GallerySnapshot(String[] names, Bitmap[] thumbnails, Uri[] uris) {
            this.names = names;
            this.thumbnails = thumbnails;
            this.uris = uris;
        }
    }

    private static class AudioSnapshot {
        final String[] names;
        final Uri[] uris;

        AudioSnapshot(String[] names, Uri[] uris) {
            this.names = names;
            this.uris = uris;
        }
    }

    private static class VrInteractionOverlayView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float clipX;
        private float clipY;
        private boolean visible;
        private boolean pinch;

        VrInteractionOverlayView(Context context) {
            super(context);
            setWillNotDraw(false);
            setClickable(false);
            setFocusable(false);
        }

        void updatePointer(float nextClipX, float nextClipY, boolean nextVisible, boolean nextPinch) {
            clipX = nextClipX;
            clipY = nextClipY;
            visible = nextVisible;
            pinch = nextPinch;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (!visible) return;
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) return;
            int eyeWidth = Math.max(1, width / 2);
            float localX = (0.5f + clipX * 0.5f) * eyeWidth;
            float y = (0.5f - clipY * 0.5f) * height;
            drawPointer(canvas, localX, y);
            drawPointer(canvas, eyeWidth + localX, y);
        }

        private void drawPointer(Canvas canvas, float x, float y) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(110, 2, 8, 13));
            canvas.drawCircle(x, y, pinch ? 34f : 28f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5f);
            paint.setColor(pinch ? Color.rgb(255, 214, 88) : Color.rgb(30, 220, 255));
            canvas.drawCircle(x, y, pinch ? 28f : 22f, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(x, y, 5f, paint);
        }
    }

    private void startCameraThread() {
        if (cameraThread != null) return;
        cameraThread = new HandlerThread("CardboardCamera");
        cameraThread.start();
        cameraHandler = new Handler(cameraThread.getLooper());
        handThread = new HandlerThread("CardboardHandTracking");
        handThread.start();
        handHandler = new Handler(handThread.getLooper());
    }

    private void stopCameraThread() {
        if (cameraThread == null) return;
        cameraThread.quitSafely();
        if (handThread != null) {
            handThread.quitSafely();
        }
        try {
            cameraThread.join();
            if (handThread != null) {
                handThread.join();
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        cameraThread = null;
        cameraHandler = null;
        handThread = null;
        handHandler = null;
    }

    private void startCameraWhenTextureReady() {
        if (cameraDevice != null || cameraHandler == null) return;
        SurfaceTexture surfaceTexture = renderer.getCameraSurfaceTexture();
        if (surfaceTexture == null) return;
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, CAMERA_PERMISSION_REQUEST);
            return;
        }

        renderer.setCameraDenied(false);
        CameraManager manager = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            String cameraId = findBestBackCamera(manager);
            if (cameraId == null) {
                renderer.setCameraDenied(true);
                Toast.makeText(this, "Camera traseira indisponivel", Toast.LENGTH_LONG).show();
                return;
            }
            CameraCharacteristics characteristics = manager.getCameraCharacteristics(cameraId);
            activeCameraCharacteristics = characteristics;
            Integer sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION);
            cameraSensorOrientation = sensorOrientation == null ? 90 : sensorOrientation;
            renderer.setCameraSensorOrientation(cameraSensorOrientation);
            cameraPreviewSize = choosePreviewSize(characteristics);
            handAnalysisSize = chooseHandAnalysisSize(characteristics, cameraPreviewSize);
            renderer.setCameraBufferSize(cameraPreviewSize.getWidth(), cameraPreviewSize.getHeight());
            surfaceTexture.setDefaultBufferSize(cameraPreviewSize.getWidth(), cameraPreviewSize.getHeight());
            cameraSurface = new Surface(surfaceTexture);
            prepareHandTrackingInput();
            manager.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override
                public void onOpened(@NonNull CameraDevice camera) {
                    cameraDevice = camera;
                    createPreviewSession();
                }

                @Override
                public void onDisconnected(@NonNull CameraDevice camera) {
                    closeCamera();
                }

                @Override
                public void onError(@NonNull CameraDevice camera, int error) {
                    renderer.setCameraDenied(true);
                    closeCamera();
                }
            }, cameraHandler);
        } catch (CameraAccessException error) {
            renderer.setCameraDenied(true);
            Toast.makeText(this, "Erro ao abrir camera: " + error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private String findBestBackCamera(CameraManager manager) throws CameraAccessException {
        String fallback = null;
        String bestCameraId = null;
        float bestFocalLength = Float.MAX_VALUE;
        for (String cameraId : manager.getCameraIdList()) {
            CameraCharacteristics characteristics = manager.getCameraCharacteristics(cameraId);
            Integer facing = characteristics.get(CameraCharacteristics.LENS_FACING);
            if (facing != null && facing == CameraCharacteristics.LENS_FACING_BACK) {
                if (fallback == null) {
                    fallback = cameraId;
                }
                float[] focalLengths = characteristics.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS);
                if (focalLengths == null || focalLengths.length == 0) {
                    continue;
                }
                float minFocalLength = Float.MAX_VALUE;
                for (float focalLength : focalLengths) {
                    minFocalLength = Math.min(minFocalLength, focalLength);
                }
                if (minFocalLength < bestFocalLength) {
                    bestFocalLength = minFocalLength;
                    bestCameraId = cameraId;
                }
            }
        }
        if (bestCameraId != null) return bestCameraId;
        return fallback != null ? fallback : (manager.getCameraIdList().length > 0 ? manager.getCameraIdList()[0] : null);
    }

    private Size choosePreviewSize(CameraCharacteristics characteristics) {
        StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) return new Size(1920, 1080);
        Size[] sizes = map.getOutputSizes(SurfaceTexture.class);
        if (sizes == null || sizes.length == 0) return new Size(1920, 1080);
        Size best = sizes[0];
        int bestArea = 0;
        for (Size size : sizes) {
            int width = size.getWidth();
            int height = size.getHeight();
            int longSide = Math.max(width, height);
            int shortSide = Math.min(width, height);
            int area = width * height;
            if (longSide <= 2560 && shortSide <= 1440 && area > bestArea) {
                best = size;
                bestArea = area;
            }
        }
        return best;
    }

    private Size chooseHandAnalysisSize(CameraCharacteristics characteristics, Size previewSize) {
        StreamConfigurationMap map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        if (map == null) return new Size(480, 360);
        Size[] sizes = map.getOutputSizes(ImageFormat.YUV_420_888);
        if (sizes == null || sizes.length == 0) return new Size(480, 360);
        float previewAspect = previewSize == null || previewSize.getHeight() == 0
            ? 4f / 3f
            : (float) previewSize.getWidth() / (float) previewSize.getHeight();
        Size best = null;
        float bestScore = Float.MAX_VALUE;
        for (Size size : sizes) {
            int width = size.getWidth();
            int height = size.getHeight();
            int longSide = Math.max(width, height);
            int shortSide = Math.min(width, height);
            if (longSide > 720 || shortSide > 540 || longSide < 400 || shortSide < 280) continue;
            float aspect = height == 0 ? 1f : (float) width / (float) height;
            float aspectPenalty = Math.abs(aspect - previewAspect) * 1800f;
            float targetPenalty = Math.abs((width * height) - (480 * 360)) / 400f;
            float score = aspectPenalty + targetPenalty;
            if (score < bestScore) {
                bestScore = score;
                best = size;
            }
        }
        return best == null ? new Size(480, 360) : best;
    }

    private void createPreviewSession() {
        if (cameraDevice == null || cameraSurface == null) return;
        try {
            List<Surface> targets = new ArrayList<>();
            targets.add(cameraSurface);
            if (handImageReader != null) {
                targets.add(handImageReader.getSurface());
            }
            CaptureRequest.Builder builder = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(cameraSurface);
            if (handImageReader != null) {
                builder.addTarget(handImageReader.getSurface());
            }
            cameraDevice.createCaptureSession(targets, new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(@NonNull CameraCaptureSession session) {
                    captureSession = session;
                    try {
                        CaptureRequest.Builder repeating = cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        repeating.addTarget(cameraSurface);
                        if (handImageReader != null) {
                            repeating.addTarget(handImageReader.getSurface());
                        }
                        applyCameraRepeatingSettings(repeating);
                        captureSession.setRepeatingRequest(repeating.build(), null, cameraHandler);
                    } catch (CameraAccessException ignored) {
                    }
                }

                @Override
                public void onConfigureFailed(@NonNull CameraCaptureSession session) {
                    renderer.setCameraDenied(true);
                    Toast.makeText(CardboardVrActivity.this, "Falha ao configurar camera", Toast.LENGTH_LONG).show();
                }
            }, cameraHandler);
        } catch (CameraAccessException ignored) {
            renderer.setCameraDenied(true);
        }
    }

    private void prepareHandTrackingInput() {
        if (handHandler == null) return;
        closeHandTrackingInput();
        handAnalyzer = new HandFrameAnalyzer(this, renderer);
        handAnalyzer.setCameraSensorOrientation(cameraSensorOrientation);
        handImageReader = ImageReader.newInstance(
            handAnalysisSize.getWidth(),
            handAnalysisSize.getHeight(),
            ImageFormat.YUV_420_888,
            3);
        handImageReader.setOnImageAvailableListener(handAnalyzer, handHandler);
    }

    private void applyCameraRepeatingSettings(CaptureRequest.Builder repeating) {
        repeating.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
        repeating.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO);
        repeating.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
        repeating.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO);
        Range<Integer> fpsRange = chooseStableFpsRange(activeCameraCharacteristics);
        if (fpsRange != null) {
            repeating.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fpsRange);
        }
    }

    private static Range<Integer> chooseStableFpsRange(CameraCharacteristics characteristics) {
        if (characteristics == null) return null;
        Range<Integer>[] ranges = characteristics.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES);
        if (ranges == null || ranges.length == 0) return null;
        Range<Integer> best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Range<Integer> range : ranges) {
            int lower = range.getLower();
            int upper = range.getUpper();
            if (upper < 24) continue;
            int score = 0;
            if (upper <= 30) score += 1000;
            score += Math.min(upper, 30) * 8;
            score -= Math.abs(lower - upper) * 3;
            if (score > bestScore) {
                bestScore = score;
                best = range;
            }
        }
        return best == null ? ranges[0] : best;
    }

    private void closeHandTrackingInput() {
        if (handImageReader != null) {
            handImageReader.close();
            handImageReader = null;
        }
        if (handAnalyzer != null) {
            handAnalyzer.close();
            handAnalyzer = null;
        }
    }

    private void closeCamera() {
        if (captureSession != null) {
            captureSession.close();
            captureSession = null;
        }
        if (cameraDevice != null) {
            cameraDevice.close();
            cameraDevice = null;
        }
        if (cameraSurface != null) {
            cameraSurface.release();
            cameraSurface = null;
        }
        closeHandTrackingInput();
    }

    private void setImmersiveSticky() {
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

        private static class HandFrameAnalyzer implements ImageReader.OnImageAvailableListener, AutoCloseable {
            private static final String HAND_MODEL_ASSET = "web/mediapipe/hand_landmarker.task";
        private static final long MIN_FRAME_INTERVAL_MS = 40L;

        private final Context context;
        private final NativeVrRenderer renderer;
        private HandLandmarker handLandmarker;
        private long lastFrameMs;
        private int cameraSensorOrientation = 90;
        private boolean pinchLatched;
        private boolean selectorLatched;

        HandFrameAnalyzer(Context context, NativeVrRenderer renderer) {
            this.context = context.getApplicationContext();
            this.renderer = renderer;
            try {
                createLandmarker();
            } catch (RuntimeException error) {
                handLandmarker = null;
                renderer.clearHandGesture(SystemClock.uptimeMillis());
            }
        }

        void setCameraSensorOrientation(int orientation) {
            cameraSensorOrientation = orientation;
        }

        @Override
        public void onImageAvailable(ImageReader reader) {
            Image image = null;
            try {
                image = reader.acquireLatestImage();
                if (image == null || handLandmarker == null) return;
                long now = SystemClock.uptimeMillis();
                if (now - lastFrameMs < MIN_FRAME_INTERVAL_MS) return;
                lastFrameMs = now;

                Bitmap bitmap = decodeYuvImage(image);
                if (bitmap == null) return;
                Bitmap rotated = rotateBitmapForBackCamera(bitmap);
                if (rotated != bitmap) {
                    bitmap.recycle();
                }

                MPImage mpImage = new BitmapImageBuilder(rotated).build();
                HandLandmarkerResult result = handLandmarker.detectForVideo(mpImage, now);
                rotated.recycle();
                publishResult(result, now);
            } catch (RuntimeException error) {
                renderer.clearHandGesture(SystemClock.uptimeMillis());
            } finally {
                if (image != null) {
                    image.close();
                }
            }
        }

        @Override
        public void close() {
            if (handLandmarker != null) {
                handLandmarker.close();
                handLandmarker = null;
            }
        }

        private void createLandmarker() {
            BaseOptions baseOptions = BaseOptions.builder()
                .setModelAssetPath(HAND_MODEL_ASSET)
                .build();
            HandLandmarker.HandLandmarkerOptions options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.VIDEO)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.32f)
                .setMinHandPresenceConfidence(0.32f)
                .setMinTrackingConfidence(0.38f)
                .build();
            handLandmarker = HandLandmarker.createFromOptions(context, options);
        }

        private void publishResult(HandLandmarkerResult result, long timestampMs) {
            if (result == null || result.landmarks().isEmpty()) {
                pinchLatched = false;
                selectorLatched = false;
                renderer.clearHandGesture(timestampMs);
                return;
            }
            List<NormalizedLandmark> hand = result.landmarks().get(0);
            if (hand.size() < 21) {
                pinchLatched = false;
                selectorLatched = false;
                renderer.clearHandGesture(timestampMs);
                return;
            }

            NormalizedLandmark thumbTip = hand.get(4);
            NormalizedLandmark wrist = hand.get(0);
            NormalizedLandmark indexMcp = hand.get(5);
            NormalizedLandmark indexPip = hand.get(6);
            NormalizedLandmark indexTip = hand.get(8);
            NormalizedLandmark middleMcp = hand.get(9);
            NormalizedLandmark middlePip = hand.get(10);
            NormalizedLandmark middleTip = hand.get(12);
            NormalizedLandmark ringMcp = hand.get(13);
            NormalizedLandmark ringPip = hand.get(14);
            NormalizedLandmark ringTip = hand.get(16);
            NormalizedLandmark pinkyMcp = hand.get(17);
            NormalizedLandmark pinkyPip = hand.get(18);
            NormalizedLandmark pinkyTip = hand.get(20);

            boolean indexUp = fingerExtended(wrist, indexMcp, indexPip, indexTip);
            boolean middleUp = fingerExtended(wrist, middleMcp, middlePip, middleTip);
            boolean ringUp = fingerExtended(wrist, ringMcp, ringPip, ringTip);
            boolean pinkyUp = fingerExtended(wrist, pinkyMcp, pinkyPip, pinkyTip);
            int foldedCompanions = (middleUp ? 0 : 1) + (ringUp ? 0 : 1) + (pinkyUp ? 0 : 1);

            float pinchDistance = distance3d(thumbTip, indexTip);
            boolean pinchCandidate = pinchLatched
                ? pinchDistance < 0.158f
                : pinchDistance < 0.112f;
            if (pinchCandidate) {
                pinchLatched = true;
                selectorLatched = false;
            } else if (pinchDistance > 0.176f) {
                pinchLatched = false;
            }

            boolean selectorCandidate = !pinchLatched
                && indexUp
                && foldedCompanions >= 2
                && pinchDistance > 0.140f;
            selectorLatched = selectorCandidate
                || (selectorLatched && !pinchLatched && indexUp && foldedCompanions >= 1 && pinchDistance > 0.128f);

            boolean pinch = pinchLatched;
            boolean selector = !pinch && selectorLatched;

            renderer.setHandGesture(clamp01(indexTip.x()), clamp01(indexTip.y()), selector, pinch, timestampMs);
        }

        private Bitmap rotateBitmapForBackCamera(Bitmap bitmap) {
            int rotation = (cameraSensorOrientation + 270) % 360;
            if (rotation == 0) return bitmap;
            android.graphics.Matrix matrix = new android.graphics.Matrix();
            matrix.postRotate(rotation);
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
        }

        private static Bitmap decodeYuvImage(Image image) {
            int width = image.getWidth();
            int height = image.getHeight();
            Image.Plane[] planes = image.getPlanes();
            ByteBuffer yBuffer = planes[0].getBuffer();
            ByteBuffer uBuffer = planes[1].getBuffer();
            ByteBuffer vBuffer = planes[2].getBuffer();
            int yRowStride = planes[0].getRowStride();
            int yPixelStride = planes[0].getPixelStride();
            int uRowStride = planes[1].getRowStride();
            int vRowStride = planes[2].getRowStride();
            int uPixelStride = planes[1].getPixelStride();
            int vPixelStride = planes[2].getPixelStride();
            int[] pixels = new int[width * height];
            for (int row = 0; row < height; row += 1) {
                int targetRow = row * width;
                int ySourceRow = row * yRowStride;
                int uvRow = row >> 1;
                for (int col = 0; col < width; col += 1) {
                    int uvCol = col >> 1;
                    int y = yBuffer.get(ySourceRow + col * yPixelStride) & 0xff;
                    int u = (uBuffer.get(uvRow * uRowStride + uvCol * uPixelStride) & 0xff) - 128;
                    int v = (vBuffer.get(uvRow * vRowStride + uvCol * vPixelStride) & 0xff) - 128;
                    int r = clampColor((int) (y + 1.402f * v));
                    int g = clampColor((int) (y - 0.344136f * u - 0.714136f * v));
                    int b = clampColor((int) (y + 1.772f * u));
                    pixels[targetRow + col] = 0xff000000 | (r << 16) | (g << 8) | b;
                }
            }
            return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
        }

        private static boolean fingerExtended(
            NormalizedLandmark wrist,
            NormalizedLandmark mcp,
            NormalizedLandmark pip,
            NormalizedLandmark tip) {
            float tipFromWrist = distance2d(tip, wrist);
            float pipFromWrist = distance2d(pip, wrist);
            float tipFromMcp = distance2d(tip, mcp);
            float pipFromMcp = distance2d(pip, mcp);
            return tip.y() < pip.y() - 0.012f
                || tipFromWrist > pipFromWrist + 0.026f
                || tipFromMcp > pipFromMcp + 0.034f;
        }

        private static float distance3d(NormalizedLandmark a, NormalizedLandmark b) {
            float dx = a.x() - b.x();
            float dy = a.y() - b.y();
            float dz = (a.z() - b.z()) * 0.45f;
            return (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        private static int clampColor(int value) {
            return Math.max(0, Math.min(255, value));
        }

        private static byte[] yuv420ToNv21(Image image) {
            int width = image.getWidth();
            int height = image.getHeight();
            int ySize = width * height;
            byte[] output = new byte[ySize + ySize / 2];
            Image.Plane[] planes = image.getPlanes();
            ByteBuffer yBuffer = planes[0].getBuffer();
            ByteBuffer uBuffer = planes[1].getBuffer();
            ByteBuffer vBuffer = planes[2].getBuffer();

            int yRowStride = planes[0].getRowStride();
            for (int row = 0; row < height; row += 1) {
                int sourceOffset = row * yRowStride;
                int targetOffset = row * width;
                for (int col = 0; col < width; col += 1) {
                    output[targetOffset + col] = yBuffer.get(sourceOffset + col);
                }
            }

            int chromaHeight = height / 2;
            int chromaWidth = width / 2;
            int uRowStride = planes[1].getRowStride();
            int vRowStride = planes[2].getRowStride();
            int uPixelStride = planes[1].getPixelStride();
            int vPixelStride = planes[2].getPixelStride();
            for (int row = 0; row < chromaHeight; row += 1) {
                for (int col = 0; col < chromaWidth; col += 1) {
                    int vuIndex = ySize + row * width + col * 2;
                    output[vuIndex] = vBuffer.get(row * vRowStride + col * vPixelStride);
                    output[vuIndex + 1] = uBuffer.get(row * uRowStride + col * uPixelStride);
                }
            }
            return output;
        }

        private static float distance2d(NormalizedLandmark a, NormalizedLandmark b) {
            float dx = a.x() - b.x();
            float dy = a.y() - b.y();
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private static float clamp01(float value) {
            return Math.max(0f, Math.min(1f, value));
        }
    }

    private interface CameraStarter {
        void start();
    }

    private interface BrowserController {
        void openWeb(String kind);
        void commandWeb(String kind, String command);
        void tapWeb(String kind, float xRatio, float yRatio);
        void closeWebIfUnused(String kind);
        void updateYoutubeOverlay(float centerX, float centerY, float halfWidth, float halfHeight, boolean visible, String mode);
        void updatePointer(float clipX, float clipY, boolean visible, boolean pinch);
    }

    private static class NativeVrRenderer implements GLSurfaceView.Renderer {
        private static final int TARGET_DISPLAY = 0;
        private static final int DISPLAY_ORIENTATION_LANDSCAPE_LEFT = 0;
        private static final float COMFORT_HALF_FOV_X = (float) Math.toRadians(48.0);
        private static final float COMFORT_HALF_FOV_Y = (float) Math.toRadians(34.0);
        private static final float MAX_VISIBLE_CLIP = 1.18f;
        private static final long HEAD_PREDICTION_NS = 50_000_000L;
        private static final long MIN_LOADING_MS = 1700L;
        private static final long MAX_BOOT_PRELOAD_WAIT_MS = 12000L;
        private static final boolean USE_VRBOX_LENS_SHAPE_PROFILE = true;
        private static final boolean USE_SOFT_STEREO_COMPOSITOR = USE_VRBOX_LENS_SHAPE_PROFILE;
        private static final float SOFT_STEREO_BARREL_K1 = 0.58f;
        private static final float SOFT_STEREO_LENS_SCALE = 1.0f;
        private static final float VRBOX_EYE_WIDTH_RATIO = 0.70f;
        private static final float VRBOX_EYE_HEIGHT_RATIO = 0.78f;
        private static final float VRBOX_LEFT_EYE_X_RATIO = 0.28f;
        private static final float VRBOX_RIGHT_EYE_X_RATIO = 0.105f;
        private static final float VRBOX_EYE_BOTTOM_RATIO = 0.08f;
        private static final long SELECTOR_DWELL_MS = 850L;
        private static final long SELECTOR_CLICK_COOLDOWN_MS = 900L;
        private static final int MAX_VR_PANELS = 12;
        private static final float VISIBLE_HALF_YAW = (float) Math.toRadians(58.0);
        private static final float VISIBLE_HALF_PITCH = (float) Math.toRadians(38.0);
        private static final String VERIFIED_SPATIAL_ANCHORING_MODE =
            "CARD_VIEW_MATRIX_ROW_BASIS_VERIFIED_ON_VRBOX_2026_06_11";

        private static final float[] FULLSCREEN_VERTICES = {
            -1f, -1f, 0f, 1f,
            1f, -1f, 1f, 1f,
            -1f, 1f, 0f, 0f,
            1f, 1f, 1f, 0f
        };
        private static final float[] SOFT_STEREO_VERTICES = {
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f
        };
        private static final float[] PANEL_VERTICES = {
            -0.32f, -0.095f, 0f, 1f,
            0.32f, -0.095f, 1f, 1f,
            -0.32f, 0.095f, 0f, 0f,
            0.32f, 0.095f, 1f, 0f
        };
        private static final float[] MENU_BUTTON_VERTICES = {
            -0.24f, -0.095f, 0f, 1f,
            0.24f, -0.095f, 1f, 1f,
            -0.24f, 0.095f, 0f, 0f,
            0.24f, 0.095f, 1f, 0f
        };
        private static final float[] RETICLE_VERTICES = {
            -0.014f, -0.014f, 0f, 1f,
            0.014f, -0.014f, 1f, 1f,
            -0.014f, 0.014f, 0f, 0f,
            0.014f, 0.014f, 1f, 0f
        };
        private static final float[] HAND_CURSOR_VERTICES = {
            -0.05f, -0.05f, 0f, 1f,
            0.05f, -0.05f, 1f, 1f,
            -0.05f, 0.05f, 0f, 0f,
            0.05f, 0.05f, 1f, 0f
        };
        private static final float[] STATUS_VERTICES = {
            -0.62f, -0.2f, 0f, 1f,
            0.62f, -0.2f, 1f, 1f,
            -0.62f, 0.2f, 0f, 0f,
            0.62f, 0.2f, 1f, 0f
        };
        private final Context context;
        private final BrowserController browserController;
        private final CardboardViewApi cardboardApi;
        private final FloatBuffer fullscreenBuffer = makeBuffer(FULLSCREEN_VERTICES);
        private final FloatBuffer softStereoBuffer = makeBuffer(SOFT_STEREO_VERTICES);
        private final FloatBuffer panelBuffer = makeBuffer(PANEL_VERTICES);
        private final FloatBuffer menuButtonBuffer = makeBuffer(MENU_BUTTON_VERTICES);
        private final FloatBuffer reticleBuffer = makeBuffer(RETICLE_VERTICES);
        private final FloatBuffer handCursorBuffer = makeBuffer(HAND_CURSOR_VERTICES);
        private final FloatBuffer statusBuffer = makeBuffer(STATUS_VERTICES);
        private final FloatBuffer dynamicBuffer = ByteBuffer.allocateDirect(16 * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer();
        private final float[] dynamicVertices = new float[STATUS_VERTICES.length];
        private final float[] cameraTexMatrix = new float[16];
        private final float[] cameraCorrectedTexMatrix = new float[16];
        private final float[] cameraCorrectionMatrix = new float[16];
        private final float[] cameraCropMatrix = new float[16];
        private final float[] cameraTempMatrix = new float[16];
        private final float[] youtubeTexMatrix = new float[16];
        private final float[][] webTexMatrices = new float[WEB_KINDS.length][16];
        private final float[] handInverseCameraMatrix = new float[16];
        private final float[] handCameraUv = new float[4];
        private final float[] handScreenUv = new float[4];
        private final float[] identityMvp = new float[16];
        private final float[] posePosition = new float[3];
        private final float[] poseOrientation = new float[4];
        private final float[] headPose = new float[16];
        private final EyeRenderTarget leftTarget = new EyeRenderTarget();
        private final EyeRenderTarget rightTarget = new EyeRenderTarget();

        private int oesProgram;
        private int panelProgram;
        private int softStereoProgram;
        private int cameraTextureId;
        private int youtubeOesTextureId;
        private final int[] webOesTextureIds = new int[WEB_KINDS.length];
        private int openTextureId;
        private int galleryTextureId;
        private int youtubeTextureId;
        private int musicTextureId;
        private int chromeTextureId;
        private int spotifyTextureId;
        private int meetTextureId;
        private int tiktokTextureId;
        private int whatsappTextureId;
        private int galleryPanelTextureId;
        private int musicPanelTextureId;
        private int youtubePanelTextureId;
        private int youtubeLiveTextureId;
        private int chromePanelTextureId;
        private int spotifyPanelTextureId;
        private int meetPanelTextureId;
        private int tiktokPanelTextureId;
        private int whatsappPanelTextureId;
        private int arrowUpTextureId;
        private int arrowDownTextureId;
        private int arrowLeftTextureId;
        private int arrowRightTextureId;
        private int okTextureId;
        private int closeTextureId;
        private int prevTextureId;
        private int playTextureId;
        private int pauseTextureId;
        private int nextTextureId;
        private int shuffleTextureId;
        private int repeatTextureId;
        private int reticleTextureId;
        private int selectorTextureId;
        private int pinchTextureId;
        private int edgeHandleTextureId;
        private int cornerHandleTextureId;
        private int loadingTextureId;
        private int waitingCameraTextureId;
        private int deniedTextureId;
        private int screenWidth;
        private int screenHeight;
        private int eyeWidth;
        private int eyeHeight;
        private SurfaceTexture cameraTexture;
        private SurfaceTexture youtubeSurfaceTexture;
        private final SurfaceTexture[] webSurfaceTextures = new SurfaceTexture[WEB_KINDS.length];
        private volatile boolean frameAvailable;
        private volatile boolean youtubeSurfaceFrameAvailable;
        private final boolean[] webSurfaceFrameAvailable = new boolean[WEB_KINDS.length];
        private volatile boolean cameraDenied;
        private volatile boolean shutdown;
        private volatile CameraStarter cameraStarter;
        private volatile int cameraSensorOrientation = 90;
        private volatile int cameraBufferWidth = 1920;
        private volatile int cameraBufferHeight = 1080;
        private boolean renderResourcesReady;
        private boolean cameraFrameReady;
        private boolean youtubeSurfaceFrameReady;
        private final boolean[] webSurfaceFrameReady = new boolean[WEB_KINDS.length];
        private boolean anchorReady;
        private long loadingStartedAt;
        private long firstCameraFrameAt;
        private final float[] currentForward = new float[] {0f, 0f, -1f};
        private final float[] currentRight = new float[] {1f, 0f, 0f};
        private final float[] currentUp = new float[] {0f, 1f, 0f};
        private final float[] openAnchorDir = new float[] {0f, 0f, -1f};
        private float openAnchorYaw;
        private float openAnchorPitch;
        private float currentYaw;
        private float currentPitch;
        private boolean openPanelVisible;
        private boolean openMenuVisible;
        private boolean openDwellActive;
        private long openDwellStartedAt;
        private long lastOpenClickAt;
        private float openPanelCenterX;
        private float openPanelCenterY;
        private String selectorDwellTarget = "";
        private String selectorDwellResolvedTarget = "";
        private long selectorDwellStartedAt;
        private float selectorDwellX;
        private float selectorDwellY;
        private long lastSelectorActionAt;
        private int focusedPanelIndex = -1;
        private long focusedPanelUntilMs;
        private long renderNowMs;
        private volatile boolean youtubeLoading = true;
        private volatile String youtubeMode = "home";
        private final boolean[] webLoading = new boolean[WEB_KINDS.length];
        private final String[] webModes = new String[WEB_KINDS.length];
        private boolean youtubeFrameReady;
        private boolean mediaReady;
        private final MenuHit[] menuHits = new MenuHit[8];
        private int menuHitCount;
        private final VrPanel[] panels = new VrPanel[MAX_VR_PANELS];
        private int panelCount;
        private volatile String[] nativeGalleryItems = new String[] {"Aguardando permissao da galeria"};
        private volatile String[] nativeMusicItems = new String[] {"Aguardando permissao de musicas"};
        private volatile Bitmap[] nativeGalleryThumbnails = new Bitmap[0];
        private volatile Uri[] nativeGalleryUris = new Uri[0];
        private volatile Uri[] nativeMusicUris = new Uri[0];
        private volatile int mediaRevision;
        private MediaPlayer mediaPlayer;
        private int currentMusicIndex = -1;
        private int activePinchPanel = -1;
        private boolean activePinchResize;
        private float pinchStartDistance;
        private float pinchStartScale;
        private float pinchStartCursorX;
        private float pinchStartCursorY;
        private float pinchStartPanelCenterX;
        private float pinchStartPanelCenterY;
        private volatile float rawHandU;
        private volatile float rawHandV;
        private volatile boolean rawSelectorActive;
        private volatile boolean rawPinchActive;
        private volatile long rawHandTimestamp;
        private int stableGestureMode;
        private int candidateGestureMode = -1;
        private long candidateGestureStartedAt;
        private boolean handSmoothReady;
        private float smoothHandX;
        private float smoothHandY;

        NativeVrRenderer(Context context, BrowserController browserController) {
            this.context = context;
            this.browserController = browserController;
            cardboardApi = new CardboardViewApi(context);
            cardboardApi.setDeltaTimeInNs(HEAD_PREDICTION_NS);
            Matrix.setIdentityM(identityMvp, 0);
            Matrix.setIdentityM(cameraTexMatrix, 0);
            Matrix.setIdentityM(cameraCorrectedTexMatrix, 0);
            Matrix.setIdentityM(cameraCorrectionMatrix, 0);
            Matrix.setIdentityM(cameraCropMatrix, 0);
            Matrix.setIdentityM(cameraTempMatrix, 0);
            Matrix.setIdentityM(youtubeTexMatrix, 0);
            for (int i = 0; i < WEB_KINDS.length; i += 1) {
                Matrix.setIdentityM(webTexMatrices[i], 0);
                webModes[i] = "home";
                webLoading[i] = true;
            }
            loadingStartedAt = SystemClock.uptimeMillis();
        }

        @Override
        public void onSurfaceCreated(GL10 gl, EGLConfig config) {
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
            oesProgram = createProgram(OES_VERTEX_SHADER, OES_FRAGMENT_SHADER);
            panelProgram = createProgram(PANEL_VERTEX_SHADER, PANEL_FRAGMENT_SHADER);
            softStereoProgram = createProgram(SOFT_STEREO_VERTEX_SHADER, SOFT_STEREO_FRAGMENT_SHADER);
            cameraTextureId = createExternalTexture();
            cameraTexture = new SurfaceTexture(cameraTextureId);
            cameraTexture.setOnFrameAvailableListener(texture -> frameAvailable = true);
            youtubeOesTextureId = createExternalTexture();
            youtubeSurfaceTexture = new SurfaceTexture(youtubeOesTextureId);
            youtubeSurfaceTexture.setDefaultBufferSize(YOUTUBE_PORTRAIT_WIDTH, YOUTUBE_PORTRAIT_HEIGHT);
            youtubeSurfaceTexture.setOnFrameAvailableListener(texture -> youtubeSurfaceFrameAvailable = true);
            for (int i = 0; i < WEB_KINDS.length; i += 1) {
                webOesTextureIds[i] = createExternalTexture();
                webSurfaceTextures[i] = new SurfaceTexture(webOesTextureIds[i]);
                webSurfaceTextures[i].setDefaultBufferSize(YOUTUBE_PORTRAIT_WIDTH, YOUTUBE_PORTRAIT_HEIGHT);
                final int slotIndex = i;
                webSurfaceTextures[i].setOnFrameAvailableListener(texture -> webSurfaceFrameAvailable[slotIndex] = true);
            }
            openTextureId = createOpenTexture();
            galleryTextureId = createButtonTexture("Galeria");
            youtubeTextureId = createButtonTexture("YouTube");
            musicTextureId = createButtonTexture("Musicas");
            chromeTextureId = createButtonTexture("Chrome");
            spotifyTextureId = createButtonTexture("Spotify");
            meetTextureId = createButtonTexture("Meet");
            tiktokTextureId = createButtonTexture("TikTok");
            whatsappTextureId = createButtonTexture("WhatsApp");
            galleryPanelTextureId = createPanelTexture("Galeria", "Midias do celular", "Use setas ou seletor para navegar.");
            musicPanelTextureId = createPanelTexture("Musicas", "Audios do celular", "Pause, avance, aleatorio e repetir.");
            youtubePanelTextureId = createPanelTexture("YouTube", "Navegacao por itens", "WebView vivo entra nesta superficie.");
            chromePanelTextureId = createPanelTexture("Google", "Pesquisa e resultados", "Navegue por item como numa TV.");
            spotifyPanelTextureId = createPanelTexture("Spotify", "Playlists e musicas", "Web player entra nesta superficie.");
            meetPanelTextureId = createPanelTexture("Meet", "Reunioes", "Abra e navegue por foco.");
            tiktokPanelTextureId = createPanelTexture("TikTok", "Videos verticais", "Setas pulam item por item.");
            whatsappPanelTextureId = createPanelTexture("WhatsApp", "Web", "Login via WhatsApp Web.");
            arrowUpTextureId = createSmallButtonTexture("^");
            arrowDownTextureId = createSmallButtonTexture("v");
            arrowLeftTextureId = createSmallButtonTexture("<");
            arrowRightTextureId = createSmallButtonTexture(">");
            okTextureId = createSmallButtonTexture("OK");
            closeTextureId = createSmallButtonTexture("X");
            prevTextureId = createSmallButtonTexture("<<");
            playTextureId = createSmallButtonTexture("Play");
            pauseTextureId = createSmallButtonTexture("Pause");
            nextTextureId = createSmallButtonTexture(">>");
            shuffleTextureId = createSmallButtonTexture("Mix");
            repeatTextureId = createSmallButtonTexture("Loop");
            reticleTextureId = createReticleTexture();
            selectorTextureId = createCursorTexture(Color.rgb(30, 220, 255));
            pinchTextureId = createCursorTexture(Color.rgb(255, 214, 88));
            edgeHandleTextureId = createHandleTexture(false);
            cornerHandleTextureId = createHandleTexture(true);
            loadingTextureId = createLoadingTexture(context, "Seu universo 3D", "esta carregando");
            waitingCameraTextureId = createLoadingTexture(context, "Sincronizando camera", "espaco e experiencia");
            deniedTextureId = createLoadingTexture(context, "Camera bloqueada", "ative a permissao da camera");
            loadingStartedAt = SystemClock.uptimeMillis();
            CameraStarter starter = cameraStarter;
            if (starter != null) starter.start();
        }

        @Override
        public void onSurfaceChanged(GL10 gl, int width, int height) {
            screenWidth = Math.max(2, width);
            screenHeight = Math.max(2, height);
            eyeWidth = Math.max(2, screenWidth / 2);
            eyeHeight = screenHeight;
            cardboardApi.setScreenParams(screenWidth, screenHeight);
            renderResourcesReady = false;
        }

        @Override
        public void onDrawFrame(GL10 gl) {
            if (shutdown) return;
            if (screenWidth <= 0 || screenHeight <= 0) return;
            ensureVrResources();
            if (!renderResourcesReady) return;

            updateHeadPose();
            updateCameraTexture();
            updateYoutubeSurfaceTexture();
            updateWebSurfaceTextures();

            long now = SystemClock.uptimeMillis();
            renderNowMs = now;
            if (shouldShowFullScreenStartup(now)) {
                drawFullScreenStartup(now);
                return;
            }

            leftTarget.bind();
            GLES20.glViewport(0, 0, eyeWidth, eyeHeight);
            drawEyeScene();
            rightTarget.bind();
            GLES20.glViewport(0, 0, eyeWidth, eyeHeight);
            drawEyeScene();

            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            if (USE_SOFT_STEREO_COMPOSITOR) {
                drawSoftStereoToDisplay();
            } else {
                cardboardApi.renderEyeToDisplay(leftTarget.description, rightTarget.description);
            }
        }

        SurfaceTexture getCameraSurfaceTexture() {
            return cameraTexture;
        }

        SurfaceTexture getYoutubeSurfaceTexture() {
            return youtubeSurfaceTexture;
        }

        SurfaceTexture getWebSurfaceTexture(String kind) {
            int index = webSlotIndex(kind);
            if (index < 0) return null;
            return webSurfaceTextures[index];
        }

        void setCameraStarter(CameraStarter starter) {
            cameraStarter = starter;
            if (starter != null && cameraTexture != null) {
                starter.start();
            }
        }

        void setCameraDenied(boolean denied) {
            cameraDenied = denied;
        }

        void setCameraSensorOrientation(int orientation) {
            cameraSensorOrientation = orientation;
        }

        void setCameraBufferSize(int width, int height) {
            cameraBufferWidth = Math.max(1, width);
            cameraBufferHeight = Math.max(1, height);
        }

        void setHandGesture(float u, float v, boolean selectorActive, boolean pinchActive, long timestampMs) {
            rawHandU = clamp(u, 0f, 1f);
            rawHandV = clamp(v, 0f, 1f);
            int requestedMode = pinchActive ? 2 : (selectorActive ? 1 : 0);
            if (requestedMode == stableGestureMode) {
                candidateGestureMode = requestedMode;
                candidateGestureStartedAt = timestampMs;
            } else {
                if (requestedMode != candidateGestureMode) {
                    candidateGestureMode = requestedMode;
                    candidateGestureStartedAt = timestampMs;
                }
                long requiredStableMs = requestedMode == 0 ? 60L : 105L;
                if (timestampMs - candidateGestureStartedAt >= requiredStableMs) {
                    stableGestureMode = requestedMode;
                }
            }
            rawSelectorActive = stableGestureMode == 1;
            rawPinchActive = stableGestureMode == 2;
            rawHandTimestamp = timestampMs;
        }

        void clearHandGesture(long timestampMs) {
            rawSelectorActive = false;
            rawPinchActive = false;
            stableGestureMode = 0;
            candidateGestureMode = -1;
            candidateGestureStartedAt = timestampMs;
            rawHandTimestamp = timestampMs;
        }

        void setMediaItems(String[] galleryItems, String[] musicItems, Bitmap[] galleryThumbnails, Uri[] galleryUris, Uri[] musicUris) {
            nativeGalleryItems = galleryItems == null || galleryItems.length == 0
                ? new String[] {"Nenhuma midia encontrada"}
                : galleryItems;
            nativeMusicItems = musicItems == null || musicItems.length == 0
                ? new String[] {"Nenhuma musica encontrada"}
                : musicItems;
            nativeGalleryThumbnails = galleryThumbnails == null ? new Bitmap[0] : galleryThumbnails;
            nativeGalleryUris = galleryUris == null ? new Uri[0] : galleryUris;
            nativeMusicUris = musicUris == null ? new Uri[0] : musicUris;
            mediaReady = true;
            mediaRevision += 1;
        }

        void setYoutubeLoading(boolean loading) {
            youtubeLoading = loading;
            if (loading) {
                youtubeFrameReady = false;
            } else {
                youtubeFrameReady = true;
            }
        }

        void setYoutubeMode(String mode) {
            youtubeMode = mode == null ? "home" : mode;
            for (int i = 0; i < panelCount; i += 1) {
                VrPanel panel = panels[i];
                if (panel != null && "youtube".equals(panel.kind)) {
                    applyYoutubeAspect(panel);
                }
            }
        }

        void setWebLoading(String kind, boolean loading) {
            int index = webSlotIndex(kind);
            if (index < 0) return;
            webLoading[index] = loading;
            if (loading) {
                webSurfaceFrameReady[index] = false;
                webSurfaceFrameAvailable[index] = false;
            }
            if (!loading && "youtube".equals(WEB_KINDS[index])) {
                youtubeFrameReady = true;
            }
        }

        void setWebMode(String kind, String mode) {
            int index = webSlotIndex(kind);
            if (index < 0) return;
            webModes[index] = mode == null ? "home" : mode;
            if ("youtube".equals(WEB_KINDS[index])) {
                youtubeMode = webModes[index];
            }
            for (int i = 0; i < panelCount; i += 1) {
                VrPanel panel = panels[i];
                if (panel != null && WEB_KINDS[index].equals(panel.kind)) {
                    applyWebAspect(panel);
                }
            }
        }

        void setYoutubeFrame(Bitmap bitmap) {
            if (bitmap == null || shutdown) {
                if (bitmap != null && !bitmap.isRecycled()) bitmap.recycle();
                return;
            }
            int oldTexture = youtubeLiveTextureId;
            youtubeLiveTextureId = createTexture2d(bitmap);
            if (oldTexture != 0) {
                int[] old = new int[] {oldTexture};
                GLES20.glDeleteTextures(1, old, 0);
            }
            if (!youtubeLoading) {
                youtubeFrameReady = true;
            }
        }

        void resumeHeadTracker() {
            cardboardApi.resumeHeadTracker();
        }

        void pauseHeadTracker() {
            cardboardApi.pauseHeadTracker();
        }

        void shutdown() {
            shutdown = true;
            releaseMediaPlayer();
            if (youtubeLiveTextureId != 0) {
                int[] old = new int[] {youtubeLiveTextureId};
                GLES20.glDeleteTextures(1, old, 0);
                youtubeLiveTextureId = 0;
            }
            teardownVrResources();
            if (cameraTexture != null) {
                cameraTexture.release();
                cameraTexture = null;
            }
            if (youtubeSurfaceTexture != null) {
                youtubeSurfaceTexture.release();
                youtubeSurfaceTexture = null;
            }
            for (int i = 0; i < webSurfaceTextures.length; i += 1) {
                if (webSurfaceTextures[i] != null) {
                    webSurfaceTextures[i].release();
                    webSurfaceTextures[i] = null;
                }
            }
            cardboardApi.close();
        }

        private void ensureVrResources() {
            if (renderResourcesReady) return;
            teardownVrResources();
            cardboardApi.loadDeviceParams();
            createEyeFramebuffer();
            if (!USE_SOFT_STEREO_COMPOSITOR) {
                Mesh leftMesh = cardboardApi.getDistortionMesh(EyeType.LEFT);
                Mesh rightMesh = cardboardApi.getDistortionMesh(EyeType.RIGHT);
                cardboardApi.initializeRenderThread();
                cardboardApi.setMesh(leftMesh, EyeType.LEFT);
                cardboardApi.setMesh(rightMesh, EyeType.RIGHT);
            }
            renderResourcesReady = true;
        }

        private void createEyeFramebuffer() {
            leftTarget.create(eyeWidth, eyeHeight);
            rightTarget.create(eyeWidth, eyeHeight);
        }

        private void teardownVrResources() {
            leftTarget.destroy();
            rightTarget.destroy();
        }

        private void updateHeadPose() {
            cardboardApi.getPose(posePosition, poseOrientation);
            float[] matrix = MathUtils.getMatrixFromPose(posePosition, poseOrientation);
            System.arraycopy(matrix, 0, headPose, 0, 16);
            // Verified functional on VRBox: match Cardboard HeadTransform row-basis indexing.
            // Do not convert these to column indexing. Row basis keeps fixed panels moving opposite
            // to head motion: turn right -> panel exits left, look up -> panel exits down.
            currentRight[0] = headPose[0];
            currentRight[1] = headPose[4];
            currentRight[2] = headPose[8];
            normalizeVector(currentRight, 1f, 0f, 0f);
            currentUp[0] = headPose[1];
            currentUp[1] = headPose[5];
            currentUp[2] = headPose[9];
            normalizeVector(currentUp, 0f, 1f, 0f);
            currentForward[0] = -headPose[2];
            currentForward[1] = -headPose[6];
            currentForward[2] = -headPose[10];
            normalizeVector(currentForward, 0f, 0f, -1f);
            currentYaw = (float) Math.atan2(currentForward[0], -currentForward[2]);
            currentPitch = (float) Math.asin(clamp(currentForward[1], -1f, 1f));
            if (!anchorReady) {
                copyVector(openAnchorDir, currentForward);
                openAnchorYaw = currentYaw;
                openAnchorPitch = currentPitch;
                anchorReady = true;
            }
        }

        private void updateCameraTexture() {
            if (cameraTexture != null && frameAvailable) {
                frameAvailable = false;
                cameraTexture.updateTexImage();
                cameraTexture.getTransformMatrix(cameraTexMatrix);
                updateCameraCorrectionMatrix();
                cameraFrameReady = true;
                if (firstCameraFrameAt == 0L) {
                    firstCameraFrameAt = SystemClock.uptimeMillis();
                }
            }
        }

        private void updateYoutubeSurfaceTexture() {
            if (youtubeSurfaceTexture != null && youtubeSurfaceFrameAvailable) {
                youtubeSurfaceFrameAvailable = false;
                youtubeSurfaceTexture.updateTexImage();
                youtubeSurfaceTexture.getTransformMatrix(youtubeTexMatrix);
                youtubeSurfaceFrameReady = true;
                if (!youtubeLoading) {
                    youtubeFrameReady = true;
                }
            }
        }

        private void updateWebSurfaceTextures() {
            for (int i = 0; i < webSurfaceTextures.length; i += 1) {
                SurfaceTexture texture = webSurfaceTextures[i];
                if (texture != null && webSurfaceFrameAvailable[i]) {
                    webSurfaceFrameAvailable[i] = false;
                    texture.updateTexImage();
                    texture.getTransformMatrix(webTexMatrices[i]);
                    webSurfaceFrameReady[i] = true;
                    if (!webLoading[i] && "youtube".equals(WEB_KINDS[i])) {
                        youtubeFrameReady = true;
                    }
                }
            }
        }

        private boolean shouldShowFullScreenStartup(long now) {
            long age = now - loadingStartedAt;
            if (cameraDenied || !cameraFrameReady || age < MIN_LOADING_MS) return true;
            return age < MAX_BOOT_PRELOAD_WAIT_MS && (!mediaReady || !youtubeFrameReady);
        }

        private void drawFullScreenStartup(long now) {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glViewport(0, 0, screenWidth, screenHeight);
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            int texture = cameraDenied
                ? deniedTextureId
                : (cameraFrameReady && now - loadingStartedAt < MIN_LOADING_MS ? loadingTextureId : waitingCameraTextureId);
            drawComfortTexture(texture, fullscreenBuffer, FULLSCREEN_VERTICES, 0f, 0f);
        }

        private void drawEyeScene() {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            if (cameraFrameReady && !cameraDenied) {
                drawCameraBackground();
                drawVrPanels();
                drawOpenPanel();
                drawHandGestureCursor();
            } else {
                int texture = cameraDenied ? deniedTextureId : (cameraFrameReady ? loadingTextureId : waitingCameraTextureId);
                drawComfortTexture(texture, statusBuffer, STATUS_VERTICES, 0f, 0f);
            }
            drawReticle();
        }

        private void updateCameraCorrectionMatrix() {
            int displayRotation = getDisplayRotationDegrees();
            int correction = (cameraSensorOrientation + displayRotation + 270) % 360;
            float rotatedAspect = correction == 90 || correction == 270
                ? (float) cameraBufferHeight / (float) cameraBufferWidth
                : (float) cameraBufferWidth / (float) cameraBufferHeight;
            float targetAspect = eyeHeight == 0 ? 1f : (float) eyeWidth / (float) eyeHeight;
            float scaleX = 1f;
            float scaleY = 1f;
            // Preserve the complete camera frame. Cropping looks cleaner, but it zooms the
            // passthrough and makes hand interaction much harder inside a VRBox.

            Matrix.setIdentityM(cameraCropMatrix, 0);
            Matrix.translateM(cameraCropMatrix, 0, 0.5f, 0.5f, 0f);
            Matrix.rotateM(cameraCropMatrix, 0, correction, 0f, 0f, 1f);
            Matrix.scaleM(cameraCropMatrix, 0, -scaleX, scaleY, 1f);
            Matrix.translateM(cameraCropMatrix, 0, -0.5f, -0.5f, 0f);
            Matrix.multiplyMM(cameraCorrectedTexMatrix, 0, cameraTexMatrix, 0, cameraCropMatrix, 0);
        }

        private int getDisplayRotationDegrees() {
            if (!(context instanceof Activity)) return 0;
            int rotation = ((Activity) context).getWindowManager().getDefaultDisplay().getRotation();
            switch (rotation) {
                case Surface.ROTATION_90:
                    return 90;
                case Surface.ROTATION_180:
                    return 180;
                case Surface.ROTATION_270:
                    return 270;
                case Surface.ROTATION_0:
                default:
                    return 0;
            }
        }

        private void drawCameraBackground() {
            if (cameraTextureId == 0) return;
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glUseProgram(oesProgram);
            int position = GLES20.glGetAttribLocation(oesProgram, "aPosition");
            int texCoord = GLES20.glGetAttribLocation(oesProgram, "aTexCoord");
            int textureMatrix = GLES20.glGetUniformLocation(oesProgram, "uTexMatrix");
            int texture = GLES20.glGetUniformLocation(oesProgram, "uTexture");
            int alpha = GLES20.glGetUniformLocation(oesProgram, "uAlpha");
            fullscreenBuffer.position(0);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, fullscreenBuffer);
            GLES20.glEnableVertexAttribArray(position);
            fullscreenBuffer.position(2);
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, fullscreenBuffer);
            GLES20.glEnableVertexAttribArray(texCoord);
            GLES20.glUniformMatrix4fv(textureMatrix, 1, false, cameraCorrectedTexMatrix, 0);
            GLES20.glUniform1f(alpha, 1f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, cameraTextureId);
            GLES20.glUniform1i(texture, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(texCoord);
        }

        private void drawOesRectTexture(int textureId, float[] texMatrix, float centerX, float centerY, float halfWidth, float halfHeight, float alphaValue) {
            dynamicVertices[0] = centerX - halfWidth;
            dynamicVertices[1] = centerY - halfHeight;
            dynamicVertices[2] = 0f;
            dynamicVertices[3] = 0f;
            dynamicVertices[4] = centerX + halfWidth;
            dynamicVertices[5] = centerY - halfHeight;
            dynamicVertices[6] = 1f;
            dynamicVertices[7] = 0f;
            dynamicVertices[8] = centerX - halfWidth;
            dynamicVertices[9] = centerY + halfHeight;
            dynamicVertices[10] = 0f;
            dynamicVertices[11] = 1f;
            dynamicVertices[12] = centerX + halfWidth;
            dynamicVertices[13] = centerY + halfHeight;
            dynamicVertices[14] = 1f;
            dynamicVertices[15] = 1f;
            dynamicBuffer.position(0);
            dynamicBuffer.put(dynamicVertices, 0, 16);
            dynamicBuffer.position(0);

            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glUseProgram(oesProgram);
            int position = GLES20.glGetAttribLocation(oesProgram, "aPosition");
            int texCoord = GLES20.glGetAttribLocation(oesProgram, "aTexCoord");
            int textureMatrix = GLES20.glGetUniformLocation(oesProgram, "uTexMatrix");
            int texture = GLES20.glGetUniformLocation(oesProgram, "uTexture");
            int alpha = GLES20.glGetUniformLocation(oesProgram, "uAlpha");
            dynamicBuffer.position(0);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, dynamicBuffer);
            GLES20.glEnableVertexAttribArray(position);
            dynamicBuffer.position(2);
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, dynamicBuffer);
            GLES20.glEnableVertexAttribArray(texCoord);
            GLES20.glUniformMatrix4fv(textureMatrix, 1, false, texMatrix, 0);
            GLES20.glUniform1f(alpha, clamp(alphaValue, 0f, 1f));
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);
            GLES20.glUniform1i(texture, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(texCoord);
        }

        private void drawOpenPanel() {
            openPanelVisible = false;
            menuHitCount = 0;
            if (!anchorReady) return;
            float[] center = projectAnchor(openAnchorDir);
            if (center == null) {
                return;
            }
            float centerX = center[0];
            float centerY = center[1];
            openPanelVisible = true;
            openPanelCenterX = centerX;
            openPanelCenterY = centerY;
            drawComfortTexture(openTextureId, panelBuffer, PANEL_VERTICES, centerX, centerY);
            if (openMenuVisible) {
                drawMenuButton("gallery", galleryTextureId, centerX - 0.64f, centerY + 0.12f);
                drawMenuButton("music", musicTextureId, centerX - 0.46f, centerY + 0.46f);
                drawMenuButton("youtube", youtubeTextureId, centerX - 0.16f, centerY - 0.42f);
                drawMenuButton("google", chromeTextureId, centerX + 0.18f, centerY + 0.46f);
                drawMenuButton("spotify", spotifyTextureId, centerX + 0.50f, centerY + 0.24f);
                drawMenuButton("meet", meetTextureId, centerX + 0.64f, centerY - 0.12f);
                drawMenuButton("tiktok", tiktokTextureId, centerX + 0.26f, centerY - 0.50f);
                drawMenuButton("whatsapp", whatsappTextureId, centerX - 0.54f, centerY - 0.26f);
            }
        }

        private void drawMenuButton(String kind, int textureId, float centerX, float centerY) {
            drawComfortTexture(textureId, menuButtonBuffer, MENU_BUTTON_VERTICES, centerX, centerY);
            if (menuHitCount < menuHits.length) {
                if (menuHits[menuHitCount] == null) {
                    menuHits[menuHitCount] = new MenuHit();
                }
                menuHits[menuHitCount].set(kind, centerX, centerY, 0.24f, 0.095f);
                menuHitCount += 1;
            }
        }

        private void drawVrPanels() {
            boolean youtubeVisibleThisFrame = false;
            for (int i = 0; i < panelCount; i += 1) {
                VrPanel panel = panels[i];
                if (panel == null) continue;
                panel.visible = false;
                if (panel.mediaRevision != mediaRevision && ("gallery".equals(panel.kind) || "music".equals(panel.kind))) {
                    refreshPanelTexture(panel);
                }
                float[] center = projectAnchor(panel.anchorDir);
                if (center == null) continue;
                panel.visible = true;
                panel.centerX = center[0];
                panel.centerY = center[1];
                int webIndex = webSlotIndex(panel.kind);
                if (webIndex >= 0) {
                    applyWebAspect(panel);
                }
                if ("youtube".equals(panel.kind)) {
                    youtubeVisibleThisFrame = true;
                    if (browserController != null) {
                        browserController.updateYoutubeOverlay(
                            panel.centerX,
                            panel.centerY,
                            panelDisplayHalfWidth(panel),
                            panelDisplayHalfHeight(panel),
                            true,
                            youtubeMode);
                    }
                }
                float panelAlpha = panelInteractionAlpha(i, panel);
                if (webIndex >= 0 && webOesTextureIds[webIndex] != 0 && webSurfaceFrameReady[webIndex]) {
                    drawOesRectTexture(
                        webOesTextureIds[webIndex],
                        webTexMatrices[webIndex],
                        panel.centerX,
                        panel.centerY,
                        panelDisplayHalfWidth(panel),
                        panelDisplayHalfHeight(panel),
                        panelAlpha);
                } else {
                    int textureId = panel.textureId;
                    drawRectTexture(
                        textureId,
                        panel.centerX,
                        panel.centerY,
                        panelDisplayHalfWidth(panel),
                        panelDisplayHalfHeight(panel),
                        panelAlpha);
                }
                if (shouldShowPinchZones(i)) {
                    drawPanelPinchZones(panel);
                }
                if (shouldShowPanelControls(i)) {
                    drawPanelControls(panel);
                }
            }
            if (!youtubeVisibleThisFrame && browserController != null) {
                browserController.updateYoutubeOverlay(0f, 0f, 0f, 0f, false, youtubeMode);
            }
        }

        private float panelInteractionAlpha(int index, VrPanel panel) {
            if (panel == null) return 1f;
            if (index == activePinchPanel) return 0.44f;
            if (handSmoothReady && (rawSelectorActive || rawPinchActive)) {
                float halfW = panelDisplayHalfWidth(panel);
                float halfH = panelDisplayHalfHeight(panel);
                if (isPointInside(smoothHandX, smoothHandY, panel.centerX, panel.centerY, halfW, halfH)) {
                    return 0.46f;
                }
            }
            return 1f;
        }

        private boolean shouldShowPanelControls(int index) {
            VrPanel panel = index >= 0 && index < panelCount ? panels[index] : null;
            return panel != null && !"photo".equals(panel.kind) && index == focusedPanelIndex && renderNowMs <= focusedPanelUntilMs;
        }

        private void updateFocusedPanel(float cursorX, float cursorY) {
            int index = findPanelBodyOrControlsAt(cursorX, cursorY);
            if (index >= 0) {
                focusedPanelIndex = index;
                focusedPanelUntilMs = SystemClock.uptimeMillis() + 1800L;
            } else if (renderNowMs > focusedPanelUntilMs) {
                focusedPanelIndex = -1;
            }
        }

        private int findPanelBodyOrControlsAt(float x, float y) {
            for (int i = panelCount - 1; i >= 0; i -= 1) {
                VrPanel panel = panels[i];
                if (panel == null || !panel.visible) continue;
                float halfW = panelDisplayHalfWidth(panel);
                float halfH = panelDisplayHalfHeight(panel);
                if (isPointInside(x, y, panel.centerX, panel.centerY, halfW, halfH)) {
                    return i;
                }
                if (isNearPanelCorner(panel, x, y) || isNearPanelMoveEdge(panel, x, y)) {
                    return i;
                }
                if (i == focusedPanelIndex && panelControlsContain(panel, x, y)) {
                    return i;
                }
            }
            return -1;
        }

        private boolean shouldShowPinchZones(int index) {
            return index == activePinchPanel || (index == focusedPanelIndex && renderNowMs <= focusedPanelUntilMs);
        }

        private boolean panelControlsContain(VrPanel panel, float x, float y) {
            if ("photo".equals(panel.kind)) return false;
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            float padX = panel.centerX + halfW + 0.22f;
            float padY = panel.centerY;
            if (isPointInside(x, y, panel.centerX, panel.centerY + halfH + 0.15f, 0.105f, 0.105f)) return true;
            if (isPointInside(x, y, padX, padY + 0.30f, 0.112f, 0.112f)) return true;
            if (isPointInside(x, y, padX, padY - 0.30f, 0.112f, 0.112f)) return true;
            if (isPointInside(x, y, padX - 0.17f, padY, 0.112f, 0.112f)) return true;
            if (isPointInside(x, y, padX + 0.17f, padY, 0.112f, 0.112f)) return true;
            if (isPointInside(x, y, padX, padY, 0.160f, 0.160f)) return true;
            if ("music".equals(panel.kind)) {
                float controlsY = panel.centerY - halfH - 0.14f;
                float startX = panel.centerX - 0.38f;
                return isPointInside(x, y, startX, controlsY, 0.095f, 0.070f)
                    || isPointInside(x, y, startX + 0.19f, controlsY, 0.110f, 0.070f)
                    || isPointInside(x, y, startX + 0.40f, controlsY, 0.095f, 0.070f)
                    || isPointInside(x, y, startX + 0.60f, controlsY, 0.098f, 0.070f)
                    || isPointInside(x, y, startX + 0.80f, controlsY, 0.095f, 0.070f);
            }
            return false;
        }

        private void drawPanelControls(VrPanel panel) {
            if ("photo".equals(panel.kind)) return;
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            float padX = panel.centerX + halfW + 0.22f;
            float padY = panel.centerY;
            drawRectTexture(closeTextureId, panel.centerX, panel.centerY + halfH + 0.15f, 0.075f, 0.075f);
            drawRectTexture(arrowUpTextureId, padX, padY + 0.30f, 0.085f, 0.085f);
            drawRectTexture(arrowDownTextureId, padX, padY - 0.30f, 0.085f, 0.085f);
            drawRectTexture(arrowLeftTextureId, padX - 0.17f, padY, 0.085f, 0.085f);
            drawRectTexture(arrowRightTextureId, padX + 0.17f, padY, 0.085f, 0.085f);
            drawRectTexture(okTextureId, padX, padY, 0.128f, 0.128f);

            if ("music".equals(panel.kind)) {
                float controlsY = panel.centerY - halfH - 0.14f;
                float startX = panel.centerX - 0.38f;
                drawRectTexture(prevTextureId, startX, controlsY, 0.086f, 0.062f);
                drawRectTexture(panel.musicPlaying ? pauseTextureId : playTextureId, startX + 0.19f, controlsY, 0.102f, 0.062f);
                drawRectTexture(nextTextureId, startX + 0.40f, controlsY, 0.086f, 0.062f);
                drawRectTexture(shuffleTextureId, startX + 0.60f, controlsY, 0.090f, 0.062f);
                drawRectTexture(repeatTextureId, startX + 0.80f, controlsY, 0.086f, 0.062f);
            }
        }

        private void drawPanelPinchZones(VrPanel panel) {
            if (panel == null || !panel.visible) return;
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            float edge = 0.020f;
            float corner = 0.058f;
            float alpha = 0.62f;
            drawRectTexture(edgeHandleTextureId, panel.centerX - halfW, panel.centerY, edge, halfH * 0.72f, alpha);
            drawRectTexture(edgeHandleTextureId, panel.centerX + halfW, panel.centerY, edge, halfH * 0.72f, alpha);
            drawRectTexture(edgeHandleTextureId, panel.centerX, panel.centerY - halfH, halfW * 0.72f, edge, alpha);
            drawRectTexture(edgeHandleTextureId, panel.centerX, panel.centerY + halfH, halfW * 0.72f, edge, alpha);
            drawRectTexture(cornerHandleTextureId, panel.centerX - halfW, panel.centerY - halfH, corner, corner, alpha);
            drawRectTexture(cornerHandleTextureId, panel.centerX + halfW, panel.centerY - halfH, corner, corner, alpha);
            drawRectTexture(cornerHandleTextureId, panel.centerX - halfW, panel.centerY + halfH, corner, corner, alpha);
            drawRectTexture(cornerHandleTextureId, panel.centerX + halfW, panel.centerY + halfH, corner, corner, alpha);
        }

        private void drawReticle() {
            drawComfortTexture(reticleTextureId, reticleBuffer, RETICLE_VERTICES, 0f, 0f);
        }

        private void drawHandGestureCursor() {
            boolean selectorActive = rawSelectorActive;
            boolean pinchActive = rawPinchActive;
            if (!selectorActive && !pinchActive) {
                handSmoothReady = false;
                if (browserController != null) {
                    browserController.updatePointer(0f, 0f, false, false);
                }
                return;
            }
            long ageMs = SystemClock.uptimeMillis() - rawHandTimestamp;
            if (ageMs > 650L) {
                handSmoothReady = false;
                if (browserController != null) {
                    browserController.updatePointer(0f, 0f, false, false);
                }
                return;
            }
            float[] mapped = mapCameraUvToScreenClip(rawHandU, rawHandV);
            float targetX = mapped[0];
            float targetY = mapped[1];
            if (!handSmoothReady) {
                smoothHandX = targetX;
                smoothHandY = targetY;
                handSmoothReady = true;
            } else {
                float motion = distance(smoothHandX, smoothHandY, targetX, targetY);
                float alpha = motion > 0.18f ? 0.94f : (motion > 0.06f ? 0.76f : 0.42f);
                smoothHandX += (targetX - smoothHandX) * alpha;
                smoothHandY += (targetY - smoothHandY) * alpha;
            }
            updateFocusedPanel(smoothHandX, smoothHandY);
            updatePanelPinch(pinchActive, smoothHandX, smoothHandY);
            int texture = pinchActive ? pinchTextureId : selectorTextureId;
            updateSelectorInteractions(selectorActive && !pinchActive, smoothHandX, smoothHandY);
            if (browserController != null) {
                browserController.updatePointer(smoothHandX, smoothHandY, true, false);
            }
            drawComfortTexture(texture, handCursorBuffer, HAND_CURSOR_VERTICES, smoothHandX, smoothHandY);
        }

        private void updateSelectorInteractions(boolean selectorActive, float cursorX, float cursorY) {
            long now = SystemClock.uptimeMillis();
            String target = selectorTargetAt(cursorX, cursorY);
            if (!selectorActive) {
                selectorDwellTarget = "";
                selectorDwellResolvedTarget = "";
                return;
            }
            if (target == null) {
                if (!selectorDwellTarget.isEmpty()
                    && distance(cursorX, cursorY, selectorDwellX, selectorDwellY) < 0.12f
                    && now - selectorDwellStartedAt < SELECTOR_DWELL_MS + 420L) {
                    target = selectorDwellResolvedTarget;
                } else {
                    selectorDwellTarget = "";
                    selectorDwellResolvedTarget = "";
                    return;
                }
            }
            String stableTarget = stableSelectorTarget(target);
            if (!stableTarget.equals(selectorDwellTarget)) {
                selectorDwellTarget = stableTarget;
                selectorDwellResolvedTarget = target;
                selectorDwellStartedAt = now;
                selectorDwellX = cursorX;
                selectorDwellY = cursorY;
                return;
            }
            selectorDwellResolvedTarget = target;
            selectorDwellX += (cursorX - selectorDwellX) * 0.25f;
            selectorDwellY += (cursorY - selectorDwellY) * 0.25f;
            if (now - selectorDwellStartedAt >= SELECTOR_DWELL_MS && now - lastSelectorActionAt >= SELECTOR_CLICK_COOLDOWN_MS) {
                executeSelectorTarget(selectorDwellResolvedTarget);
                lastSelectorActionAt = now;
                selectorDwellTarget = "";
                selectorDwellResolvedTarget = "";
            }
        }

        private String stableSelectorTarget(String target) {
            if (target == null) return "";
            if (target.contains(":webtap:")) {
                int webTap = target.indexOf(":webtap:");
                return target.substring(0, webTap + ":webtap".length() + 1);
            }
            return target;
        }

        private String selectorTargetAt(float cursorX, float cursorY) {
            if (openPanelVisible && isPointInsideOpenPanel(cursorX, cursorY)) {
                return "open";
            }
            if (openMenuVisible) {
                for (int i = 0; i < menuHitCount; i += 1) {
                    MenuHit hit = menuHits[i];
                    if (hit != null && hit.contains(cursorX, cursorY)) {
                        return "menu:" + hit.kind;
                    }
                }
            }
            for (int i = panelCount - 1; i >= 0; i -= 1) {
                VrPanel panel = panels[i];
                if (panel == null || !panel.visible) continue;
                String panelTarget = panelTargetAt(i, panel, cursorX, cursorY);
                if (panelTarget != null) return panelTarget;
            }
            return null;
        }

        private String panelTargetAt(int index, VrPanel panel, float cursorX, float cursorY) {
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            if (halfW <= 0f || halfH <= 0f) return null;
            float padX = panel.centerX + halfW + 0.22f;
            float padY = panel.centerY;
            if (shouldShowPanelControls(index)) {
                if (isPointInside(cursorX, cursorY, panel.centerX, panel.centerY + halfH + 0.15f, 0.105f, 0.105f)) return "panel:" + index + ":close";
                if (isPointInside(cursorX, cursorY, padX, padY + 0.30f, 0.112f, 0.112f)) return "panel:" + index + ":up";
                if (isPointInside(cursorX, cursorY, padX, padY - 0.30f, 0.112f, 0.112f)) return "panel:" + index + ":down";
                if (isPointInside(cursorX, cursorY, padX - 0.17f, padY, 0.112f, 0.112f)) return "panel:" + index + ":left";
                if (isPointInside(cursorX, cursorY, padX + 0.17f, padY, 0.112f, 0.112f)) return "panel:" + index + ":right";
                if (isPointInside(cursorX, cursorY, padX, padY, 0.160f, 0.160f)) return "panel:" + index + ":select";
                if ("music".equals(panel.kind)) {
                    float controlsY = panel.centerY - halfH - 0.14f;
                    float startX = panel.centerX - 0.38f;
                    if (isPointInside(cursorX, cursorY, startX, controlsY, 0.095f, 0.070f)) return "panel:" + index + ":music:0";
                    if (isPointInside(cursorX, cursorY, startX + 0.19f, controlsY, 0.110f, 0.070f)) return "panel:" + index + ":music:1";
                    if (isPointInside(cursorX, cursorY, startX + 0.40f, controlsY, 0.095f, 0.070f)) return "panel:" + index + ":music:2";
                    if (isPointInside(cursorX, cursorY, startX + 0.60f, controlsY, 0.098f, 0.070f)) return "panel:" + index + ":music:3";
                    if (isPointInside(cursorX, cursorY, startX + 0.80f, controlsY, 0.095f, 0.070f)) return "panel:" + index + ":music:4";
                }
            }
            if ("photo".equals(panel.kind)) {
                return null;
            }
            float localX = (cursorX - panel.centerX) / halfW;
            float localY = (cursorY - panel.centerY) / halfH;
            if (localX < -1f || localX > 1f || localY < -1f || localY > 1f) return null;
            if (isWebKind(panel.kind)) {
                int x = clamp((int) ((localX + 1f) * 500f), 0, 1000);
                int y = clamp((int) ((1f - localY) * 500f), 0, 1000);
                return "panel:" + index + ":webtap:" + x + ":" + y;
            }
            int item = panelItemAt(panel, localX, localY);
            if (item >= 0) return "panel:" + index + ":item:" + item;
            return null;
        }

        private boolean isPointInside(float x, float y, float centerX, float centerY, float halfWidth, float halfHeight) {
            return x >= centerX - halfWidth
                && x <= centerX + halfWidth
                && y >= centerY - halfHeight
                && y <= centerY + halfHeight;
        }

        private int panelItemAt(VrPanel panel, float localX, float localY) {
            int count = panel.items == null ? 0 : panel.items.length;
            if (count == 0) return -1;
            if ("gallery".equals(panel.kind) || "youtube".equals(panel.kind)) {
                float px = (localX + 1f) * 600f;
                float py = (1f - localY) * 380f;
                int cardW = 238;
                int cardH = 168;
                int gapX = 28;
                int gapY = 48;
                int originX = 72;
                int originY = 196;
                if ("youtube".equals(panel.kind)) {
                    originY = 214;
                }
                for (int i = 0; i < 6; i += 1) {
                    int item = panel.scrollOffset + i;
                    if (item >= count) break;
                    int col = i % 3;
                    int row = i / 3;
                    float x = originX + col * (cardW + gapX);
                    float y = originY + row * (cardH + gapY);
                    if (px >= x && px <= x + cardW && py >= y && py <= y + cardH + 36) {
                        return item;
                    }
                }
                return -1;
            }
            float contentLeft = -0.92f;
            float contentRight = 0.92f;
            float contentTop = 0.56f;
            float rowHeight = 0.24f;
            if (localX < contentLeft || localX > contentRight || localY > contentTop) return -1;
            int row = (int) ((contentTop - localY) / rowHeight);
            if (row < 0 || row > 4) return -1;
            int item = panel.scrollOffset + row;
            return item < count ? item : -1;
        }

        private void executeSelectorTarget(String target) {
            if ("open".equals(target)) {
                openMenuVisible = true;
                return;
            }
            if (target.startsWith("menu:")) {
                createPanel(target.substring(5));
                openMenuVisible = false;
                return;
            }
            if (target.startsWith("panel:")) {
                executePanelTarget(target);
            }
        }

        private void executePanelTarget(String target) {
            String[] parts = target.split(":");
            if (parts.length < 3) return;
            int index;
            try {
                index = Integer.parseInt(parts[1]);
            } catch (NumberFormatException ignored) {
                return;
            }
            if (index < 0 || index >= panelCount || panels[index] == null) return;
            VrPanel panel = panels[index];
            String action = parts[2];
            int count = panel.items == null ? 0 : panel.items.length;
            if ("close".equals(action)) {
                removePanel(index);
                return;
            } else if (isWebKind(panel.kind) && ("up".equals(action) || "down".equals(action) || "left".equals(action) || "right".equals(action) || "select".equals(action))) {
                if (browserController != null) {
                    browserController.commandWeb(panel.kind, action);
                }
                return;
            } else if (isWebKind(panel.kind) && "webtap".equals(action) && parts.length >= 5) {
                try {
                    float xRatio = clamp(Integer.parseInt(parts[3]) / 1000f, 0f, 1f);
                    float yRatio = clamp(Integer.parseInt(parts[4]) / 1000f, 0f, 1f);
                    if (browserController != null) {
                        browserController.tapWeb(panel.kind, xRatio, yRatio);
                    }
                } catch (NumberFormatException ignored) {
                }
                return;
            } else if ("up".equals(action)) {
                panel.selectedIndex = clamp(panel.selectedIndex - 1, 0, Math.max(0, count - 1));
            } else if ("down".equals(action)) {
                panel.selectedIndex = clamp(panel.selectedIndex + 1, 0, Math.max(0, count - 1));
            } else if ("left".equals(action)) {
                panel.selectedIndex = clamp(panel.selectedIndex - 1, 0, Math.max(0, count - 1));
            } else if ("right".equals(action)) {
                panel.selectedIndex = clamp(panel.selectedIndex + 1, 0, Math.max(0, count - 1));
            } else if ("select".equals(action)) {
                activatePanelSelection(panel);
            } else if ("item".equals(action) && parts.length >= 4) {
                try {
                    panel.selectedIndex = clamp(Integer.parseInt(parts[3]), 0, Math.max(0, count - 1));
                    activatePanelSelection(panel);
                } catch (NumberFormatException ignored) {
                }
            } else if ("music".equals(action) && parts.length >= 4) {
                executeMusicButton(panel, parts[3]);
            }
            ensureSelectedVisible(panel);
            refreshPanelTexture(panel);
        }

        private void activatePanelSelection(VrPanel panel) {
            if ("music".equals(panel.kind)) {
                playSelectedMusic(panel);
            } else if ("gallery".equals(panel.kind)) {
                createPhotoPanel(panel.selectedIndex, panel);
            } else {
                panel.activatedIndex = panel.selectedIndex;
            }
        }

        private void removePanel(int index) {
            if (index < 0 || index >= panelCount) return;
            for (int i = index; i < panelCount - 1; i += 1) {
                panels[i] = panels[i + 1];
            }
            panelCount -= 1;
            panels[panelCount] = null;
            activePinchPanel = -1;
            activePinchResize = false;
            if (browserController != null) {
                for (String kind : WEB_KINDS) {
                    if (!hasPanelKind(kind)) {
                        browserController.closeWebIfUnused(kind);
                    }
                }
            }
        }

        private boolean hasPanelKind(String kind) {
            for (int i = 0; i < panelCount; i += 1) {
                VrPanel panel = panels[i];
                if (panel != null && kind.equals(panel.kind)) {
                    return true;
                }
            }
            return false;
        }

        private void executeMusicButton(VrPanel panel, String button) {
            if ("0".equals(button)) {
                panel.selectedIndex = Math.max(0, panel.selectedIndex - 1);
                if (panel.musicPlaying) {
                    playSelectedMusic(panel);
                }
            } else if ("1".equals(button)) {
                toggleSelectedMusic(panel);
            } else if ("2".equals(button)) {
                int count = panel.items == null ? 0 : panel.items.length;
                panel.selectedIndex = clamp(panel.selectedIndex + 1, 0, Math.max(0, count - 1));
                if (panel.musicPlaying) {
                    playSelectedMusic(panel);
                }
            } else if ("3".equals(button)) {
                panel.shuffle = !panel.shuffle;
            } else if ("4".equals(button)) {
                panel.repeat = !panel.repeat;
            }
        }

        private void toggleSelectedMusic(VrPanel panel) {
            if (mediaPlayer != null && currentMusicIndex == panel.selectedIndex) {
                try {
                    if (mediaPlayer.isPlaying()) {
                        mediaPlayer.pause();
                        panel.musicPlaying = false;
                    } else {
                        mediaPlayer.start();
                        panel.musicPlaying = true;
                    }
                    return;
                } catch (IllegalStateException ignored) {
                }
            }
            playSelectedMusic(panel);
        }

        private void playSelectedMusic(VrPanel panel) {
            int index = panel.selectedIndex;
            if (index < 0 || index >= nativeMusicUris.length) {
                panel.musicPlaying = false;
                return;
            }
            Uri uri = nativeMusicUris[index];
            if (uri == null) {
                panel.musicPlaying = false;
                return;
            }
            releaseMediaPlayer();
            try {
                mediaPlayer = new MediaPlayer();
                mediaPlayer.setDataSource(context, uri);
                mediaPlayer.setOnPreparedListener(player -> {
                    try {
                        player.start();
                    } catch (IllegalStateException ignored) {
                    }
                });
                mediaPlayer.setOnCompletionListener(player -> {
                    if (panel.repeat) {
                        playSelectedMusic(panel);
                    } else {
                        int count = panel.items == null ? 0 : panel.items.length;
                        panel.selectedIndex = clamp(panel.selectedIndex + 1, 0, Math.max(0, count - 1));
                        if (panel.selectedIndex < nativeMusicUris.length) {
                            playSelectedMusic(panel);
                        } else {
                            panel.musicPlaying = false;
                        }
                    }
                });
                mediaPlayer.prepareAsync();
                currentMusicIndex = index;
                panel.musicPlaying = true;
            } catch (Exception ignored) {
                releaseMediaPlayer();
                panel.musicPlaying = false;
            }
        }

        private void releaseMediaPlayer() {
            if (mediaPlayer == null) return;
            try {
                mediaPlayer.stop();
            } catch (IllegalStateException ignored) {
            }
            mediaPlayer.release();
            mediaPlayer = null;
            currentMusicIndex = -1;
        }

        private void ensureSelectedVisible(VrPanel panel) {
            if (panel.selectedIndex < panel.scrollOffset) {
                panel.scrollOffset = panel.selectedIndex;
            }
            if (panel.selectedIndex > panel.scrollOffset + 4) {
                panel.scrollOffset = panel.selectedIndex - 4;
            }
            panel.scrollOffset = Math.max(0, panel.scrollOffset);
        }

        private boolean isPointInsideOpenPanel(float x, float y) {
            return x >= openPanelCenterX - 0.32f
                && x <= openPanelCenterX + 0.32f
                && y >= openPanelCenterY - 0.095f
                && y <= openPanelCenterY + 0.095f;
        }

        private void createPanel(String kind) {
            if (panelCount >= panels.length) return;
            VrPanel panel = new VrPanel();
            panel.kind = kind;
            panel.textureId = panelTextureForKind(kind);
            float initialX = (panelCount % 3 - 1) * 0.34f;
            float initialY = 0.04f + (panelCount / 3) * 0.10f;
            setAnchorFromScreen(panel.anchorDir, initialX, initialY);
            panel.yaw = currentYaw - initialX * COMFORT_HALF_FOV_X;
            panel.pitch = currentPitch + initialY * COMFORT_HALF_FOV_Y;
            panel.halfWidth = 0.50f;
            panel.halfHeight = 0.32f;
            panel.scale = 1f;
            panel.depth = 1f + Math.min(4, panelCount) * 0.10f;
            panel.items = itemsForKind(kind);
            if (isWebKind(kind)) {
                applyWebAspect(panel);
                if (browserController != null) {
                    browserController.openWeb(kind);
                }
            } else {
                panel.mediaRevision = mediaRevision;
                refreshPanelTexture(panel);
            }
            panels[panelCount] = panel;
            panelCount += 1;
        }

        private void createPhotoPanel(int itemIndex, VrPanel sourcePanel) {
            if (panelCount >= panels.length || itemIndex < 0 || itemIndex >= nativeGalleryItems.length) return;
            VrPanel panel = new VrPanel();
            panel.kind = "photo";
            if (sourcePanel == null || !sourcePanel.visible) {
                setAnchorFromScreen(panel.anchorDir, 0f, 0f);
                panel.yaw = currentYaw;
                panel.pitch = currentPitch;
            } else {
                float photoX = clamp(sourcePanel.centerX - 0.42f, -0.92f, 0.92f);
                float photoY = clamp(sourcePanel.centerY, -0.86f, 0.86f);
                setAnchorFromScreen(panel.anchorDir, photoX, photoY);
                panel.yaw = currentYaw - photoX * COMFORT_HALF_FOV_X;
                panel.pitch = currentPitch + photoY * COMFORT_HALF_FOV_Y;
            }
            panel.halfWidth = 0.48f;
            panel.halfHeight = 0.30f;
            panel.scale = 1f;
            panel.depth = sourcePanel == null ? 1f : sourcePanel.depth;
            panel.items = new String[] {nativeGalleryItems[itemIndex]};
            panel.previewTitle = nativeGalleryItems[itemIndex];
            if (itemIndex < nativeGalleryThumbnails.length) {
                panel.previewBitmap = nativeGalleryThumbnails[itemIndex];
            }
            if (Build.VERSION.SDK_INT >= 29 && itemIndex < nativeGalleryUris.length && nativeGalleryUris[itemIndex] != null) {
                try {
                    Bitmap fullPreview = context.getContentResolver().loadThumbnail(nativeGalleryUris[itemIndex], new Size(1280, 860), null);
                    if (fullPreview != null) {
                        panel.previewBitmap = fullPreview;
                    }
                } catch (Exception ignored) {
                }
            }
            panel.selectedIndex = 0;
            panel.activatedIndex = 0;
            panel.textureId = createFunctionalPanelTexture(panel);
            panels[panelCount] = panel;
            panelCount += 1;
        }

        private int panelTextureForKind(String kind) {
            if ("gallery".equals(kind)) return galleryPanelTextureId;
            if ("music".equals(kind)) return musicPanelTextureId;
            if ("youtube".equals(kind)) return youtubePanelTextureId;
            if ("google".equals(kind) || "chrome".equals(kind)) return chromePanelTextureId;
            if ("spotify".equals(kind)) return spotifyPanelTextureId;
            if ("meet".equals(kind)) return meetPanelTextureId;
            if ("tiktok".equals(kind)) return tiktokPanelTextureId;
            if ("whatsapp".equals(kind)) return whatsappPanelTextureId;
            return galleryPanelTextureId;
        }

        private String[] itemsForKind(String kind) {
            if ("gallery".equals(kind)) return nativeGalleryItems;
            if ("music".equals(kind)) return nativeMusicItems;
            if ("youtube".equals(kind)) {
                return new String[] {"Inicio", "Shorts", "Pesquisa", "Inscricoes", "Historico", "Em alta", "Musica", "Jogos"};
            }
            if ("google".equals(kind) || "chrome".equals(kind)) {
                return new String[] {"Pesquisar", "Imagens", "Noticias", "Maps", "Videos", "Tradutor", "Shopping"};
            }
            if ("spotify".equals(kind)) {
                return new String[] {"Inicio", "Buscar", "Sua Biblioteca", "Playlists", "Curtidas", "Recentes", "Podcasts"};
            }
            if ("meet".equals(kind)) {
                return new String[] {"Nova reuniao", "Entrar com codigo", "Agenda", "Recentes", "Conta"};
            }
            if ("tiktok".equals(kind)) {
                return new String[] {"Para voce", "Seguindo", "Buscar", "Perfil", "Curtidos", "Compartilhar"};
            }
            if ("whatsapp".equals(kind)) {
                return new String[] {"Conversas", "Pesquisar", "Arquivadas", "Status", "Comunidades", "Configuracoes"};
            }
            if ("photo".equals(kind)) return new String[] {"Foto"};
            return new String[] {"Item 1", "Item 2", "Item 3"};
        }

        private void refreshPanelTexture(VrPanel panel) {
            if (!"photo".equals(panel.kind)) {
                panel.items = itemsForKind(panel.kind);
            }
            if ("gallery".equals(panel.kind)) {
                panel.thumbnails = nativeGalleryThumbnails;
            }
            int maxIndex = Math.max(0, panel.items.length - 1);
            panel.selectedIndex = clamp(panel.selectedIndex, 0, maxIndex);
            panel.activatedIndex = clamp(panel.activatedIndex, -1, maxIndex);
            ensureSelectedVisible(panel);
            panel.textureId = createFunctionalPanelTexture(panel);
            panel.mediaRevision = mediaRevision;
        }

        private boolean isTallPanel(String kind) {
            return false;
        }

        private void applyYoutubeAspect(VrPanel panel) {
            applyWebAspect(panel);
        }

        private void applyWebAspect(VrPanel panel) {
            if (panel == null || !isWebKind(panel.kind)) return;
            int index = webSlotIndex(panel.kind);
            String mode = index >= 0 && webModes[index] != null ? webModes[index] : "home";
            if ("video".equals(mode)) {
                panel.halfWidth = 0.58f;
                panel.halfHeight = 0.326f;
            } else {
                panel.halfWidth = "spotify".equals(panel.kind) || "whatsapp".equals(panel.kind) ? 0.38f : 0.34f;
                panel.halfHeight = 0.54f;
            }
        }

        private float panelDepth(VrPanel panel) {
            return panel == null ? 1f : clamp(panel.depth, 0.65f, 2.20f);
        }

        private float panelDisplayScale(VrPanel panel) {
            return panel == null ? 1f : panel.scale / panelDepth(panel);
        }

        private float panelDisplayHalfWidth(VrPanel panel) {
            return panel.halfWidth * panelDisplayScale(panel);
        }

        private float panelDisplayHalfHeight(VrPanel panel) {
            return panel.halfHeight * panelDisplayScale(panel);
        }

        private float[] projectAnchor(float[] anchorDir) {
            if (anchorDir == null) return null;
            float forwardDepth = dot(anchorDir, currentForward);
            if (forwardDepth <= 0.05f) {
                return null;
            }
            float centerX = dot(anchorDir, currentRight) / forwardDepth;
            float centerY = dot(anchorDir, currentUp) / forwardDepth;
            if (Math.abs(centerX) > MAX_VISIBLE_CLIP || Math.abs(centerY) > MAX_VISIBLE_CLIP) {
                return null;
            }
            handScreenUv[0] = centerX;
            handScreenUv[1] = centerY;
            return handScreenUv;
        }

        private void updatePanelPinch(boolean pinchActive, float cursorX, float cursorY) {
            if (!pinchActive) {
                activePinchPanel = -1;
                activePinchResize = false;
                return;
            }
            if (activePinchPanel < 0) {
                activePinchPanel = findPanelPinchTargetAt(cursorX, cursorY);
                if (activePinchPanel < 0) return;
                VrPanel panel = panels[activePinchPanel];
                activePinchResize = isNearPanelCorner(panel, cursorX, cursorY);
                pinchStartDistance = distance(cursorX, cursorY, panel.centerX, panel.centerY);
                pinchStartScale = panel.scale;
                pinchStartCursorX = cursorX;
                pinchStartCursorY = cursorY;
                pinchStartPanelCenterX = panel.centerX;
                pinchStartPanelCenterY = panel.centerY;
            }
            VrPanel panel = panels[activePinchPanel];
            if (panel == null) return;
            if (activePinchResize) {
                float nextDistance = Math.max(0.05f, distance(cursorX, cursorY, panel.centerX, panel.centerY));
                float ratio = pinchStartDistance <= 0.05f ? 1f : nextDistance / pinchStartDistance;
                panel.scale = clamp(pinchStartScale * ratio, 0.55f, 1.85f);
            } else {
                float targetCenterX = clamp(pinchStartPanelCenterX + (cursorX - pinchStartCursorX), -0.92f, 0.92f);
                float targetCenterY = clamp(pinchStartPanelCenterY + (cursorY - pinchStartCursorY), -0.86f, 0.86f);
                setAnchorFromScreen(panel.anchorDir, targetCenterX, targetCenterY);
                panel.yaw = currentYaw - targetCenterX * COMFORT_HALF_FOV_X;
                panel.pitch = currentPitch + targetCenterY * COMFORT_HALF_FOV_Y;
            }
        }

        private void setAnchorFromScreen(float[] anchorDir, float screenX, float screenY) {
            if (anchorDir == null || anchorDir.length < 3) return;
            anchorDir[0] = currentForward[0] + currentRight[0] * screenX + currentUp[0] * screenY;
            anchorDir[1] = currentForward[1] + currentRight[1] * screenX + currentUp[1] * screenY;
            anchorDir[2] = currentForward[2] + currentRight[2] * screenX + currentUp[2] * screenY;
            normalizeVector(anchorDir, currentForward[0], currentForward[1], currentForward[2]);
        }

        private static float dot(float[] a, float[] b) {
            return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
        }

        private static void copyVector(float[] target, float[] source) {
            if (target == null || source == null || target.length < 3 || source.length < 3) return;
            target[0] = source[0];
            target[1] = source[1];
            target[2] = source[2];
        }

        private static void normalizeVector(float[] vector, float fallbackX, float fallbackY, float fallbackZ) {
            float length = (float) Math.sqrt(vector[0] * vector[0] + vector[1] * vector[1] + vector[2] * vector[2]);
            if (length < 0.0001f) {
                vector[0] = fallbackX;
                vector[1] = fallbackY;
                vector[2] = fallbackZ;
                return;
            }
            vector[0] /= length;
            vector[1] /= length;
            vector[2] /= length;
        }

        private int findPanelPinchTargetAt(float x, float y) {
            for (int i = panelCount - 1; i >= 0; i -= 1) {
                VrPanel panel = panels[i];
                if (panel == null || !panel.visible) continue;
                if (isNearPanelCorner(panel, x, y) || isNearPanelMoveEdge(panel, x, y)) {
                    return i;
                }
            }
            return -1;
        }

        private boolean isNearPanelCorner(VrPanel panel, float x, float y) {
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            float band = 0.13f;
            boolean nearHorizontalEdge = Math.abs(Math.abs(x - panel.centerX) - halfW) <= band && y >= panel.centerY - halfH - band && y <= panel.centerY + halfH + band;
            boolean nearVerticalEdge = Math.abs(Math.abs(y - panel.centerY) - halfH) <= band && x >= panel.centerX - halfW - band && x <= panel.centerX + halfW + band;
            return nearHorizontalEdge && nearVerticalEdge;
        }

        private boolean isNearPanelMoveEdge(VrPanel panel, float x, float y) {
            float halfW = panelDisplayHalfWidth(panel);
            float halfH = panelDisplayHalfHeight(panel);
            float band = 0.105f;
            boolean insideExtended = x >= panel.centerX - halfW - band
                && x <= panel.centerX + halfW + band
                && y >= panel.centerY - halfH - band
                && y <= panel.centerY + halfH + band;
            if (!insideExtended || isNearPanelCorner(panel, x, y)) return false;
            boolean nearLeftOrRight = Math.abs(Math.abs(x - panel.centerX) - halfW) <= band && y >= panel.centerY - halfH + 0.10f && y <= panel.centerY + halfH - 0.10f;
            boolean nearTopOrBottom = Math.abs(Math.abs(y - panel.centerY) - halfH) <= band && x >= panel.centerX - halfW + 0.10f && x <= panel.centerX + halfW - 0.10f;
            return nearLeftOrRight || nearTopOrBottom;
        }

        private float distance(float ax, float ay, float bx, float by) {
            float dx = ax - bx;
            float dy = ay - by;
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private float[] mapCameraUvToScreenClip(float u, float v) {
            if (Matrix.invertM(handInverseCameraMatrix, 0, cameraCorrectedTexMatrix, 0)) {
                handCameraUv[0] = u;
                handCameraUv[1] = v;
                handCameraUv[2] = 0f;
                handCameraUv[3] = 1f;
                Matrix.multiplyMV(handScreenUv, 0, handInverseCameraMatrix, 0, handCameraUv, 0);
                float w = Math.abs(handScreenUv[3]) < 0.0001f ? 1f : handScreenUv[3];
                float screenU = clamp(handScreenUv[0] / w, 0f, 1f);
                float screenV = clamp(handScreenUv[1] / w, 0f, 1f);
                handScreenUv[0] = screenU * 2f - 1f;
                handScreenUv[1] = 1f - screenV * 2f;
            } else {
                handScreenUv[0] = u * 2f - 1f;
                handScreenUv[1] = 1f - v * 2f;
            }
            return handScreenUv;
        }

        private void drawComfortTexture(int textureId, FloatBuffer buffer, float[] sourceVertices, float offsetX, float offsetY) {
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glUseProgram(panelProgram);
            for (int i = 0; i < sourceVertices.length; i += 4) {
                dynamicVertices[i] = sourceVertices[i] + offsetX;
                dynamicVertices[i + 1] = sourceVertices[i + 1] + offsetY;
                dynamicVertices[i + 2] = sourceVertices[i + 2];
                dynamicVertices[i + 3] = sourceVertices[i + 3];
            }
            buffer.position(0);
            buffer.put(dynamicVertices, 0, sourceVertices.length);
            buffer.position(0);

            int position = GLES20.glGetAttribLocation(panelProgram, "aPosition");
            int texCoord = GLES20.glGetAttribLocation(panelProgram, "aTexCoord");
            int mvp = GLES20.glGetUniformLocation(panelProgram, "uMvp");
            int texture = GLES20.glGetUniformLocation(panelProgram, "uTexture");
            int alpha = GLES20.glGetUniformLocation(panelProgram, "uAlpha");
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, buffer);
            GLES20.glEnableVertexAttribArray(position);
            buffer.position(2);
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, buffer);
            GLES20.glEnableVertexAttribArray(texCoord);
            GLES20.glUniformMatrix4fv(mvp, 1, false, identityMvp, 0);
            GLES20.glUniform1f(alpha, 1f);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            GLES20.glUniform1i(texture, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(texCoord);
        }

        private void drawRectTexture(int textureId, float centerX, float centerY, float halfWidth, float halfHeight) {
            drawRectTexture(textureId, centerX, centerY, halfWidth, halfHeight, 1f);
        }

        private void drawRectTexture(int textureId, float centerX, float centerY, float halfWidth, float halfHeight, float alphaValue) {
            dynamicVertices[0] = centerX - halfWidth;
            dynamicVertices[1] = centerY - halfHeight;
            dynamicVertices[2] = 0f;
            dynamicVertices[3] = 1f;
            dynamicVertices[4] = centerX + halfWidth;
            dynamicVertices[5] = centerY - halfHeight;
            dynamicVertices[6] = 1f;
            dynamicVertices[7] = 1f;
            dynamicVertices[8] = centerX - halfWidth;
            dynamicVertices[9] = centerY + halfHeight;
            dynamicVertices[10] = 0f;
            dynamicVertices[11] = 0f;
            dynamicVertices[12] = centerX + halfWidth;
            dynamicVertices[13] = centerY + halfHeight;
            dynamicVertices[14] = 1f;
            dynamicVertices[15] = 0f;
            dynamicBuffer.position(0);
            dynamicBuffer.put(dynamicVertices, 0, 16);
            dynamicBuffer.position(0);

            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glUseProgram(panelProgram);
            int position = GLES20.glGetAttribLocation(panelProgram, "aPosition");
            int texCoord = GLES20.glGetAttribLocation(panelProgram, "aTexCoord");
            int mvp = GLES20.glGetUniformLocation(panelProgram, "uMvp");
            int texture = GLES20.glGetUniformLocation(panelProgram, "uTexture");
            int alpha = GLES20.glGetUniformLocation(panelProgram, "uAlpha");
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, dynamicBuffer);
            GLES20.glEnableVertexAttribArray(position);
            dynamicBuffer.position(2);
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, dynamicBuffer);
            GLES20.glEnableVertexAttribArray(texCoord);
            GLES20.glUniformMatrix4fv(mvp, 1, false, identityMvp, 0);
            GLES20.glUniform1f(alpha, clamp(alphaValue, 0f, 1f));
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            GLES20.glUniform1i(texture, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(texCoord);
        }

        private void drawSoftStereoToDisplay() {
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            GLES20.glDisable(GLES20.GL_DEPTH_TEST);
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
            int halfScreen = screenWidth / 2;
            int eyeViewportWidth = Math.max(2, Math.round(halfScreen * VRBOX_EYE_WIDTH_RATIO));
            int eyeViewportHeight = Math.max(2, Math.round(screenHeight * VRBOX_EYE_HEIGHT_RATIO));
            int eyeBottom = Math.max(0, Math.round(screenHeight * VRBOX_EYE_BOTTOM_RATIO));
            int leftX = Math.max(0, Math.round(halfScreen * VRBOX_LEFT_EYE_X_RATIO));
            int rightX = Math.max(halfScreen, halfScreen + Math.round(halfScreen * VRBOX_RIGHT_EYE_X_RATIO));
            GLES20.glViewport(leftX, eyeBottom, eyeViewportWidth, eyeViewportHeight);
            drawSoftEyeTexture(leftTarget.texture[0]);
            GLES20.glViewport(rightX, eyeBottom, eyeViewportWidth, eyeViewportHeight);
            drawSoftEyeTexture(rightTarget.texture[0]);
        }

        private void drawSoftEyeTexture(int textureId) {
            GLES20.glUseProgram(softStereoProgram);
            int position = GLES20.glGetAttribLocation(softStereoProgram, "aPosition");
            int texCoord = GLES20.glGetAttribLocation(softStereoProgram, "aTexCoord");
            int texture = GLES20.glGetUniformLocation(softStereoProgram, "uTexture");
            int barrelK1 = GLES20.glGetUniformLocation(softStereoProgram, "uBarrelK1");
            int lensScale = GLES20.glGetUniformLocation(softStereoProgram, "uLensScale");
            softStereoBuffer.position(0);
            GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 16, softStereoBuffer);
            GLES20.glEnableVertexAttribArray(position);
            softStereoBuffer.position(2);
            GLES20.glVertexAttribPointer(texCoord, 2, GLES20.GL_FLOAT, false, 16, softStereoBuffer);
            GLES20.glEnableVertexAttribArray(texCoord);
            GLES20.glUniform1f(barrelK1, SOFT_STEREO_BARREL_K1);
            GLES20.glUniform1f(lensScale, SOFT_STEREO_LENS_SCALE);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            GLES20.glUniform1i(texture, 0);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(position);
            GLES20.glDisableVertexAttribArray(texCoord);
        }

        private static class EyeRenderTarget {
            final int[] framebuffer = new int[1];
            final int[] depthRenderBuffer = new int[1];
            final int[] texture = new int[1];
            final EyeTextureDescription description = new EyeTextureDescription();
            int width;
            int height;

            void create(int targetWidth, int targetHeight) {
                destroy();
                width = targetWidth;
                height = targetHeight;
                GLES20.glGenTextures(1, IntBuffer.wrap(texture));
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D,
                    0,
                    GLES20.GL_RGB,
                    width,
                    height,
                    0,
                    GLES20.GL_RGB,
                    GLES20.GL_UNSIGNED_BYTE,
                    null);

                description.texture = texture[0];
                description.leftU = 0f;
                description.rightU = 1f;
                description.topV = 1f;
                description.bottomV = 0f;

                GLES20.glGenRenderbuffers(1, IntBuffer.wrap(depthRenderBuffer));
                GLES20.glBindRenderbuffer(GLES20.GL_RENDERBUFFER, depthRenderBuffer[0]);
                GLES20.glRenderbufferStorage(GLES20.GL_RENDERBUFFER, GLES20.GL_DEPTH_COMPONENT16, width, height);

                GLES20.glGenFramebuffers(1, IntBuffer.wrap(framebuffer));
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0]);
                GLES20.glFramebufferTexture2D(
                    GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D,
                    texture[0],
                    0);
                GLES20.glFramebufferRenderbuffer(
                    GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_DEPTH_ATTACHMENT,
                    GLES20.GL_RENDERBUFFER,
                    depthRenderBuffer[0]);
                int status = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER);
                if (status != GLES20.GL_FRAMEBUFFER_COMPLETE) {
                    throw new IllegalStateException("VR eye framebuffer incompleto: " + status);
                }
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            }

            void bind() {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, framebuffer[0]);
            }

            void destroy() {
                if (framebuffer[0] != 0) {
                    GLES20.glDeleteFramebuffers(1, IntBuffer.wrap(framebuffer));
                    framebuffer[0] = 0;
                }
                if (depthRenderBuffer[0] != 0) {
                    GLES20.glDeleteRenderbuffers(1, IntBuffer.wrap(depthRenderBuffer));
                    depthRenderBuffer[0] = 0;
                }
                if (texture[0] != 0) {
                    GLES20.glDeleteTextures(1, IntBuffer.wrap(texture));
                    texture[0] = 0;
                }
                description.texture = 0;
            }
        }

        private static class MenuHit {
            String kind;
            float centerX;
            float centerY;
            float halfWidth;
            float halfHeight;

            void set(String kind, float centerX, float centerY, float halfWidth, float halfHeight) {
                this.kind = kind;
                this.centerX = centerX;
                this.centerY = centerY;
                this.halfWidth = halfWidth;
                this.halfHeight = halfHeight;
            }

            boolean contains(float x, float y) {
                return x >= centerX - halfWidth
                    && x <= centerX + halfWidth
                    && y >= centerY - halfHeight
                    && y <= centerY + halfHeight;
            }
        }

        private static class VrPanel {
            String kind;
            int textureId;
            String[] items;
            int selectedIndex;
            int activatedIndex = -1;
            int scrollOffset;
            int mediaRevision = -1;
            final float[] anchorDir = new float[] {0f, 0f, -1f};
            float yaw;
            float pitch;
            float halfWidth;
            float halfHeight;
            float scale = 1f;
            float centerX;
            float centerY;
            float depth = 1f;
            boolean visible;
            boolean musicPlaying;
            boolean shuffle;
            boolean repeat;
            Bitmap[] thumbnails;
            Bitmap previewBitmap;
            String previewTitle;
        }

        private static FloatBuffer makeBuffer(float[] values) {
            FloatBuffer buffer = ByteBuffer.allocateDirect(values.length * 4)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer();
            buffer.put(values);
            buffer.position(0);
            return buffer;
        }

        private static int createExternalTexture() {
            int[] textures = new int[1];
            GLES20.glGenTextures(1, textures, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textures[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            return textures[0];
        }

        private static int createOpenTexture() {
            Bitmap bitmap = Bitmap.createBitmap(640, 190, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(90, 0, 0, 0));
            canvas.drawRoundRect(new RectF(28, 34, 622, 176), 36, 36, paint);
            paint.setColor(Color.argb(228, 4, 9, 16));
            RectF rect = new RectF(18, 18, 622, 154);
            canvas.drawRoundRect(rect, 34, 34, paint);
            paint.setColor(Color.argb(42, 255, 255, 255));
            canvas.drawRoundRect(new RectF(34, 30, 606, 82), 24, 24, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(rect, 34, 34, paint);
            paint.setStrokeWidth(2);
            paint.setColor(Color.argb(120, 255, 255, 255));
            canvas.drawRoundRect(new RectF(26, 26, 614, 146), 28, 28, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(56);
            paint.setColor(Color.WHITE);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            float baseline = 86f - (metrics.ascent + metrics.descent) / 2f;
            canvas.drawText("Open", 320, baseline, paint);
            return createTexture2d(bitmap);
        }

        private static int createButtonTexture(String label) {
            Bitmap bitmap = Bitmap.createBitmap(512, 220, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(80, 0, 0, 0));
            canvas.drawRoundRect(new RectF(28, 38, 498, 204), 34, 34, paint);
            paint.setColor(Color.argb(228, 4, 9, 16));
            RectF rect = new RectF(18, 22, 494, 186);
            canvas.drawRoundRect(rect, 32, 32, paint);
            paint.setColor(Color.argb(38, 255, 255, 255));
            canvas.drawRoundRect(new RectF(36, 36, 476, 92), 24, 24, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(6);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(rect, 32, 32, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(label.length() > 7 ? 42 : 50);
            paint.setColor(Color.WHITE);
            Paint.FontMetrics metrics = paint.getFontMetrics();
            float baseline = 104f - (metrics.ascent + metrics.descent) / 2f;
            canvas.drawText(label, 256, baseline, paint);
            return createTexture2d(bitmap);
        }

        private static int createSmallButtonTexture(String label) {
            Bitmap bitmap = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(86, 0, 0, 0));
            canvas.drawRoundRect(new RectF(42, 46, 294, 304), 60, 60, paint);
            paint.setColor(Color.argb(232, 5, 10, 18));
            RectF rect = new RectF(30, 28, 290, 286);
            canvas.drawRoundRect(rect, 58, 58, paint);
            paint.setColor(Color.argb(36, 255, 255, 255));
            canvas.drawRoundRect(new RectF(54, 48, 266, 126), 38, 38, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(rect, 58, 58, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setColor(Color.WHITE);
            paint.setTextSize(label.length() > 4 ? 44 : (label.length() > 2 ? 52 : 82));
            Paint.FontMetrics metrics = paint.getFontMetrics();
            float baseline = 156f - (metrics.ascent + metrics.descent) / 2f;
            canvas.drawText(label, 160, baseline, paint);
            return createTexture2d(bitmap);
        }

        private static int createPanelTexture(String title, String subtitle, String body) {
            Bitmap bitmap = Bitmap.createBitmap(1024, 680, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(228, 4, 8, 14));
            RectF panel = new RectF(22, 22, 1002, 658);
            canvas.drawRoundRect(panel, 34, 34, paint);
            paint.setColor(Color.argb(235, 8, 17, 28));
            canvas.drawRoundRect(new RectF(42, 42, 982, 160), 26, 26, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(panel, 34, 34, paint);
            paint.setStrokeWidth(3);
            paint.setColor(Color.argb(100, 30, 220, 255));
            canvas.drawLine(58, 186, 966, 186, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setFakeBoldText(true);
            paint.setTextSize(74);
            paint.setColor(Color.WHITE);
            canvas.drawText(title, 76, 112, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(34);
            paint.setColor(Color.rgb(198, 219, 232));
            canvas.drawText(subtitle, 76, 148, paint);

            paint.setTextSize(42);
            paint.setColor(Color.rgb(232, 241, 248));
            canvas.drawText(body, 76, 250, paint);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(160, 15, 28, 44));
            for (int row = 0; row < 3; row += 1) {
                for (int col = 0; col < 3; col += 1) {
                    float left = 76 + col * 296;
                    float top = 310 + row * 92;
                    RectF card = new RectF(left, top, left + 252, top + 62);
                    canvas.drawRoundRect(card, 12, 12, paint);
                }
            }

            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(38);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawText("pinca: mover  |  canto: redimensionar", 512, 610, paint);
            return createTexture2d(bitmap);
        }

        private static int createFunctionalPanelTexture(VrPanel panelState) {
            if ("photo".equals(panelState.kind)) {
                return createPhotoTexture(panelState);
            }
            Bitmap bitmap = Bitmap.createBitmap(1200, 760, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(230, 4, 8, 14));
            RectF panel = new RectF(20, 20, 1180, 740);
            canvas.drawRoundRect(panel, 34, 34, paint);
            paint.setColor(Color.argb(240, 8, 18, 30));
            canvas.drawRoundRect(new RectF(42, 42, 1158, 152), 26, 26, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(panel, 34, 34, paint);

            String title = titleForKind(panelState.kind);
            String subtitle = subtitleForKind(panelState);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setFakeBoldText(true);
            paint.setTextSize(64);
            paint.setColor(Color.WHITE);
            canvas.drawText(title, 72, 104, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(30);
            paint.setColor(Color.rgb(196, 219, 232));
            canvas.drawText(subtitle, 72, 138, paint);

            drawPanelItems(canvas, paint, panelState);
            return createTexture2d(bitmap);
        }

        private static int createPhotoTexture(VrPanel panelState) {
            Bitmap bitmap = Bitmap.createBitmap(1200, 760, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            RectF photoRect = new RectF(0, 0, 1200, 760);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(4, 8, 12));
            canvas.drawRect(photoRect, paint);
            if (panelState.previewBitmap != null && !panelState.previewBitmap.isRecycled()) {
                drawBitmapCover(canvas, panelState.previewBitmap, photoRect, paint);
            } else {
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setFakeBoldText(true);
                paint.setTextSize(62);
                paint.setColor(Color.rgb(214, 230, 240));
                canvas.drawText("Imagem indisponivel", photoRect.centerX(), photoRect.centerY(), paint);
            }
            return createTexture2d(bitmap);
        }

        private static void drawPanelItems(Canvas canvas, Paint paint, VrPanel panelState) {
            if ("photo".equals(panelState.kind)) {
                drawPhotoPreview(canvas, paint, panelState);
                return;
            }
            if ("gallery".equals(panelState.kind) || "youtube".equals(panelState.kind)) {
                drawCardGrid(canvas, paint, panelState);
                return;
            }
            String[] items = panelState.items == null ? new String[0] : panelState.items;
            paint.setTextAlign(Paint.Align.LEFT);
            paint.setTextSize(34);
            for (int row = 0; row < 5; row += 1) {
                int itemIndex = panelState.scrollOffset + row;
                RectF rowRect = new RectF(70, 190 + row * 84, 825, 258 + row * 84);
                paint.setStyle(Paint.Style.FILL);
                if (itemIndex == panelState.selectedIndex) {
                    paint.setColor(Color.argb(225, 24, 111, 132));
                } else {
                    paint.setColor(Color.argb(150, 15, 28, 44));
                }
                canvas.drawRoundRect(rowRect, 16, 16, paint);
                if (itemIndex == panelState.activatedIndex) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5);
                    paint.setColor(Color.rgb(255, 214, 88));
                    canvas.drawRoundRect(rowRect, 16, 16, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setFakeBoldText(itemIndex == panelState.selectedIndex);
                paint.setColor(Color.WHITE);
                String label = itemIndex < items.length ? items[itemIndex] : "";
                canvas.drawText(shorten(label, 32), 98, 236 + row * 84, paint);
            }
        }

        private static void drawCardGrid(Canvas canvas, Paint paint, VrPanel panelState) {
            String[] items = panelState.items == null ? new String[0] : panelState.items;
            int start = panelState.scrollOffset;
            int cardW = 238;
            int cardH = 168;
            int gapX = 28;
            int gapY = 48;
            int originX = 72;
            int originY = 196;
            if ("youtube".equals(panelState.kind)) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.rgb(255, 0, 0));
                RectF logo = new RectF(72, 174, 138, 218);
                canvas.drawRoundRect(logo, 13, 13, paint);
                paint.setColor(Color.WHITE);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(28);
                canvas.drawText(">", logo.centerX() + 3, logo.centerY() + 10, paint);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setFakeBoldText(true);
                paint.setTextSize(31);
                paint.setColor(Color.WHITE);
                canvas.drawText("Inicio", 158, 207, paint);
                paint.setFakeBoldText(false);
                paint.setTextSize(24);
                paint.setColor(Color.rgb(170, 194, 207));
                canvas.drawText("Use setas e OK como controle de TV", 270, 207, paint);
                originY = 238;
            }
            for (int i = 0; i < 6; i += 1) {
                int itemIndex = start + i;
                if (itemIndex >= items.length) break;
                int col = i % 3;
                int row = i / 3;
                int x = originX + col * (cardW + gapX);
                int y = originY + row * (cardH + gapY);
                RectF thumb = new RectF(x, y, x + cardW, y + cardH);
                paint.setStyle(Paint.Style.FILL);
                if ("youtube".equals(panelState.kind)) {
                    paint.setColor(Color.rgb(18 + (itemIndex * 19) % 48, 18 + (itemIndex * 41) % 44, 18 + (itemIndex * 67) % 52));
                    canvas.drawRoundRect(thumb, 18, 18, paint);
                    paint.setColor(Color.argb(90, 255, 255, 255));
                    canvas.drawRect(x, y + cardH - 46, x + cardW, y + cardH, paint);
                    paint.setColor(Color.rgb(225, 0, 0));
                    RectF play = new RectF(x + 82, y + 48, x + 156, y + 120);
                    canvas.drawRoundRect(play, 18, 18, paint);
                    paint.setColor(Color.WHITE);
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTextSize(38);
                    canvas.drawText(">", play.centerX() + 4, play.centerY() + 13, paint);
                } else {
                    Bitmap thumbBitmap = panelState.thumbnails != null && itemIndex < panelState.thumbnails.length
                        ? panelState.thumbnails[itemIndex]
                        : null;
                    if (thumbBitmap != null && !thumbBitmap.isRecycled()) {
                        drawBitmapCover(canvas, thumbBitmap, thumb, paint);
                    } else {
                        paint.setColor(Color.rgb(22 + (itemIndex * 37) % 80, 42 + (itemIndex * 53) % 90, 64 + (itemIndex * 71) % 100));
                        canvas.drawRoundRect(thumb, 18, 18, paint);
                        paint.setColor(Color.argb(80, 255, 255, 255));
                        canvas.drawCircle(x + cardW * 0.32f, y + cardH * 0.38f, 38, paint);
                        paint.setColor(Color.argb(100, 255, 255, 255));
                        float[] pathX = new float[] {x + 26, x + 108, x + 160, x + cardW - 20};
                        float[] pathY = new float[] {y + cardH - 26, y + 86, y + 122, y + cardH - 26};
                        android.graphics.Path path = new android.graphics.Path();
                        path.moveTo(pathX[0], pathY[0]);
                        for (int p = 1; p < pathX.length; p += 1) path.lineTo(pathX[p], pathY[p]);
                        path.close();
                        canvas.drawPath(path, paint);
                    }
                }
                if (itemIndex == panelState.selectedIndex) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(7);
                    paint.setColor(Color.rgb(255, 214, 88));
                    canvas.drawRoundRect(thumb, 18, 18, paint);
                }
                if (itemIndex == panelState.activatedIndex) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(5);
                    paint.setColor(Color.WHITE);
                    canvas.drawRoundRect(new RectF(x + 8, y + 8, x + cardW - 8, y + cardH - 8), 14, 14, paint);
                }
                paint.setStyle(Paint.Style.FILL);
                paint.setTextAlign(Paint.Align.LEFT);
                paint.setFakeBoldText(false);
                paint.setTextSize(25);
                paint.setColor(Color.WHITE);
                canvas.drawText(shorten(items[itemIndex], 18), x, y + cardH + 32, paint);
            }
        }

        private static void drawPhotoPreview(Canvas canvas, Paint paint, VrPanel panelState) {
            RectF photoRect = new RectF(70, 182, 1130, 650);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(8, 12, 18));
            canvas.drawRoundRect(photoRect, 22, 22, paint);
            if (panelState.previewBitmap != null && !panelState.previewBitmap.isRecycled()) {
                drawBitmapCover(canvas, panelState.previewBitmap, photoRect, paint);
            } else {
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(54);
                paint.setFakeBoldText(true);
                paint.setColor(Color.rgb(214, 230, 240));
                canvas.drawText("Imagem", photoRect.centerX(), photoRect.centerY() - 16, paint);
                paint.setFakeBoldText(false);
                paint.setTextSize(30);
                canvas.drawText("miniatura indisponivel", photoRect.centerX(), photoRect.centerY() + 34, paint);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(5);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(photoRect, 22, 22, paint);
        }

        private static void drawBitmapCover(Canvas canvas, Bitmap bitmap, RectF dest, Paint paint) {
            paint.setAlpha(255);
            int sourceWidth = bitmap.getWidth();
            int sourceHeight = bitmap.getHeight();
            if (sourceWidth <= 0 || sourceHeight <= 0) return;
            float sourceAspect = (float) sourceWidth / (float) sourceHeight;
            float destAspect = dest.width() / dest.height();
            Rect source;
            if (sourceAspect > destAspect) {
                int cropWidth = Math.round(sourceHeight * destAspect);
                int left = Math.max(0, (sourceWidth - cropWidth) / 2);
                source = new Rect(left, 0, Math.min(sourceWidth, left + cropWidth), sourceHeight);
            } else {
                int cropHeight = Math.round(sourceWidth / destAspect);
                int top = Math.max(0, (sourceHeight - cropHeight) / 2);
                source = new Rect(0, top, sourceWidth, Math.min(sourceHeight, top + cropHeight));
            }
            canvas.drawBitmap(bitmap, source, dest, paint);
        }

        private static String titleForKind(String kind) {
            if ("gallery".equals(kind)) return "Galeria";
            if ("music".equals(kind)) return "Musicas";
            if ("youtube".equals(kind)) return "YouTube";
            if ("google".equals(kind) || "chrome".equals(kind)) return "Chrome";
            if ("spotify".equals(kind)) return "Spotify";
            if ("meet".equals(kind)) return "Meet";
            if ("tiktok".equals(kind)) return "TikTok";
            if ("whatsapp".equals(kind)) return "WhatsApp";
            if ("photo".equals(kind)) return "Foto";
            return "Painel";
        }

        private static String subtitleForKind(VrPanel panelState) {
            if ("music".equals(panelState.kind)) {
                return panelState.musicPlaying ? "tocando item selecionado" : "pausado";
            }
            if (panelState.activatedIndex >= 0 && panelState.items != null && panelState.activatedIndex < panelState.items.length) {
                return "selecionado: " + shorten(panelState.items[panelState.activatedIndex], 34);
            }
            if ("photo".equals(panelState.kind) && panelState.previewTitle != null) {
                return shorten(panelState.previewTitle, 46);
            }
            return "setas navegam, OK seleciona, pinca move";
        }

        private static String shorten(String value, int max) {
            if (value == null) return "";
            String clean = value.replace('\n', ' ').replace('\r', ' ').trim();
            if (clean.length() <= max) return clean;
            return clean.substring(0, Math.max(0, max - 3)) + "...";
        }

        private static int createReticleTexture() {
            Bitmap bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(48, 48, 10, paint);
            return createTexture2d(bitmap);
        }

        private static int createCursorTexture(int accentColor) {
            Bitmap bitmap = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(120, 4, 8, 14));
            canvas.drawCircle(80, 80, 58, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(accentColor);
            canvas.drawCircle(80, 80, 48, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(80, 80, 9, paint);
            return createTexture2d(bitmap);
        }

        private static int createHandleTexture(boolean corner) {
            Bitmap bitmap = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(corner ? 96 : 62, 30, 220, 255));
            RectF rect = new RectF(20, 20, 108, 108);
            canvas.drawRoundRect(rect, corner ? 34 : 22, corner ? 34 : 22, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(corner ? 7 : 5);
            paint.setColor(Color.argb(210, 30, 220, 255));
            canvas.drawRoundRect(rect, corner ? 34 : 22, corner ? 34 : 22, paint);
            return createTexture2d(bitmap);
        }

        private static int createLoadingTexture(Context context, String title, String subtitle) {
            Bitmap bitmap = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.rgb(3, 7, 13));

            Bitmap arIllustration = null;
            try (InputStream stream = context.getAssets().open("vr-loading/ar-hand-universe.png")) {
                arIllustration = BitmapFactory.decodeStream(stream);
            } catch (Exception ignored) {
            }

            paint.setStyle(Paint.Style.FILL);
            for (int y = 0; y < 720; y += 4) {
                float t = y / 720f;
                int r = (int) (3 + t * 6);
                int g = (int) (7 + t * 10);
                int b = (int) (13 + t * 26);
                paint.setColor(Color.rgb(r, g, b));
                canvas.drawRect(0, y, 1280, y + 4, paint);
            }

            paint.setStyle(Paint.Style.FILL);
            for (int radius = 520; radius > 42; radius -= 34) {
                int alpha = Math.max(7, 74 - radius / 9);
                paint.setColor(Color.argb(alpha, 0, 212, 255));
                canvas.drawCircle(640, 330, radius, paint);
            }
            paint.setColor(Color.argb(74, 124, 92, 255));
            canvas.drawCircle(800, 214, 210, paint);
            paint.setColor(Color.argb(58, 255, 214, 88));
            canvas.drawCircle(482, 510, 230, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            for (int i = 0; i < 18; i += 1) {
                float t = i / 17f;
                float y = 476 + t * t * 230;
                int alpha = (int) (82 * (1f - t * 0.65f));
                paint.setColor(Color.argb(alpha, 35, 220, 255));
                canvas.drawLine(120, y, 1160, y, paint);
            }
            for (int i = -12; i <= 12; i += 1) {
                float x = 640 + i * 54;
                paint.setColor(Color.argb(44, 35, 220, 255));
                canvas.drawLine(640, 432, x, 716, paint);
            }

            if (arIllustration != null && !arIllustration.isRecycled()) {
                RectF artRect = new RectF(398, 80, 882, 438);
                drawBitmapCover(canvas, arIllustration, artRect, paint);
                arIllustration.recycle();
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(235, 9, 14, 23));
                RectF body = new RectF(430, 148, 850, 320);
                canvas.drawRoundRect(body, 50, 50, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(8);
                paint.setColor(Color.rgb(28, 221, 255));
                canvas.drawRoundRect(body, 50, 50, paint);
            }

            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(72);
            paint.setColor(Color.WHITE);
            canvas.drawText(title, 640, 500, paint);
            paint.setTextSize(48);
            paint.setColor(Color.rgb(150, 218, 255));
            String highlight = title.toLowerCase().contains("bloqueada") ? "precisa de permissao" : "esta carregando";
            canvas.drawText(highlight, 640, 558, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(31);
            paint.setColor(Color.rgb(205, 222, 235));
            canvas.drawText(subtitle, 640, 604, paint);

            RectF progressTrack = new RectF(332, 642, 948, 654);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(116, 255, 255, 255));
            canvas.drawRoundRect(progressTrack, 8, 8, paint);
            paint.setColor(Color.rgb(28, 221, 255));
            canvas.drawRoundRect(new RectF(332, 642, 792, 654), 8, 8, paint);
            paint.setColor(Color.rgb(124, 92, 255));
            canvas.drawRoundRect(new RectF(620, 642, 880, 654), 8, 8, paint);
            paint.setColor(Color.rgb(255, 214, 88));
            canvas.drawRoundRect(new RectF(850, 642, 948, 654), 8, 8, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(7);
            paint.setColor(Color.argb(120, 30, 220, 255));
            canvas.drawCircle(640, 260, 142, paint);
            paint.setStrokeWidth(3);
            paint.setColor(Color.argb(100, 255, 255, 255));
            canvas.drawCircle(640, 260, 100, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.rgb(28, 221, 255));
            canvas.drawCircle(640, 260, 32, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.argb(170, 255, 214, 88));
            canvas.drawArc(new RectF(478, 98, 802, 422), 126, 82, false, paint);
            paint.setColor(Color.argb(180, 255, 80, 108));
            canvas.drawArc(new RectF(478, 98, 802, 422), 312, 66, false, paint);

            return createTexture2d(bitmap);
        }

        private static int createStatusTexture(String title, String subtitle) {
            Bitmap bitmap = Bitmap.createBitmap(1024, 384, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            canvas.drawColor(Color.TRANSPARENT);
            paint.setColor(Color.argb(224, 4, 8, 14));
            RectF rect = new RectF(22, 34, 1002, 350);
            canvas.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(8);
            paint.setColor(Color.rgb(30, 220, 255));
            canvas.drawRoundRect(rect, 44, 44, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setFakeBoldText(true);
            paint.setTextSize(64);
            paint.setColor(Color.WHITE);
            canvas.drawText(title, 512, 158, paint);
            paint.setFakeBoldText(false);
            paint.setTextSize(38);
            paint.setColor(Color.rgb(220, 230, 238));
            canvas.drawText(subtitle, 512, 232, paint);
            return createTexture2d(bitmap);
        }

        private static int createTexture2d(Bitmap bitmap) {
            int[] textures = new int[1];
            GLES20.glGenTextures(1, textures, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bitmap, 0);
            bitmap.recycle();
            return textures[0];
        }

        private static int createProgram(String vertexShader, String fragmentShader) {
            int vertex = compileShader(GLES20.GL_VERTEX_SHADER, vertexShader);
            int fragment = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentShader);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vertex);
            GLES20.glAttachShader(program, fragment);
            GLES20.glLinkProgram(program);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                throw new IllegalStateException("GL program link failed: " + GLES20.glGetProgramInfoLog(program));
            }
            return program;
        }

        private static int compileShader(int type, String source) {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                throw new IllegalStateException("GL shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
            }
            return shader;
        }

        private static float wrapRadians(float value) {
            while (value > Math.PI) value -= (float) (Math.PI * 2.0);
            while (value < -Math.PI) value += (float) (Math.PI * 2.0);
            return value;
        }

        private static float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(max, value));
        }

        private static int clamp(int value, int min, int max) {
            return Math.max(min, Math.min(max, value));
        }

        private static final String OES_VERTEX_SHADER =
            "attribute vec4 aPosition;\n"
                + "attribute vec2 aTexCoord;\n"
                + "uniform mat4 uTexMatrix;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  gl_Position = aPosition;\n"
                + "  vTexCoord = (uTexMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;\n"
                + "}\n";

        private static final String OES_FRAGMENT_SHADER =
            "#extension GL_OES_EGL_image_external : require\n"
                + "precision mediump float;\n"
                + "uniform samplerExternalOES uTexture;\n"
                + "uniform float uAlpha;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  vec4 color = texture2D(uTexture, vTexCoord);\n"
                + "  gl_FragColor = vec4(color.rgb, color.a * uAlpha);\n"
                + "}\n";

        private static final String PANEL_VERTEX_SHADER =
            "attribute vec4 aPosition;\n"
                + "attribute vec2 aTexCoord;\n"
                + "uniform mat4 uMvp;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  gl_Position = uMvp * aPosition;\n"
                + "  vTexCoord = aTexCoord;\n"
                + "}\n";

        private static final String PANEL_FRAGMENT_SHADER =
            "precision mediump float;\n"
                + "uniform sampler2D uTexture;\n"
                + "uniform float uAlpha;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  vec4 color = texture2D(uTexture, vTexCoord);\n"
                + "  gl_FragColor = vec4(color.rgb, color.a * uAlpha);\n"
                + "}\n";

        private static final String SOFT_STEREO_VERTEX_SHADER =
            "attribute vec4 aPosition;\n"
                + "attribute vec2 aTexCoord;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  gl_Position = aPosition;\n"
                + "  vTexCoord = aTexCoord;\n"
                + "}\n";

        private static final String SOFT_STEREO_FRAGMENT_SHADER =
            "precision mediump float;\n"
                + "uniform sampler2D uTexture;\n"
                + "uniform float uBarrelK1;\n"
                + "uniform float uLensScale;\n"
                + "varying vec2 vTexCoord;\n"
                + "void main() {\n"
                + "  vec2 centered = (vTexCoord * 2.0 - 1.0) * uLensScale;\n"
                + "  float r2 = dot(centered, centered);\n"
                + "  vec2 uv = centered * (1.0 + uBarrelK1 * r2);\n"
                + "  uv = uv * 0.5 + 0.5;\n"
                + "  if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) {\n"
                + "    gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);\n"
                + "  } else {\n"
                + "    gl_FragColor = texture2D(uTexture, uv);\n"
                + "  }\n"
                + "}\n";
    }
}
