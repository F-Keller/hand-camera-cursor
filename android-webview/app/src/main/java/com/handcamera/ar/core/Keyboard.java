package com.handcamera.ar.core;

import java.util.ArrayList;
import java.util.List;

/** Layout and state of the keyboard that floats in front of the user. Positions are 0..1 from top left. */
public final class Keyboard {
    public static final int TEXT = 0;
    public static final int SHIFT = 1;
    public static final int BACKSPACE = 2;
    public static final int SPACE = 3;
    public static final int ENTER = 4;
    public static final int PAGE = 5;
    public static final int HIDE = 6;
    /** A suggestion key: an accented form of the last letter, or a handy symbol. */
    public static final int VARIANT = 7;

    public static final int PAGE_LOWER = 0;
    public static final int PAGE_UPPER = 1;
    public static final int PAGE_SYMBOLS = 2;

    /** Half size in tan units: about 48 x 24 degrees, which still fits inside the lens. */
    public static final float HALF_WIDTH = 0.445f;
    public static final float HALF_HEIGHT = 0.2135f;
    public static final float STRIP = 0.19f;
    private static final float ROW = (1f - STRIP) / 4f;
    private static final float COLUMN = 0.1f;
    public static final int VARIANTS = 4;
    private static final float VARIANTS_LEFT = 0.52f;
    private static final float VARIANT_WIDTH = 0.095f;

    public static final class Key {
        public final int kind;
        public final String label;
        public final String text;
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;

        Key(int kind, String label, String text, float left, float top, float width, float height) {
            this.kind = kind;
            this.label = label;
            this.text = text;
            this.left = left;
            this.top = top;
            this.right = left + width;
            this.bottom = top + height;
        }

        public float centreU() {
            return (left + right) / 2f;
        }

        public float centreV() {
            return (top + bottom) / 2f;
        }
    }

    /** Receives what the user typed. */
    public interface Sink {
        void insert(String text);

        /** Swaps the last typed letter, for accents. */
        void replaceLast(String text);

        void backspace();

        void enter();

        void hideKeyboard();
    }

    private final Key[][] pages = {
        letters(false), letters(true), symbols()
    };
    private final Key hide = new Key(HIDE, "", null, 0.90f, 0f, 0.10f, STRIP);
    private Key[] variants = variantsFor("");
    private int page = PAGE_LOWER;
    private boolean capsLock;
    private String last = "";
    private int revision;

    private static final String[][] ACCENTS = {
        {"a", "á", "ã", "â", "à"},
        {"e", "é", "ê"},
        {"i", "í"},
        {"o", "ó", "õ", "ô"},
        {"u", "ú", "ü"},
        {"c", "ç"},
        {"n", "ñ"},
    };
    private static final String[] HANDY = {"?", "!", "@", ".com"};

    public int page() {
        return page;
    }

    public boolean capsLock() {
        return capsLock;
    }

    public Key[] keys() {
        return pages[page];
    }

    public Key[] keys(int page) {
        return pages[page];
    }

    public Key[] variants() {
        return variants;
    }

    public Key hideKey() {
        return hide;
    }

    /** Changes whenever the suggestion keys do. */
    public int revision() {
        return revision;
    }

    public void open() {
        page = PAGE_LOWER;
        capsLock = false;
        remember("");
    }

    /**
     * Key under a point. The keys cover the whole area, so a finger between two keys still finds
     * one, and the current key is a little sticky so the highlight does not flicker on borders.
     */
    public Key keyAt(float u, float v, Key current) {
        if (u < -0.05f || u > 1.05f || v < -0.08f || v > 1.12f) return null;
        if (current != null) {
            float padX = 0.014f;
            float padY = 0.026f;
            if (u >= current.left - padX && u <= current.right + padX
                && v >= current.top - padY && v <= current.bottom + padY && isShown(current)) {
                return current;
            }
        }
        u = Geo.clamp(u, 0.001f, 0.999f);
        v = Geo.clamp(v, 0.001f, 0.999f);
        if (contains(hide, u, v)) return hide;
        for (Key key : variants) {
            if (key != null && contains(key, u, v)) return key;
        }
        for (Key key : pages[page]) {
            if (contains(key, u, v)) return key;
        }
        return null;
    }

    private boolean isShown(Key key) {
        if (key == hide) return true;
        for (Key k : variants) if (k == key) return true;
        for (Key k : pages[page]) if (k == key) return true;
        return false;
    }

    private static boolean contains(Key key, float u, float v) {
        return u >= key.left && u < key.right && v >= key.top && v < key.bottom;
    }

