package org.ballanced.app;

/** Convert screen coordinates to the four independent direction keys. */
final class Directions {
    static final int RIGHT = 1, DOWN = 2, LEFT = 4, UP = 8;
    static final int[] SCANS = {79, 81, 80, 82};
    private static final int[] SECTORS = {RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT,
            LEFT, LEFT | UP, UP, UP | RIGHT};

    static int joystick(float x, float y) {
        if (x * x + y * y < .04f) return 0;
        int sector = (int)Math.round(Math.atan2(y, x) * 4 / Math.PI);
        return SECTORS[sector & 7];
    }

    static int buttons(float x, float y) {
        if (Math.abs(x) > 1 || Math.abs(y) > 1) return 0;
        int horizontal = x < -1f/3 ? LEFT : x > 1f/3 ? RIGHT : 0;
        int vertical = y < -1f/3 ? UP : y > 1f/3 ? DOWN : 0;
        return horizontal | vertical;
    }
}
