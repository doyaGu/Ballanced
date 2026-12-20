package org.ballanced.app;

/** Convert screen coordinates to the four independent direction keys. */
final class Directions {
    static final int RIGHT = 1, DOWN = 2, LEFT = 4, UP = 8;
    static final int SHIFT = 16;
    static final int[] SCANS = {79, 81, 80, 82, 225};
    static final int[] SECTORS = {RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT,
            LEFT, LEFT | UP, UP, UP | RIGHT};

    // Touch events run on the UI thread. CK samples the latest state once per frame.
    private int movement, tap, turn;

    synchronized void move(int direction) {
        tap = movement == 0 ? direction : 0;
        movement = direction;
    }

    synchronized void lift() {
        movement = 0; // Preserve a short tap until the first poll.
    }

    synchronized void turn(int direction) {
        turn = direction;
    }

    synchronized void reset() {
        movement = tap = turn = 0;
    }

    synchronized int poll(int previous) {
        int direction = movement != 0 ? movement : tap;
        tap = 0;
        if (turn == 0) return direction;
        // CK keeps a released arrow pressed through the current input poll.
        // Release the opposite arrow before issuing a one-frame camera shortcut.
        int opposite = turn == RIGHT ? LEFT : RIGHT;
        if ((previous & opposite) != 0) return 0;
        int shortcut = SHIFT | turn;
        turn = 0;
        return shortcut;
    }

    static int joystick(float x, float y, int previous) {
        float deadZone = previous == 0 ? .18f : .15f;
        if (x * x + y * y < deadZone * deadZone) return 0;
        double angle = Math.atan2(y, x) * 4 / Math.PI;
        int sector = (int)Math.round(angle);
        // Keep the adjacent direction within 4.5 degrees of a sector boundary.
        if (angle - sector > .4 && previous == SECTORS[(sector + 1) & 7]) return previous;
        if (sector - angle > .4 && previous == SECTORS[(sector - 1) & 7]) return previous;
        return SECTORS[sector & 7];
    }

    private static int axis(float value, int negative, int positive, int previous) {
        int key = value < 0 ? negative : positive;
        float edge = 1f / 3;
        if (previous != 0) edge += (previous & key) != 0 ? -.04f : .04f;
        return Math.abs(value) > edge ? key : 0;
    }

    static int buttons(float x, float y, int previous) {
        if (Math.abs(x) > 1 || Math.abs(y) > 1) return 0;
        return axis(x, LEFT, RIGHT, previous) | axis(y, UP, DOWN, previous);
    }
}
