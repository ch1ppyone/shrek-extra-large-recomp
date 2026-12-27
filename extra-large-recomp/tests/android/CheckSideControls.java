package dev.ch1ppy.extra;

// From extra-large-recomp with JDK 17. No Android SDK needed.
// tmp=$(mktemp -d)
// javac --release 8 -d "$tmp" android/src/dev/ch1ppy/extra/PadLayout.java tests/android/CheckSideControls.java
// java -ea -cp "$tmp" dev.ch1ppy.extra.CheckSideControls
public class CheckSideControls {
    private static void target(PadLayout p, float x, float y, float radius) {
        assert x - radius >= 0 && x + radius < p.width;
        assert y - radius >= 0 && y + radius < p.height;
        assert x + radius < p.gameLeft || x - radius >= p.gameRight;
        assert p.accepts(x, y);
    }

    private static void check(int w, int h) {
        PadLayout p = new PadLayout(w, h, true);
        int k = PadLayout.gameScale(w, h);
        assert k > 0 && 3 * k <= h && 4 * k == p.gameRight - p.gameLeft;
        assert p.gameLeft >= k && Math.abs(p.gameLeft - (w - p.gameRight)) <= 1;
        assert !p.accepts(-1, h/2f) && !p.accepts(w, h/2f);
        assert !p.accepts(1, -1) && !p.accepts(1, h);
        for (float y : new float[]{0, h/2f, h-1}) {
            assert p.accepts(p.gameLeft - .5f, y) && p.accepts(p.gameRight, y);
            assert !p.accepts(p.gameLeft, y) && !p.accepts(w/2f, y) && !p.accepts(p.gameRight - .5f, y);
        }
        assert p.px.length == 12;
        for (int i = 0; i < p.px.length; i++) {
            float radius = (i == PadLayout.START_INDEX ? 8 : 6) * p.unit;
            float x = p.buttonX(i, false), y = p.py[i];
            target(p, x, y, radius);
            assert p.hits(i, x + radius * .999f, y, false);
            assert !p.hits(i, x + radius * 1.001f, y, false);
            for (int j = 0; j < i; j++) {
                float other = (j == PadLayout.START_INDEX ? 8 : 6) * p.unit;
                assert Math.hypot(x - p.px[j], y - p.py[j]) > radius + other;
            }
            assert Math.hypot(x - p.left, y - p.bottom) > radius + 17 * p.unit;
            assert Math.hypot(x - p.right, y - p.bottom) > radius + 17 * p.unit;
        }
        target(p, p.buttonX(PadLayout.START_INDEX, true), p.py[PadLayout.START_INDEX], 8 * p.unit);
        for (float x : new float[]{p.left, p.right}) {
            target(p, x, p.bottom, 17 * p.unit);
            for (int end : new int[]{-127, 127}) {
                target(p, x + end * p.unit / 14, p.bottom + end * p.unit / 14, 6.2f * p.unit);
            }
        }
    }

    public static void main(String[] args) {
        // Landscape windows, then the same windows with safe insets mirrored by GameActivity.
        int[][] windows = {{2400,1080,0,0}, {2400,1080,92,24}, {2340,1080,96,0},
                {1920,1080,0,0}, {1280,720,40,0}, {1024,640,0,0}, {2048,1536,0,0},
                {2560,1600,0,60}, {2208,1840,0,0}, {1921,1081,97,21}, {720,1280,0,40}};
        for (int[] window : windows) {
            int w = window[0] - 2*window[2], h = window[1] - 2*window[3];
            check(w, h);
            int k = PadLayout.gameScale(w, h);
            System.out.printf("safe %d x %d   game %d x %d   left %d   right %d%n",
                    w, h, 4*k, 3*k, (w-4*k)/2, w-(w-4*k)/2-4*k);
        }
        int count = 0;
        for (int w = 240; w <= 4096; w += 17) {
            for (int h = 160; h <= 2400; h += 31) {
                check(w, h);
                count++;
            }
        }
        assert PadLayout.gameScale(0, 0) == 0;
        PadLayout overlay = new PadLayout(1600, 1000, false);
        assert overlay.accepts(800, 500) && overlay.hits(8, 1400, 540, false);
        assert overlay.hits(PadLayout.START_INDEX, 70, 120, true);
        System.out.println("PASS " + windows.length + " examples and " + count + " resize cases");
    }
}
