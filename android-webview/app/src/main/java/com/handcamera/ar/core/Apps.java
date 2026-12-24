package com.handcamera.ar.core;

/** Everything that can be opened from the menu, in menu order. */
public final class Apps {
    private Apps() {}

    public static final class Info {
        public final String kind;
        public final String title;
        public final int color;
        /** Null for apps drawn natively. */
        public final String url;
        public final float halfWidth;
        public final float halfHeight;

        Info(String kind, String title, int color, String url, float halfWidth, float halfHeight) {
            this.kind = kind;
            this.title = title;
            this.color = color;
            this.url = url;
            this.halfWidth = halfWidth;
            this.halfHeight = halfHeight;
        }
    }

    public static final String RECENTER = "recenter";

    private static final Info[] ALL = {
        new Info("youtube", "YouTube", 0xFFD93A2B, "https://m.youtube.com/?app=m&persist_app=1", 0.37f, 0.36f),
        new Info("google", "Google", 0xFF2F6FE0, "https://www.google.com/", 0.38f, 0.36f),
        new Info("whatsapp", "WhatsApp", 0xFF1E9E5A, "https://web.whatsapp.com/", 0.50f, 0.36f),
        new Info("spotify", "Spotify", 0xFF17803D, "https://open.spotify.com/", 0.50f, 0.36f),
        new Info("tiktok", "TikTok", 0xFF3A3F55, "https://www.tiktok.com/", 0.24f, 0.42f),
        new Info("meet", "Meet", 0xFF0D8577, "https://meet.google.com/", 0.42f, 0.34f),
        new Info("gallery", "Galeria", 0xFFC46A1B, null, 0.40f, 0.32f),
        new Info("music", "Músicas", 0xFF7A4BC2, null, 0.36f, 0.33f),
        new Info("notes", "Notas", 0xFF9A7A12, null, 0.38f, 0.28f),
        new Info("help", "Gestos", 0xFF35707F, null, 0.40f, 0.33f),
        new Info("settings", "Ajustes", 0xFF4B6670, null, 0.40f, 0.35f),
        new Info(RECENTER, "Centralizar", 0xFF35707F, null, 0f, 0f),
    };

    public static Info[] menu() {
        return ALL;
    }

    public static Info find(String kind) {
        String wanted = "chrome".equals(kind) ? "google" : kind;
        for (Info info : ALL) if (info.kind.equals(wanted)) return info;
        return null;
    }
}
