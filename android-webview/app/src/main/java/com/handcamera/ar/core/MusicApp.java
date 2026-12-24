package com.handcamera.ar.core;

/** Songs of the phone with a player at the bottom. */
final class MusicApp extends ScrollApp {
    private static final float ROW = 76f;
    private static final float HEADER = 74f;
    private static final float PLAYER = 176f;
    private static final String[] BUTTONS = {"shuffle", "previous", "play", "next", "repeat"};
    private final World world;
    private int shownSecond = -1;

    MusicApp(World world) {
        this.world = world;
    }

    @Override
    protected float contentHeight() {
        return HEADER + world.library().songNames.length * ROW + PLAYER;
    }

    @Override
    public synchronized void tick(float dt, boolean held) {
        super.tick(dt, held);
        int second = world.songPosition();
        if (second != shownSecond) {
            shownSecond = second;
            invalidate();
        }
    }

    @Override
    public void paint(Pen pen) {
        Library lib = world.library();
        pen.clear(Theme.PETROL);
        if (lib.songState != Library.READY || lib.songNames.length == 0) {
            boolean denied = lib.songState == Library.NO_PERMISSION;
            String title = denied ? "Sem acesso às músicas"
                : lib.songState == Library.READY ? "Nenhuma música no celular" : "Procurando suas músicas";
            String hint = denied ? "Permita músicas nas configurações do Android."
                : lib.songState == Library.READY ? "Copie arquivos de áudio para o celular." : "Isso leva alguns segundos.";
            float y = height() / 2f;
            Icons.draw(pen, "music", width() / 2f, y - 78f, 46f, Theme.MIST);
            pen.text(title, width() / 2f, y + 14f, Theme.TITLE, Pen.BOLD, Pen.CENTER, Theme.FOAM);
            pen.text(hint, width() / 2f, y + 58f, Theme.SMALL, Pen.REGULAR, Pen.CENTER, Theme.MIST);
            return;
        }
        pen.text("Músicas", Theme.PAD, 50f - offset, Theme.TITLE, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        int current = world.currentSong();
        for (int i = 0; i < lib.songNames.length; i++) {
            float top = HEADER + i * ROW - offset;
            if (top + ROW < 0f || top > height() - PLAYER) continue;
            boolean on = i == current;
            if (on) pen.round(12f, top + 3f, width() - 22f, top + ROW - 3f, 16f, Theme.SLATE);
            String time = Library.clock(lib.songSeconds[i]);
            float timeWidth = pen.textWidth(time, Theme.SMALL, Pen.REGULAR);
            float room = width() - 2f * Theme.PAD - timeWidth - 24f;
            pen.text(Theme.fit(pen, lib.songNames[i], Theme.BODY, on ? Pen.BOLD : Pen.MEDIUM, room), Theme.PAD, top + 33f,
                Theme.BODY, on ? Pen.BOLD : Pen.MEDIUM, Pen.LEFT, Theme.FOAM);
            pen.text(Theme.fit(pen, lib.songArtists[i], Theme.SMALL, Pen.REGULAR, room), Theme.PAD, top + 62f,
                Theme.SMALL, Pen.REGULAR, Pen.LEFT, Theme.MIST);
            pen.text(time, width() - Theme.PAD - 6f, top + 46f, Theme.SMALL, Pen.REGULAR, Pen.RIGHT, Theme.MIST);
        }
        paintPlayer(pen, lib, current);
    }

    private void paintPlayer(Pen pen, Library lib, int current) {
        float top = height() - PLAYER;
        pen.rect(0f, top, width(), height(), Theme.SLATE);
        String title = current >= 0 && current < lib.songNames.length ? lib.songNames[current] : "Escolha uma música";
        pen.text(Theme.fit(pen, title, Theme.BODY, Pen.BOLD, width() - 2f * Theme.PAD - 150f), Theme.PAD, top + 40f,
            Theme.BODY, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        if (current >= 0 && current < lib.songSeconds.length) {
            int total = Math.max(1, lib.songSeconds[current]);
            int now = Math.min(total, Math.max(0, shownSecond));
            pen.text(Library.clock(now) + " / " + Library.clock(total), width() - Theme.PAD, top + 40f,
                Theme.SMALL, Pen.REGULAR, Pen.RIGHT, Theme.MIST);
            float room = width() - 2f * Theme.PAD;
            pen.round(Theme.PAD, top + 58f, Theme.PAD + room, top + 65f, 3.5f, Theme.SLATE_LIGHT);
            pen.round(Theme.PAD, top + 58f, Theme.PAD + Math.max(7f, room * now / total), top + 65f, 3.5f, Theme.FOAM);
        }
        for (int b = 0; b < BUTTONS.length; b++) {
            float x = buttonX(b);
            float y = buttonY();
            boolean main = b == 2;
            boolean lit = b == 0 && world.isShuffling() || b == 4 && world.isRepeating();
            pen.circle(x, y, main ? 42f : 33f, main || lit ? Theme.FOAM : Theme.SLATE_LIGHT);
            Icons.draw(pen, main && world.isSongPlaying() ? "pause" : BUTTONS[b], x + (main && !world.isSongPlaying() ? 2f : 0f), y,
                main ? 24f : 19f, main || lit ? Theme.PETROL : Theme.FOAM);
        }
    }

    private float buttonX(int b) {
        return width() / 2f + (b - 2) * Math.min(104f, width() / 6.2f);
    }

    private float buttonY() {
        return height() - 56f;
    }

    private int buttonAt(float x, float y) {
        if (y < height() - PLAYER + 70f) return -1;
        for (int b = 0; b < BUTTONS.length; b++) if (Math.abs(x - buttonX(b)) < 50f) return b;
        return -1;
    }

    private int songAt(float y) {
        if (y > height() - PLAYER) return -1;
        int i = (int) Math.floor((y + offset - HEADER) / ROW);
        return i >= 0 && i < world.library().songNames.length ? i : -1;
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        int b = buttonAt(x, y);
        if (b >= 0) {
            float r = b == 2 ? 44f : 35f;
            rect[0] = buttonX(b) - r;
            rect[1] = buttonY() - r;
            rect[2] = buttonX(b) + r;
            rect[3] = buttonY() + r;
            rect[4] = r;
            return true;
        }
        int i = songAt(y);
        if (i < 0) return false;
        rect[0] = 12f;
        rect[1] = HEADER + i * ROW - offset + 3f;
        rect[2] = width() - 22f;
        rect[3] = Math.min(rect[1] + ROW - 6f, height() - PLAYER);
        rect[4] = 16f;
        return true;
    }

    @Override
    public synchronized void tap(float x, float y) {
        int b = buttonAt(x, y);
        if (b >= 0) {
            world.musicButton(b);
        } else {
            int i = songAt(y);
            if (i >= 0) world.chooseSong(i);
        }
        invalidate();
    }
}
