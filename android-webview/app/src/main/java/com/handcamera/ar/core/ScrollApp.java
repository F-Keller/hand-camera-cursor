package com.handcamera.ar.core;

/** App whose content is taller than its window: drag with a pinch, let go for momentum. */
abstract class ScrollApp extends NativeApp {
    protected float offset;
    private float velocity;
    private float pending;

    protected abstract float contentHeight();

    @Override
    public synchronized void scroll(float dy) {
        pending += dy;
        move(dy);
    }

    @Override
    public synchronized void tick(float dt, boolean held) {
        if (dt <= 0f) return;
        if (held) {
            velocity += Geo.follow(dt, 0.05f) * (pending / dt - velocity);
            pending = 0f;
            return;
        }
        pending = 0f;
        if (Math.abs(velocity) < 25f) {
            velocity = 0f;
            return;
        }
        move(velocity * dt);
        velocity *= (float) Math.exp(-dt / 0.42f);
    }

    private void move(float dy) {
        float limit = Math.max(0f, contentHeight() - height());
        float next = Geo.clamp(offset - dy, 0f, limit);
        if (Math.abs(next - offset) < 0.5f) return;
        offset = next;
        invalidate();
    }

    @Override
    protected void onResized() {
        offset = Geo.clamp(offset, 0f, Math.max(0f, contentHeight() - height()));
    }

    /** Slim marker on the right edge showing where the visible part is. */
    protected void paintScrollMark(Pen pen) {
        float total = contentHeight();
        if (total <= height() + 1f) return;
        float track = height() - 40f;
        float size = Math.max(44f, track * height() / total);
        float top = 20f + (track - size) * offset / (total - height());
        pen.round(width() - 14f, top, width() - 7f, top + size, 3.5f, Theme.alpha(Theme.MIST, 0.7f));
    }
}
