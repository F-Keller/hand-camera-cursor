package com.handcamera.ar;

import android.app.Presentation;
import android.graphics.SurfaceTexture;
import android.hardware.display.VirtualDisplay;
import android.view.Surface;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.widget.FrameLayout;

import com.handcamera.ar.core.Picture;

/** A web page being shown in a window: the texture lives on the GL thread, the page on the UI one. */
final class WebSlot {
    final String kind;

    // GL thread.
    final Picture picture = new Picture();
    final SurfaceTexture texture;
    long stampNs;
    /** Size the page is being drawn at. */
    volatile int width;
    volatile int height;

    // UI thread.
    Surface surface;
    VirtualDisplay display;
    Presentation presentation;
    FrameLayout container;
    WebView web;
    View fullscreen;
    WebChromeClient.CustomViewCallback fullscreenCallback;
    String mode = "home";
    String lastUrl;
    long touchDownMs;
    boolean closed;

    WebSlot(String kind, SurfaceTexture texture, int width, int height) {
        this.kind = kind;
        this.texture = texture;
        this.width = width;
        this.height = height;
    }
}
