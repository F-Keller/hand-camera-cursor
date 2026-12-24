package com.handcamera.ar;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Presentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.handcamera.ar.core.Interaction;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Runs the web pages. Each one lives on a small virtual display that draws into a texture, so it
 * keeps playing video and scrolling at full speed. UI thread only.
 *
 * <p>YOUTUBE_LIVE_WEBVIEW_VR_PANEL_VERIFIED_2026_06_11: YouTube/Shorts must resize the live WebView
 * surface. A page redrawn on a Canvas mock breaks playback and navigation.
 */
final class WebHost {
    /** Tells the interface what happens in the pages. Called on the UI thread. */
    interface Listener {
        void onField(String kind, boolean focused, String text, boolean password);

        void onMode(String kind, String mode);

        void onLoading(String kind, boolean loading);
    }

    /** 740 texture pixels then hold a page about 460 wide: text as large as on a phone. */
    private static final int PHONE_DPI = 256;
    /** For sites that only offer their computer version. */
    private static final int DESKTOP_DPI = 208;

    private final Activity activity;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<WebSlot> open = new ArrayList<>();

    WebHost(Activity activity, Listener listener) {
        this.activity = activity;
        this.listener = listener;
    }

    void open(WebSlot slot, String url) {
        if (activity.isDestroyed()) return;
        DisplayManager displays = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        slot.surface = new Surface(slot.texture);
        slot.display = displays.createVirtualDisplay("HandCameraWeb-" + slot.kind, slot.width, slot.height,
            dpi(slot.kind), slot.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        if (slot.display == null) return;
        slot.presentation = new Presentation(activity, slot.display.getDisplay());
        // Without the focus the phone's own keyboard never pops up over the headset view.
        slot.presentation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED);
        slot.container = new FrameLayout(slot.presentation.getContext());
        slot.container.setBackgroundColor(Color.BLACK);
        slot.presentation.setContentView(slot.container);
        slot.presentation.setCancelable(false);
        slot.lastUrl = url;
        addPage(slot, url);
        open.add(slot);
        try {
            slot.presentation.show();
        } catch (WindowManager.InvalidDisplayException | WindowManager.BadTokenException e) {
            Log.w("HandCameraWeb", "cannot show " + slot.kind, e);
            close(slot);
        }
    }

    private void addPage(WebSlot slot, String url) {
        slot.web = createWebAppView(slot.presentation.getContext(), slot);
        slot.container.addView(slot.web, fill());
        slot.web.requestFocus();
        slot.web.loadUrl(url);
    }

    private static FrameLayout.LayoutParams fill() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static int dpi(String kind) {
        return isDesktop(kind) ? DESKTOP_DPI : PHONE_DPI;
    }

    private static boolean isDesktop(String kind) {
        return "whatsapp".equals(kind) || "spotify".equals(kind);
    }

    /** Changes the shape of a live page: it lays out again but keeps playing. */
    void resize(WebSlot slot, int width, int height) {
        if (slot.closed || slot.display == null) return;
        slot.texture.setDefaultBufferSize(width, height);
        slot.width = width;
        slot.height = height;
        slot.display.resize(width, height, dpi(slot.kind));
    }

    /** Ends a page for good: sound off, WebView destroyed, display and surface released. */
    void close(WebSlot slot) {
        if (slot.closed) return;
        slot.closed = true;
        open.remove(slot);
        leaveFullscreen(slot, true);
        if (slot.web != null) {
            slot.web.stopLoading();
            slot.web.loadUrl("about:blank");
            slot.web.onPause();
            slot.container.removeView(slot.web);
            slot.web.destroy();
            slot.web = null;
        }
        if (slot.presentation != null) slot.presentation.dismiss();
        if (slot.display != null) slot.display.release();
        if (slot.surface != null) slot.surface.release();
    }

    void closeAll() {
        for (WebSlot slot : new ArrayList<>(open)) close(slot);
    }

    /** Leaving the app: everything goes quiet, but pages stay where they were. */
    void pause() {
        WebView any = null;
        for (WebSlot slot : open) {
            if (slot.web == null) continue;
            slot.web.evaluateJavascript(WebScripts.PAUSE_MEDIA, null);
            slot.web.onPause();
            any = slot.web;
        }
        if (any != null) any.pauseTimers();
        // Logins survive even if Android closes the app from here on.
        CookieManager.getInstance().flush();
    }