    public void press(Key key, Sink sink) {
        switch (key.kind) {
            case SHIFT:
                if (page == PAGE_LOWER) {
                    page = PAGE_UPPER;
                    capsLock = false;
                } else if (!capsLock) {
                    capsLock = true;
                } else {
                    page = PAGE_LOWER;
                    capsLock = false;
                }
                revision++;
                break;
            case PAGE:
                page = page == PAGE_SYMBOLS ? PAGE_LOWER : PAGE_SYMBOLS;
                capsLock = false;
                revision++;
                break;
            case BACKSPACE:
                sink.backspace();
                remember("");
                break;
            case SPACE:
                sink.insert(" ");
                remember("");
                break;
            case ENTER:
                sink.enter();
                remember("");
                break;
            case HIDE:
                sink.hideKeyboard();
                break;
            case VARIANT:
                if (isAccentOf(key.text, last)) {
                    sink.replaceLast(key.text);
                } else {
                    sink.insert(key.text);
                }
                remember("");
                break;
            default:
                sink.insert(key.text);
                remember(key.text);
                if (page == PAGE_UPPER && !capsLock) page = PAGE_LOWER;
                break;
        }
    }

    private static boolean isAccentOf(String accented, String base) {
        for (String[] row : ACCENTS) {
            if (!row[0].equalsIgnoreCase(base)) continue;
            for (int i = 1; i < row.length; i++) if (row[i].equalsIgnoreCase(accented)) return true;
        }
        return false;
    }

    private void remember(String typed) {
        last = typed;
        variants = variantsFor(typed);
        revision++;
    }

    private static Key[] variantsFor(String typed) {
        String[] labels = HANDY;
        for (String[] row : ACCENTS) {
            if (!row[0].equalsIgnoreCase(typed)) continue;
            boolean upper = !row[0].equals(typed);
            labels = new String[row.length - 1];
            for (int i = 1; i < row.length; i++) labels[i - 1] = upper ? row[i].toUpperCase() : row[i];
        }
        Key[] keys = new Key[VARIANTS];
        for (int i = 0; i < labels.length && i < VARIANTS; i++) {
            keys[i] = new Key(VARIANT, labels[i], labels[i],
                VARIANTS_LEFT + i * VARIANT_WIDTH, 0f, VARIANT_WIDTH, STRIP);
        }
        return keys;
    }

    private static Key[] letters(boolean upper) {
        List<Key> keys = new ArrayList<>();
        row(keys, 0, 0f, "qwertyuiop", COLUMN, upper);
        row(keys, 1, 0f, "asdfghjklç", COLUMN, upper);
        keys.add(key(SHIFT, "", null, 2, 0f, 0.15f));
        row(keys, 2, 0.15f, "zxcvbnm", COLUMN, upper);
        keys.add(key(BACKSPACE, "", null, 2, 0.85f, 0.15f));
        bottomRow(keys, "?123");
        return keys.toArray(new Key[0]);
    }

    private static Key[] symbols() {
        List<Key> keys = new ArrayList<>();
        row(keys, 0, 0f, "1234567890", COLUMN, false);
        row(keys, 1, 0f, "@#$%&-+()/", COLUMN, false);
        row(keys, 2, 0f, "_=*\"':;!?", 0.094f, false);
        keys.add(key(BACKSPACE, "", null, 2, 0.846f, 0.154f));
        bottomRow(keys, "abc");
        return keys.toArray(new Key[0]);
    }

    private static void bottomRow(List<Key> keys, String pageLabel) {
        keys.add(key(PAGE, pageLabel, null, 3, 0f, 0.15f));
        keys.add(key(TEXT, ",", ",", 3, 0.15f, 0.10f));
        keys.add(key(SPACE, "espaço", " ", 3, 0.25f, 0.45f));
        keys.add(key(TEXT, ".", ".", 3, 0.70f, 0.10f));
        keys.add(key(ENTER, "", null, 3, 0.80f, 0.20f));
    }

    private static void row(List<Key> keys, int row, float left, String letters, float width, boolean upper) {
        for (int i = 0; i < letters.length(); i++) {
            String s = letters.substring(i, i + 1);
            if (upper) s = s.toUpperCase();
            keys.add(key(TEXT, s, s, row, left + i * width, width));
        }
    }

    private static Key key(int kind, String label, String text, int row, float left, float width) {
        return new Key(kind, label, text, left, STRIP + row * ROW, width, ROW);
    }
}
