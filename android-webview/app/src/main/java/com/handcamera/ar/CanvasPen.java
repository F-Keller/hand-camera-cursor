package com.handcamera.ar;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import com.handcamera.ar.core.Pen;

/** Draws the interface on an Android bitmap. */
final class CanvasPen implements Pen {
    private static final Typeface[] FACES = {
        Typeface.create("sans-serif", Typeface.NORMAL),
        Typeface.create("sans-serif-medium", Typeface.NORMAL),
        Typeface.create("sans-serif", Typeface.BOLD),
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private Canvas canvas;

    /** Bitmap that receives the next drawing calls; null when only measuring. */
    CanvasPen on(Bitmap bitmap) {
        canvas = bitmap == null ? null : new Canvas(bitmap);
        return this;
    }

    private Paint fill(int argb) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(argb);
        return paint;
    }

    private Paint stroke(float width, int argb) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(argb);
        return paint;
    }

    @Override
    public void clear(int argb) {
        canvas.drawColor(argb, PorterDuff.Mode.SRC);
    }

    @Override
    public void rect(float left, float top, float right, float bottom, int argb) {
        canvas.drawRect(left, top, right, bottom, fill(argb));
    }

    @Override
    public void round(float left, float top, float right, float bottom, float radius, int argb) {
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, fill(argb));
    }

    @Override
    public void roundStroke(float left, float top, float right, float bottom, float radius, float width, int argb) {
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, stroke(width, argb));
    }

    @Override
    public void circle(float cx, float cy, float radius, int argb) {
        canvas.drawCircle(cx, cy, radius, fill(argb));
    }

    @Override
    public void ring(float cx, float cy, float radius, float width, int argb) {
        canvas.drawCircle(cx, cy, radius, stroke(width, argb));
    }

    @Override
    public void line(float x0, float y0, float x1, float y1, float width, int argb) {
        canvas.drawLine(x0, y0, x1, y1, stroke(width, argb));
    }

    @Override
    public void polygon(float[] points, int argb) {
        path.rewind();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i + 1 < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        canvas.drawPath(path, fill(argb));
    }

    private Paint letters(float size, int weight) {
        letters.setTypeface(FACES[weight]);
        letters.setTextSize(size);
        return letters;
    }

    @Override
    public void text(String text, float x, float baseline, float size, int weight, int align, int argb) {
        Paint p = letters(size, weight);
        p.setColor(argb);
        p.setTextAlign(align == CENTER ? Paint.Align.CENTER : align == RIGHT ? Paint.Align.RIGHT : Paint.Align.LEFT);
        canvas.drawText(text, x, baseline, p);
    }

    @Override
    public float textWidth(String text, float size, int weight) {
        return letters(size, weight).measureText(text);
    }

    @Override
    public void image(Object image, float left, float top, float right, float bottom, float radius, boolean cover) {
        Bitmap bitmap = (Bitmap) image;
        if (bitmap.isRecycled()) return;
        float sx = (right - left) / bitmap.getWidth();
        float sy = (bottom - top) / bitmap.getHeight();
        float scale = cover ? Math.max(sx, sy) : Math.min(sx, sy);
        float cx = (left + right) / 2f;
        float cy = (top + bottom) / 2f;
        float halfW = bitmap.getWidth() * scale / 2f;
        float halfH = bitmap.getHeight() * scale / 2f;
        box.set(left, top, right, bottom);
        if (!cover) box.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH);
        Matrix placed = new Matrix();
        placed.setScale(scale, scale);
        placed.postTranslate(cx - halfW, cy - halfH);
        BitmapShader shader = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setLocalMatrix(placed);
        Paint p = fill(0xFFFFFFFF);
        p.setShader(shader);
        canvas.drawRoundRect(box, radius, radius, p);
        p.setShader(null);
    }

    @Override
    public void clip(float left, float top, float right, float bottom, float radius) {
        canvas.save();
        path.rewind();
        path.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);
    }

    @Override
    public void unclip() {
        canvas.restore();
    }
}