    void resume() {
        for (WebSlot slot : open) {
            if (slot.web == null) continue;
            slot.web.resumeTimers();
            slot.web.onResume();
        }
    }

    // ---- hands on the page ---------------------------------------------------------------------

    /**
     * A finger on the page. u and v are 0..1 from the top left corner. The time is the one of the
     * hand, not of the delivery, so the speed of a swipe comes out right.
     */
    void touch(WebSlot slot, int action, float u, float v, long timeNs) {
        if (slot.closed || slot.container == null) return;
        // uptimeMillis() and nanoTime() run on the same clock.
        long now = timeNs / 1_000_000L;
        int event;
        switch (action) {
            case Interaction.TOUCH_DOWN:
                slot.touchDownMs = now;
                event = MotionEvent.ACTION_DOWN;
                if (slot.web != null && slot.fullscreen == null) slot.web.requestFocus();
                break;
            case Interaction.TOUCH_MOVE:
                event = MotionEvent.ACTION_MOVE;
                break;
            case Interaction.TOUCH_UP:
                event = MotionEvent.ACTION_UP;
                break;
            default:
                event = MotionEvent.ACTION_CANCEL;
                break;
        }
        // While a page changes shape, its container has the size that the user is touching.
        int width = slot.container.getWidth() > 0 ? slot.container.getWidth() : slot.width;
        int height = slot.container.getHeight() > 0 ? slot.container.getHeight() : slot.height;
        MotionEvent e = MotionEvent.obtain(slot.touchDownMs, now, event, u * width, v * height, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        slot.container.dispatchTouchEvent(e);
        e.recycle();
    }

    void back(WebSlot slot) {
        if (slot.closed || slot.web == null) return;
        if (slot.fullscreen != null) {
            leaveFullscreen(slot, true);
        } else if (slot.web.canGoBack()) {
            slot.web.goBack();
        }
    }

    void reload(WebSlot slot) {
        if (slot.closed || slot.web == null) return;
        slot.web.reload();
    }

    // ---- typing --------------------------------------------------------------------------------

    void probe(WebSlot slot, long delayMs) {
        ui.postDelayed(() -> {
            if (slot.closed || slot.web == null) return;
            slot.web.evaluateJavascript(WebScripts.PROBE, json -> {
                try {
                    JSONObject answer = new JSONObject(json);
                    listener.onField(slot.kind, answer.getBoolean("focused"), answer.getString("text"),
                        answer.getBoolean("password"));
                } catch (JSONException ignored) {
                    // The page was navigating; the next touch asks again.
                }
            });
        }, delayMs);
    }

    void type(WebSlot slot, String text, boolean replaceLast) {
        if (slot.closed || slot.web == null) return;
        slot.web.evaluateJavascript(WebScripts.insert(text, replaceLast), done -> {
            // A field inside another site's frame is out of reach for scripts, not for keys.
            if (!"true".equals(done)) typeWithKeys(slot, text, replaceLast);
        });
    }

    private void typeWithKeys(WebSlot slot, String text, boolean replaceLast) {
        if (slot.closed || slot.web == null) return;
        if (replaceLast) key(slot, KeyEvent.KEYCODE_DEL);
        KeyEvent[] events = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray());
        if (events == null) return;
        for (KeyEvent event : events) slot.web.dispatchKeyEvent(event);
    }

    void backspace(WebSlot slot) {
        if (slot.closed || slot.web == null) return;
        slot.web.evaluateJavascript(WebScripts.BACKSPACE, done -> {
            if (!"true".equals(done)) key(slot, KeyEvent.KEYCODE_DEL);
        });
    }

    void enter(WebSlot slot) {
        key(slot, KeyEvent.KEYCODE_ENTER);
    }

    void blur(WebSlot slot) {
        if (!slot.closed && slot.web != null) slot.web.evaluateJavascript(WebScripts.BLUR, null);
    }

    private static void key(WebSlot slot, int code) {
        if (slot.closed || slot.web == null) return;
        long now = SystemClock.uptimeMillis();
        slot.web.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        slot.web.dispatchKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
    }

