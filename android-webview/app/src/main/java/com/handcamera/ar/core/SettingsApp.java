package com.handcamera.ar.core;

/** Adjustments worth making with the headset on. */
final class SettingsApp extends ScrollApp {
    private static final float ROW = 84f;
    private static final float HEADER = 78f;
    private final World world;

    private static final class Row {
        final String name;
        final String label;
        /** Null means a minus / value / plus stepper. */
        final String[] choices;

        Row(String name, String label, String... choices) {
            this.name = name;
            this.label = label;
            this.choices = choices.length == 0 ? null : choices;
        }
    }

    private static final Row[] ROWS = {
        new Row(Settings.TAP, "Toque no teclado", "Leve", "Médio", "Firme"),
        new Row(Settings.PINCH, "Pinça", "Leve", "Média", "Firme"),
        new Row(Settings.CAMERA, "Câmera", "Normal", "Aberta"),
        new Row(Settings.LENS_GAP, "Distância das lentes"),
        new Row(Settings.LENS_SIZE, "Tamanho da imagem"),
        new Row(Settings.DELEGATE, "Processar mãos em", "CPU", "GPU"),
        new Row(Settings.STATS, "Medições na tela", "Não", "Sim"),
    };

    SettingsApp(World world) {
        this.world = world;
    }

    @Override
    protected float contentHeight() {
        return HEADER + ROWS.length * ROW + 16f;
    }

    private float choiceWidth(Row row) {
        return row.choices.length == 3 ? 124f : 150f;
    }

    private float left(Row row) {
        float total = row.choices == null ? 3f * 92f : row.choices.length * choiceWidth(row);
        return width() - Theme.PAD - total;
    }

    @Override
    public void paint(Pen pen) {
        pen.clear(Theme.PETROL);
        pen.text("Ajustes", Theme.PAD, 52f - offset, Theme.TITLE, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        for (int i = 0; i < ROWS.length; i++) {
            Row row = ROWS[i];
            float top = HEADER + i * ROW - offset;
            if (top + ROW < 0f || top > height()) continue;
            float mid = top + ROW / 2f;
            int value = world.settings.get(row.name);
            float left = left(row);
            pen.text(Theme.fit(pen, row.label, Theme.BODY, Pen.MEDIUM, left - Theme.PAD - 12f),
                Theme.PAD, mid + 9f, Theme.BODY, Pen.MEDIUM, Pen.LEFT, Theme.FOAM);
            if (row.choices == null) {
                pen.circle(left + 34f, mid, 31f, Theme.SLATE);
                pen.line(left + 22f, mid, left + 46f, mid, 6f, Theme.FOAM);
                pen.text(value > 0 ? "+" + value : String.valueOf(value), left + 138f, mid + 10f,
                    Theme.BODY, Pen.BOLD, Pen.CENTER, Theme.FOAM);
                pen.circle(left + 242f, mid, 31f, Theme.SLATE);
                pen.line(left + 230f, mid, left + 254f, mid, 6f, Theme.FOAM);
                pen.line(left + 242f, mid - 12f, left + 242f, mid + 12f, 6f, Theme.FOAM);
                continue;
            }
            float w = choiceWidth(row);
            pen.round(left, mid - 30f, left + w * row.choices.length, mid + 30f, 30f, Theme.SLATE);
            for (int c = 0; c < row.choices.length; c++) {
                boolean on = c == value;
                if (on) pen.round(left + c * w + 3f, mid - 27f, left + (c + 1) * w - 3f, mid + 27f, 27f, Theme.FOAM);
                pen.text(row.choices[c], left + (c + 0.5f) * w, mid + 8f, Theme.SMALL, on ? Pen.BOLD : Pen.MEDIUM,
                    Pen.CENTER, on ? Theme.PETROL : Theme.FOAM);
            }
        }
        paintScrollMark(pen);
    }

    @Override
    public synchronized boolean target(float x, float y, float[] rect) {
        int i = (int) Math.floor((y + offset - HEADER) / ROW);
        if (i < 0 || i >= ROWS.length) return false;
        Row row = ROWS[i];
        float mid = HEADER + (i + 0.5f) * ROW - offset;
        float left = left(row);
        if (x < left) return false;
        if (row.choices == null) {
            float cx = x < left + 138f ? left + 34f : left + 242f;
            box(rect, cx - 34f, mid - 34f, cx + 34f, mid + 34f, 34f);
        } else {
            float w = choiceWidth(row);
            int c = Math.min(row.choices.length - 1, (int) ((x - left) / w));
            box(rect, left + c * w, mid - 30f, left + (c + 1) * w, mid + 30f, 30f);
        }
        return true;
    }

    private static void box(float[] rect, float l, float t, float r, float b, float radius) {
        rect[0] = l;
        rect[1] = t;
        rect[2] = r;
        rect[3] = b;
        rect[4] = radius;
    }

    @Override
    public synchronized void tap(float x, float y) {
        int i = (int) Math.floor((y + offset - HEADER) / ROW);
        if (i < 0 || i >= ROWS.length) return;
        Row row = ROWS[i];
        float left = left(row);
        if (x < left) return;
        if (row.choices == null) {
            world.changeSetting(row.name, world.settings.get(row.name) + (x < left + 138f ? -1 : 1));
        } else {
            world.changeSetting(row.name, Math.min(row.choices.length - 1, (int) ((x - left) / choiceWidth(row))));
        }
        invalidate();
    }
}
