package com.handcamera.ar;

import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES30;

import com.handcamera.ar.core.Picture;

import java.util.HashMap;
import java.util.Map;

/** Textures that receive the web pages. GL thread only. */
final class WebTextures {
    private final Map<String, WebSlot> slots = new HashMap<>();

    WebSlot open(String kind, int width, int height) {
        int id = GlesGpu.newTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES);
        SurfaceTexture texture = new SurfaceTexture(id);
        texture.setDefaultBufferSize(width, height);
        WebSlot slot = new WebSlot(kind, texture, width, height);
        slot.picture.texture = id;
        slot.picture.external = true;
        slots.put(kind, slot);
        return slot;
    }

    WebSlot get(String kind) {
        return slots.get(kind);
    }

    /** Forgets a page. The caller closes it on the UI thread and then calls {@link #release}. */
    WebSlot remove(String kind) {
        return slots.remove(kind);
    }

    static void release(WebSlot slot) {
        slot.texture.release();
        GLES30.glDeleteTextures(1, new int[] {slot.picture.texture}, 0);
    }

    Picture picture(String kind) {
        WebSlot slot = slots.get(kind);
        return slot == null ? null : slot.picture;
    }

    /** Takes the newest picture of every page. */
    void update() {
        for (WebSlot slot : slots.values()) {
            slot.texture.updateTexImage();
            if (slot.texture.getTimestamp() == slot.stampNs) continue;
            slot.stampNs = slot.texture.getTimestamp();
            slot.texture.getTransformMatrix(slot.picture.matrix);
            slot.picture.width = slot.width;
            slot.picture.height = slot.height;
            slot.picture.ready = true;
        }
    }
}