    // ---- pages ---------------------------------------------------------------------------------

    /** The page always believes its window has the focus, so carets and search boxes work. */
    private static final class FocusedWebView extends WebView {
        FocusedWebView(Context context) {
            super(context);
        }

        @Override
        public void onWindowFocusChanged(boolean hasWindowFocus) {
            super.onWindowFocusChanged(true);
        }

        @Override
        public boolean hasWindowFocus() {
            return true;
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            onWindowFocusChanged(true);
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView createWebAppView(Context context, WebSlot slot) {
        WebView web = new FocusedWebView(context);
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        // Computer pages without a declared width would be shrunk to 980 columns: too small to read.
        settings.setUseWideViewPort(!isDesktop(slot.kind));
        settings.setLoadWithOverviewMode(!isDesktop(slot.kind));
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportZoom(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setUserAgentString(userAgentForKind(slot.kind, WebSettings.getDefaultUserAgent(context)));
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setBackgroundColor(Color.BLACK);
        web.setVerticalScrollBarEnabled(false);
        web.setHorizontalScrollBarEnabled(false);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setFocusable(true);
        web.setFocusableInTouchMode(true);
        // A slow pinch would open the text selection handles, which nobody can grab in the headset.
        web.setLongClickable(false);
        web.setOnLongClickListener(v -> true);
        web.setHapticFeedbackEnabled(false);
        // The phone's password helper would open on the screen, over both eyes.
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, WebScripts.PICKERS, Collections.singleton("*"));
        }
        web.setWebViewClient(new Pages(slot));
        web.setWebChromeClient(new Chrome(slot));
        return web;
    }

    private final class Pages extends WebViewClient {
        private final WebSlot slot;

        Pages(WebSlot slot) {
            this.slot = slot;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return loadElsewhere(view, slot, request.getUrl().toString());
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            listener.onLoading(slot.kind, true);
            updateMode(slot, url);
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            listener.onLoading(slot.kind, false);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            listener.onLoading(slot.kind, false);
            view.evaluateJavascript(WebScripts.PICKERS, null);
            updateMode(slot, url);
        }

        /** Also called when a page such as YouTube changes its address without loading. */
        @Override
        public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
            slot.lastUrl = url;
            updateMode(slot, url);
        }

        /** Android closed the page to save memory: open it again where it was. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (slot.closed || view != slot.web) return true;
            leaveFullscreen(slot, false);
            slot.container.removeView(view);
            view.destroy();
            slot.web = null;
            ui.postDelayed(() -> {
                if (!slot.closed) addPage(slot, slot.lastUrl);
            }, 400L);
            return true;
        }
    }

    private final class Chrome extends WebChromeClient {
        private final WebSlot slot;

        Chrome(WebSlot slot) {
            this.slot = slot;
        }

        /** Protected video and music only. The camera is in use and no site gets it. */
        @Override
        public void onPermissionRequest(PermissionRequest request) {
            for (String resource : request.getResources()) {
                if (PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID.equals(resource)) {
                    request.grant(new String[] {resource});
                    return;
                }
            }
            request.deny();
        }

        /** Links that ask for a new tab open in the same window. */
        @Override
        public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, Message result) {
            if (!isUserGesture) return false;
            WebView catcher = new WebView(view.getContext());
            catcher.setWebViewClient(new WebViewClient() {
                private boolean caught;

                @Override
                public boolean shouldOverrideUrlLoading(WebView popup, WebResourceRequest request) {
                    take(popup, request.getUrl().toString());
                    return true;
                }

                @Override
                public void onPageStarted(WebView popup, String url, Bitmap favicon) {
                    if (!"about:blank".equals(url)) take(popup, url);
                }

                private void take(WebView popup, String url) {
                    if (caught) return;
                    caught = true;
                    if (!slot.closed && !loadElsewhere(view, slot, url)) view.loadUrl(url);
                    ui.post(popup::destroy);
                }
            });
            ((WebView.WebViewTransport) result.obj).setWebView(catcher);
            result.sendToTarget();
            return true;
        }

