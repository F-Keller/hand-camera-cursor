package com.handcamera.ar.core;

import java.util.ArrayList;
import java.util.List;

/** A page to write on. Also the quickest way to try the keyboard: it needs no internet. */
final class NotesApp extends NativeApp {
    private static final float LINE = 42f;
    private static final float HEADER = 78f;
    private final World world;
    private final StringBuilder text = new StringBuilder();

    NotesApp(World world, String saved) {
        this.world = world;
        text.append(saved == null ? "" : saved);
    }

    @Override
    public void paint(Pen pen) {
        pen.clear(Theme.PETROL);
        pen.text("Notas", Theme.PAD, 52f, Theme.TITLE, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        if (text.length() > 0) {
            pen.round(width() - Theme.PAD - 120f, 16f, width() - Theme.PAD, 66f, 25f, Theme.SLATE);
            pen.text("Limpar", width() - Theme.PAD - 60f, 50f, Theme.SMALL, Pen.MEDIUM, Pen.CENTER, Theme.FOAM);
        }
        if (text.length() == 0) {
            pen.text("Toque aqui e escreva no ar", Theme.PAD, HEADER + LINE * 0.8f, Theme.BODY, Pen.REGULAR, Pen.LEFT, Theme.MIST);
            caret(pen, Theme.PAD - 6f, HEADER + LINE * 0.8f);
            return;
        }
        List<String> lines = wrap(pen, width() - 2f * Theme.PAD);
        int visible = Math.max(1, (int) ((height() - HEADER - 12f) / LINE));
        int first = Math.max(0, lines.size() - visible);
        float y = HEADER + LINE * 0.8f;
        for (int i = first; i < lines.size(); i++) {
            String line = lines.get(i);
            pen.text(line, Theme.PAD, y, Theme.BODY, Pen.REGULAR, Pen.LEFT, Theme.FOAM);
            if (i == lines.size() - 1) caret(pen, Theme.PAD + pen.textWidth(line, Theme.BODY, Pen.REGULAR) + 3f, y);
            y += LINE;
        }
    }

    private static void caret(Pen pen, float x, float baseline) {
        pen.round(x, baseline - 26f, x + 4f, baseline + 7f, 2f, Theme.FOAM);
    }

    private List<String> wrap(Pen pen, float room) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.toString().split("\n", -1)) {
            String line = "";
            for (String word : paragraph.split("(?<= )")) {
                if (pen.textWidth(line + word, Theme.BODY, Pen.REGULAR) > room && !line.isEmpty()) {
                    lines.add(line);
                    line = "";
                }
                while (pen.textWidth(word, Theme.BODY, Pen.REGULAR) > room && word.length() > 1) {
                    int cut = word.length() - 1;
                    while (cut > 1 && pen.textWidth(word.substring(0, cut), Theme.BODY, Pen.REGULAR) > room) cut--;
                    lines.add(word.substring(0, cut));
                    word = word.substring(cut);
                }
                line += word;
            }
            lines.add(line);
        }
        return lines;
    }

    private boolean onClear(float x, float y) {
        return text.length() > 0 && y < 74f && x > width() - Theme.PAD - 130f;
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        if (!onClear(x, y)) return false;
        rect[0] = width() - Theme.PAD - 120f;
        rect[1] = 16f;
        rect[2] = width() - Theme.PAD;
        rect[3] = 66f;
        rect[4] = 25f;
        return true;
    }

    @Override
    public synchronized void tap(float x, float y) {
        if (onClear(x, y)) {
            text.setLength(0);
            changed();
        } else {
            world.showKeyboard("notes");
        }
    }

    @Override
    public boolean acceptsText() {
        return true;
    }

    @Override
    public synchronized void insert(String s) {
        text.append(s);
        changed();
    }

    @Override
    public synchronized void backspace() {
        if (text.length() == 0) return;
        text.setLength(text.offsetByCodePoints(text.length(), -1));
        changed();
    }

    @Override
    public synchronized String typedText() {
        int from = text.lastIndexOf("\n") + 1;
        return text.substring(from);
    }

    synchronized String all() {
        return text.toString();
    }

    private void changed() {
        invalidate();
        world.saveNotes(text.toString());
    }
}
