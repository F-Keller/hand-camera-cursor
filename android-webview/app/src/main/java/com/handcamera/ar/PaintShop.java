package com.handcamera.ar;

import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLUtils;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;

import com.handcamera.ar.core.CoverPainter;
import com.handcamera.ar.core.IconSheet;
import com.handcamera.ar.core.Keyboard;
import com.handcamera.ar.core.KeyboardPainter;
import com.handcamera.ar.core.NativeApp;
import com.handcamera.ar.core.NoticePainter;
import com.handcamera.ar.core.Pen;
import com.handcamera.ar.core.Picture;
import com.handcamera.ar.core.Pictures;
import com.handcamera.ar.core.Win;
import com.handcamera.ar.core.World;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Keeps the textures of everything the app paints by itself. Painting happens on a worker, so a
 * busy screen never holds back the camera; the GL thread only uploads finished bitmaps.
 */
final class PaintShop implements Pictures {
    private interface Painting {
        void paint(Pen pen);
    }

    /** One texture and the bitmap it is filled from. The bitmap belongs to one thread at a time. */
    private static final class Sheet {
        final Picture picture = new Picture();
        Bitmap bitmap;
        /** Version last asked for. */
        long asked = Long.MIN_VALUE;
        /** On the worker, or waiting to be uploaded. */
        boolean busy;
        volatile boolean painted;
        int textureWidth;
        int textureHeight;
    }

    private final World world;
    private final WebTextures webs;
    private final HandlerThread thread = new HandlerThread("paint", Process.THREAD_PRIORITY_DISPLAY);
    private final Handler worker;
    private final CanvasPen pen = new CanvasPen();
    private final CanvasPen ruler = new CanvasPen();
    private final Map<Win, Sheet> sheets = new HashMap<>();
    private final Sheet keyboard = new Sheet();
    private final Sheet icons = new Sheet();
    private final Sheet notice = new Sheet();
    private final Sheet stats = new Sheet();
    private final Sheet caption = new Sheet();
    private final Map<String, Sheet> covers = new HashMap<>();
    private String statsText = "";
    private long statsVersion;

    PaintShop(World world, WebTextures webs) {
        this.world = world;
        this.webs = webs;
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void stop() {
        thread.quitSafely();
    }

    void setStats(String text) {
        if (text.equals(statsText)) return;
        statsText = text;
        statsVersion++;
    }

    /** Frees the textures of windows that are gone. */
    void sweep() {
        for (Iterator<Map.Entry<Win, Sheet>> it = sheets.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Win, Sheet> entry = it.next();
            Sheet sheet = entry.getValue();
            if (world.stage.windows.contains(entry.getKey()) || sheet.busy && !sheet.painted) continue;
            if (sheet.picture.texture != 0) GLES30.glDeleteTextures(1, new int[] {sheet.picture.texture}, 0);
            it.remove();
        }
    }

    @Override
    public Picture window(Win w) {
        if (w.isWeb()) return webs.picture(w.kind);
        Sheet sheet = sheets.get(w);
        if (sheet == null) {
            sheet = new Sheet();
            sheets.put(w, sheet);
        }
        NativeApp app = w.app;
        return refresh(sheet, app.version(), app.width(), app.height(), pen -> {
            synchronized (app) {
                app.paint(pen);
            }
        });
    }

    @Override
    public Picture keyboard() {
        Keyboard k = world.keyboard;
        Keyboard.Key[] keys = k.keys();
        Keyboard.Key[] variants = k.variants();
        int page = k.page();
        boolean caps = k.capsLock();
        String echo = world.echo();
        return refresh(keyboard, world.keyboardRevision(), KeyboardPainter.WIDTH, KeyboardPainter.HEIGHT,
            pen -> KeyboardPainter.paint(pen, keys, variants, k.hideKey(), page, caps, echo));
    }

    @Override
    public Picture icons() {
        return refresh(icons, 0, IconSheet.WIDTH, IconSheet.CELL, IconSheet::paint);
    }

    @Override
    public Picture notice() {
        return line(notice, world.noticeText(), world.noticeText().hashCode(), false);
    }

    @Override
    public Picture stats() {
        return line(stats, statsText, statsVersion, false);
    }

    @Override
    public Picture caption(String text) {
        return line(caption, text, text.hashCode(), true);
    }

    @Override
    public Picture cover(Win w) {
        Sheet sheet = covers.get(w.kind);
        if (sheet == null) {
            sheet = new Sheet();
            covers.put(w.kind, sheet);
        }
        String kind = w.kind;
        String title = w.title;
        return refresh(sheet, 0, CoverPainter.WIDTH, CoverPainter.HEIGHT, pen -> CoverPainter.paint(pen, kind, title));
    }

    private Picture line(Sheet sheet, String text, long version, boolean plain) {
        if (text.isEmpty()) return null;
        if (sheet.busy || version == sheet.asked) return refresh(sheet, sheet.asked, 0, 0, null);
        int width = (int) Math.ceil(NoticePainter.width(ruler, text));
        return refresh(sheet, version, width, NoticePainter.HEIGHT, pen -> {
            if (plain) {
                NoticePainter.paintPlain(pen, text, width);
            } else {
                NoticePainter.paint(pen, text, width);
            }
        });
    }

    private Picture refresh(Sheet sheet, long version, int width, int height, Painting painting) {
        if (sheet.painted) {
            upload(sheet);
            sheet.painted = false;
            sheet.busy = false;
        }
        if (version != sheet.asked && !sheet.busy) {
            sheet.asked = version;
            sheet.busy = true;
            worker.post(() -> {
                if (sheet.bitmap == null || sheet.bitmap.getWidth() != width || sheet.bitmap.getHeight() != height) {
                    sheet.bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                }
                painting.paint(pen.on(sheet.bitmap));
                sheet.painted = true;
            });
        }
        return sheet.picture;
    }

    private static void upload(Sheet sheet) {
        Bitmap bitmap = sheet.bitmap;
        Picture picture = sheet.picture;
        if (picture.texture == 0) {
            picture.texture = GlesGpu.newTexture(GLES30.GL_TEXTURE_2D);
        } else {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, picture.texture);
        }
        if (sheet.textureWidth == bitmap.getWidth() && sheet.textureHeight == bitmap.getHeight()) {
            GLUtils.texSubImage2D(GLES30.GL_TEXTURE_2D, 0, 0, 0, bitmap);
        } else {
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
            sheet.textureWidth = bitmap.getWidth();
            sheet.textureHeight = bitmap.getHeight();
        }
        picture.width = bitmap.getWidth();
        picture.height = bitmap.getHeight();
        picture.ready = true;
    }
}