        @Override
        public void onShowCustomView(View view, CustomViewCallback callback) {
            leaveFullscreen(slot, true);
            slot.fullscreen = view;
            slot.fullscreenCallback = callback;
            slot.web.setVisibility(View.INVISIBLE);
            slot.container.addView(view, fill());
            setMode(slot, "video");
        }

        @Override
        public void onHideCustomView() {
            leaveFullscreen(slot, false);
        }
    }

    private void leaveFullscreen(WebSlot slot, boolean tellPage) {
        if (slot.fullscreen == null) return;
        slot.container.removeView(slot.fullscreen);
        slot.fullscreen = null;
        WebChromeClient.CustomViewCallback callback = slot.fullscreenCallback;
        slot.fullscreenCallback = null;
        if (tellPage && callback != null) callback.onCustomViewHidden();
        if (slot.web == null) return;
        slot.web.setVisibility(View.VISIBLE);
        if (!slot.closed) updateMode(slot, slot.web.getUrl());
    }

    private void updateMode(WebSlot slot, String url) {
        String mode = modeFor(slot.kind, url);
        if ("youtube".equals(slot.kind) && slot.web != null) {
            slot.web.evaluateJavascript(WebScripts.fillWithVideo("video".equals(mode)), null);
        }
        if (slot.fullscreen == null) setMode(slot, mode);
    }

    private void setMode(WebSlot slot, String mode) {
        if (mode.equals(slot.mode)) return;
        slot.mode = mode;
        listener.onMode(slot.kind, mode);
    }

    private static String modeFor(String kind, String url) {
        if (!"youtube".equals(kind) || url == null) return "home";
        if (url.contains("/shorts/")) return "shorts";
        return url.contains("/watch") || url.contains("/embed/") ? "video" : "home";
    }

    /** Addresses the WebView cannot open by itself (app links, short links). True when handled. */
    private static boolean loadElsewhere(WebView view, WebSlot slot, String url) {
        String normalized = normalizeWebUrlForKind(slot.kind, url);
        if (normalized == null) return true;
        if (normalized.equals(url)) return false;
        view.loadUrl(normalized);
        return true;
    }

    private static String userAgentForKind(String kind, String defaultUserAgent) {
        if (isDesktop(kind)) {
            return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/"
                + chromeVersion(defaultUserAgent) + " Safari/537.36";
        }
        return defaultUserAgent.replace("; wv", "").replace("Version/4.0 ", "");
    }

    /** The real version of the phone's WebView, so sites do not call the browser outdated. */
    private static String chromeVersion(String userAgent) {
        int from = userAgent.indexOf("Chrome/");
        if (from < 0) return "125.0.0.0";
        int to = userAgent.indexOf(' ', from);
        return userAgent.substring(from + 7, to < 0 ? userAgent.length() : to);
    }

    private static String normalizeWebUrlForKind(String kind, String url) {
        if (url == null) return null;
        String clean = url.trim();
        if (clean.isEmpty()) return null;
        String lower = clean.toLowerCase(Locale.US);
        boolean youtube = "youtube".equals(kind);
        if (lower.startsWith("http://") || lower.startsWith("https://")) {
            Uri uri = Uri.parse(clean);
            if (youtube && "youtu.be".equalsIgnoreCase(uri.getHost())) {
                String id = uri.getLastPathSegment();
                return id == null || id.isEmpty() ? "https://m.youtube.com/" : "https://m.youtube.com/watch?v=" + id;
            }
            return clean;
        }
        if (lower.startsWith("intent://")) {
            try {
                String fallback = Intent.parseUri(clean, Intent.URI_INTENT_SCHEME).getStringExtra("browser_fallback_url");
                // "Open app" buttons lead to the app store: staying on the page is better.
                if (fallback != null && fallback.toLowerCase(Locale.US).startsWith("http")
                    && !fallback.contains("//play.google.com/")) {
                    return normalizeWebUrlForKind(kind, fallback);
                }
            } catch (java.net.URISyntaxException ignored) {
                // Not a usable link.
            }
            return null;
        }
        if (youtube && (lower.startsWith("youtube:") || lower.startsWith("vnd.youtube:") || lower.startsWith("market:"))) {
            return "https://m.youtube.com/";
        }
        return null;
    }
}
