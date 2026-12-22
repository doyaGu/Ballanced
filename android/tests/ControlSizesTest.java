package org.ballanced.app;

public final class ControlSizesTest {
    private static void check(ControlSizes s, int w, int h, float density, boolean split) {
        s.measure(w, h, density, split);
        int width = w - 2 * s.edge;
        int height = h - s.edge - s.toolHeight - s.bottom;
        if (5 * s.toolWidth >= width || s.toolHeight <= 0 || s.turnHeight <= 0)
            throw new AssertionError("toolbar " + w + "x" + h);
        int left = s.padSize, right = 2 * s.turnWidth;
        int leftHeight = s.padSize, rightHeight = 2 * s.turnHeight;
        if (split) {
            left = s.keyWidth + 4 * s.padding;
            right = Math.max(right, 2 * (s.keyWidth + s.padding));
            leftHeight = 2 * (s.keyHeight + s.verticalPadding);
            rightHeight += s.turnGap + s.keyHeight + 2 * s.verticalPadding;
            if (s.bottom < s.edge || s.verticalPadding < s.padding || s.verticalPadding > 2 * s.padding)
                throw new AssertionError("touch padding " + w + "x" + h);
            if (s.turnGap <= 0 || s.keyHeight <= 0 || s.keyWidth <= 0)
                throw new AssertionError("movement " + w + "x" + h);
        }
        if (left + right >= width || Math.max(leftHeight, rightHeight) >= height)
            throw new AssertionError("overlap " + w + "x" + h);
        if (s.actionsFit(w, split)) {
            if (s.actionInset(true, split) <= left + s.edge || s.actionInset(false, split) <= right + s.edge)
                throw new AssertionError("action inside a movement or camera target");
            for (boolean side : new boolean[]{true, false}) {
                if (s.actionInset(side, split) + s.pauseWidth() > w * 3 / 8)
                    throw new AssertionError("action covers the center");
            }
            if (s.pauseWidth() <= s.toolWidth || s.pauseHeight() <= s.toolHeight)
                throw new AssertionError("small pause target");
        } else if (Math.max(leftHeight, rightHeight) + s.edge > height) {
            throw new AssertionError("no room for pause above controls");
        }
    }

    public static void main(String[] args) {
        ControlSizes s = new ControlSizes();
        for (boolean split : new boolean[]{true, false}) {
            s.measure(2132, 930, 2.625f, split);
            if (!s.actionsFit(2132, split)) throw new AssertionError("phone thumb reach");
            s.measure(320, 240, 1, split);
            if (s.actionsFit(320, split)) throw new AssertionError("narrow window");
        }
        for (float density : new float[]{1, 1.5f, 2.625f, 3.5f}) {
            // Sweep safe widths across both action placements, including odd pixels
            // left after subtracting a cutout and gesture insets.
            for (boolean split : new boolean[]{true, false}) {
                int h = Math.round(250 * density);
                boolean inline = false;
                for (int w = Math.round(300 * density); w <= Math.round(930 * density); ++w) {
                    check(s, w, h, density, split);
                    inline |= s.actionsFit(w, split);
                }
                if (!inline) throw new AssertionError("actions never returned to the sides");
            }
            for (int w : new int[]{280, 360, 540, 720, 900, 1280}) {
                for (int h : new int[]{200, 240, 320, 360, 460, 800}) {
                    check(s, Math.round(w * density), Math.round(h * density), density, true);
                    check(s, Math.round(w * density), Math.round(h * density), density, false);
                }
            }
        }
        s.measure(1440, 960, 2, true);
        if (s.verticalPadding != 2 * s.padding || s.turnGap < 32)
            throw new AssertionError("unused thumb space or reduced camera gap");
        int wide = s.keyWidth, tall = s.turnHeight, tool = s.toolHeight;
        s.measure(840, 520, 2, true);
        if (s.keyWidth >= wide || s.turnHeight >= tall || s.toolHeight >= tool)
            throw new AssertionError("controls did not shrink with the safe area");
        s.measure(1440, 960, 2, false);
        int pad = s.padSize;
        s.measure(840, 520, 2, false);
        if (s.padSize >= pad) throw new AssertionError("pad did not shrink with the safe area");
        s.measure(840, 400, 2, true);
        if (s.verticalPadding != s.padding || s.bottom != s.edge)
            throw new AssertionError("expanded hit areas without spare height");
        s.measure(1800, 860, 2, true);
        int key = s.keyWidth, turn = s.turnWidth, toolbar = s.toolWidth;
        s.measure(960, 860, 2, true);
        if (s.keyWidth >= key || s.turnWidth >= turn || s.toolWidth >= toolbar)
            throw new AssertionError("controls did not adapt to a narrower aspect ratio");
        s.measure(1800, 860, 2, true);
        if (s.keyWidth != key || s.turnWidth != turn || s.toolWidth != toolbar)
            throw new AssertionError("resize did not restore the original layout");
        System.out.println("ControlSizes: safe area, resize and separation passed");
    }
}
