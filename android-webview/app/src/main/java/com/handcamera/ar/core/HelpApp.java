package com.handcamera.ar.core;

/** The gestures, one per row. Opens by itself the first time. */
final class HelpApp extends ScrollApp {
    private static final float ROW = 92f;
    private static final float HEADER = 78f;

    private static final String[][] ROWS = {
        {"pinch", "Clicar", "Junte o polegar e o indicador e solte."},
        {"scroll", "Rolar", "Segure a pinça e arraste a página."},
        {"move", "Mover a janela", "Segure a barra embaixo dela e arraste."},
        {"resize", "Mudar o tamanho", "Segure um canto da janela e arraste."},
        {"spin", "Girar as janelas", "Segure a pinça no vazio e arraste."},
        {"palm", "Abrir o menu", "Vire a palma para você e faça a pinça."},
        {"hold", "Trazer tudo de volta", "Palma para você, pinça até o anel fechar."},
        {"type", "Digitar", "Toque as teclas no ar com o indicador."},
    };

    @Override
    protected float contentHeight() {
        return HEADER + ROWS.length * ROW + 16f;
    }

    @Override
    public void paint(Pen pen) {
        pen.clear(Theme.PETROL);
        pen.text("Gestos", Theme.PAD, 52f - offset, Theme.TITLE, Pen.BOLD, Pen.LEFT, Theme.FOAM);
        for (int i = 0; i < ROWS.length; i++) {
            float top = HEADER + i * ROW - offset;
            if (top + ROW < 0f || top > height()) continue;
            float mid = top + ROW / 2f;
            picture(pen, ROWS[i][0], Theme.PAD + 44f, mid);
            pen.text(ROWS[i][1], Theme.PAD + 116f, mid - 5f, Theme.BODY, Pen.BOLD, Pen.LEFT, Theme.FOAM);
            pen.text(Theme.fit(pen, ROWS[i][2], Theme.SMALL, Pen.REGULAR, width() - Theme.PAD * 2f - 116f),
                Theme.PAD + 116f, mid + 27f, Theme.SMALL, Pen.REGULAR, Pen.LEFT, Theme.MIST);
        }
        paintScrollMark(pen);
    }

    /** Two dots are the fingertips; yellow means they touch. */
    private static void picture(Pen pen, String name, float x, float y) {
        int line = Theme.MIST;
        int pinch = Theme.SUNFLOWER;
        switch (name) {
            case "pinch":
                pen.ring(x, y, 26f, 5f, line);
                pen.circle(x, y, 12f, pinch);
                break;
            case "scroll":
                pen.line(x, y - 30f, x, y + 30f, 5f, line);
                pen.line(x, y - 30f, x - 11f, y - 18f, 5f, line);
                pen.line(x, y - 30f, x + 11f, y - 18f, 5f, line);
                pen.line(x, y + 30f, x - 11f, y + 18f, 5f, line);
                pen.line(x, y + 30f, x + 11f, y + 18f, 5f, line);
                pen.circle(x, y, 12f, pinch);
                break;
            case "move":
                pen.roundStroke(x - 34f, y - 30f, x + 34f, y + 12f, 8f, 5f, line);
                pen.line(x - 18f, y + 26f, x + 18f, y + 26f, 8f, line);
                pen.circle(x, y + 26f, 12f, pinch);
                break;
            case "resize":
                pen.roundStroke(x - 34f, y - 28f, x + 24f, y + 16f, 8f, 5f, line);
                pen.circle(x + 25f, y + 17f, 12f, pinch);
                break;
            case "spin":
                pen.roundStroke(x - 40f, y - 18f, x - 14f, y + 18f, 6f, 5f, line);
                pen.roundStroke(x + 14f, y - 18f, x + 40f, y + 18f, 6f, 5f, line);
                pen.circle(x, y, 12f, pinch);
                break;
            case "palm":
                Icons.draw(pen, "help", x, y, 34f, line);
                pen.circle(x - 28f, y - 24f, 11f, pinch);
                break;
            case "hold":
                pen.ring(x, y, 30f, 5f, line);
                Icons.draw(pen, "recenter", x, y, 24f, line);
                pen.circle(x, y, 10f, pinch);
                break;
            default:
                pen.round(x - 30f, y - 6f, x + 30f, y + 32f, 9f, Theme.SLATE_LIGHT);
                pen.line(x, y - 32f, x, y + 4f, 15f, line);
                break;
        }
    }
}
