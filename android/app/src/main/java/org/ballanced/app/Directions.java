package org.ballanced.app;

/** Convert screen coordinates to the four independent direction keys. */
final class Directions {
    static final int RIGHT = 1, DOWN = 2, LEFT = 4, UP = 8;
    static final int SHIFT = 16;
    static final int[] SCANS = {79, 81, 80, 82, 225};
    static final int[] SECTORS = {RIGHT, RIGHT | DOWN, DOWN, DOWN | LEFT,
            LEFT, LEFT | UP, UP, UP | RIGHT};

    // Touch events run on the UI thread. CK samples the latest state once per frame.
    private int movement, tap, turn, held;
    private float rate, phase;

    synchronized void move(int direction, float radius) {
        if (direction != movement) {
            tap = movement == 0 ? direction : 0;
            movement = direction;
            phase = 1; // Respond immediately to the first push or a reversal.
        }
        // CK sees a key on both the press and release frames.
        rate = radius >= .6f ? 1 : Math.max(.1f, radius - .1f);
    }

    synchronized void lift() {
        movement = 0; // Preserve a short tap until the first poll.
    }

    synchronized void key(int direction, boolean down) {
        held = down ? held | direction : held & ~direction;
        if (held == 0) {
            lift();
            return;
        }
        // Opposite keys cancel only their own axis.
        int active = held;
        if ((active & (LEFT | RIGHT)) == (LEFT | RIGHT)) active &= ~(LEFT | RIGHT);
        if ((active & (UP | DOWN)) == (UP | DOWN)) active &= ~(UP | DOWN);
        move(active, 1);
    }

    synchronized void turn(int direction) {
        turn = direction;
    }

    synchronized void reset() {
        movement = tap = turn = held = 0;
    }

    synchronized int poll(int previous) {
        int direction = movement != 0 ? movement : tap;
        tap = 0;
        if (turn == 0) {
            if (movement == 0 || rate == 1) return direction;
            boolean press = phase >= 1;
            phase += rate - (press ? 1 : 0);
            return press ? direction : 0;
        }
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
        float distanceSquared = x * x + y * y;
        if (distanceSquared < deadZone * deadZone) return 0;
        double angle = Math.atan2(y, x) * 4 / Math.PI;
        int sector = (int)Math.round(angle);
        // Small thumb movements near the center produce larger angular changes.
        double edge = distanceSquared < .4f * .4f ? .3 : .4;
        if (angle - sector > edge && previous == SECTORS[(sector + 1) & 7]) return previous;
        if (sector - angle > edge && previous == SECTORS[(sector - 1) & 7]) return previous;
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
