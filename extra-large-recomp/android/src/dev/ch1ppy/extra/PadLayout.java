package dev.ch1ppy.extra;

// Coordinates in the pad view, after the parent has applied the safe area.
final class PadLayout {
    static final int START_INDEX = 1;
    private static final float[] DX = { -7, 9, 7, -9, 0, 0, -11, 11, 0, -12, 12, 0 };
    private static final float[] DY = { 12, 12, 12, 12, 29, 51, 40, 40, 54, 42, 42, 30 };
    final float[] px = new float[DX.length], py = new float[DY.length];
    final boolean sides;
    final int width, height, gameLeft, gameRight;
    final float unit, left, right, bottom;

    // Reserve at least one unit per side of a 4 × 3 game surface.
    static int gameScale(int w, int h) {
        return Math.max(0, Math.min(w / 6, h / 3));
    }

    PadLayout(int w, int h, boolean sides) {
        this.sides = sides;
        width = w;
        height = h;
        int gameWidth = 4 * gameScale(w, h);
        gameLeft = (w - gameWidth) / 2;
        gameRight = gameLeft + gameWidth;
        // The widest hit target extends 18 units from its column centre.
        unit = sides ? Math.min(h / 100f, gameLeft / 38f) : Math.min(h, w / 1.6f) / 100;
        left = sides ? Math.min(gameLeft / 2f, 24 * unit) : 20 * unit;
        right = w - left;
        float top = sides ? (h - 100 * unit) / 2 : 0;
        bottom = h - top - 19 * unit;
        for (int i = 0; i < DX.length; i++) {
            px[i] = (i < 2 || (i >= 4 && i < 8) ? left : right) + DX[i] * unit;
            py[i] = top + DY[i] * unit;
        }
    }

    boolean accepts(float x, float y) {
        return !sides || (x >= 0 && x < width && y >= 0 && y < height && (x < gameLeft || x >= gameRight));
    }

    float buttonX(int button, boolean movie) {
        // The two overlay modes move START into the margin during a movie.
        return movie && !sides && button == START_INDEX ? 7 * unit : px[button];
    }

    boolean hits(int button, float x, float y, boolean movie) {
        return Math.hypot(x - buttonX(button, movie), y - py[button]) <= (button == START_INDEX ? 8 : 6) * unit;
    }
}
