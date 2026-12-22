package org.ballanced.app;

/** Pixel dimensions within the window's safe rectangle. */
final class ControlSizes {
    int edge, bottom, toolWidth, toolHeight, turnWidth, turnHeight;
    int keyWidth, keyHeight, padding, verticalPadding, turnGap, padSize;

    // Measure from the outside of the full touch area, including its invisible padding.
    int actionInset(boolean left, boolean split) {
        int occupied = left ? padSize : 2 * turnWidth;
        if (split) occupied = left ? keyWidth + 4 * padding : Math.max(occupied, 2 * (keyWidth + padding));
        return occupied + 4 * edge;
    }

    boolean actionsFit(int width, boolean split) {
        int inset = Math.max(actionInset(true, split), actionInset(false, split));
        return inset + pauseWidth() <= width * 3 / 8;
    }

    int pauseWidth() { return toolWidth * 5 / 4; }
    int pauseHeight() { return toolHeight * 5 / 4; }

    private static int clamp(int value, float density, int min, int max) {
        return Math.max(Math.round(min * density), Math.min(Math.round(max * density), value));
    }

    void measure(int width, int height, float density, boolean split) {
        int shorter = Math.min(width, height);
        edge = Math.min(shorter / 24, clamp(shorter / 60, density, 4, 12));
        int w = width - 2 * edge, h = height - 2 * edge;
        int gap = Math.min(h / 16, 2 * edge);
        // Leave space between the two toolbars even in a narrow split window.
        toolWidth = Math.min((w - edge) / 5, clamp(Math.min(w / 15, h / 6), density, 52, 84));
        toolHeight = Math.min(h / 5, clamp(h * 3 / 20, density, 48, 64));

        int room = h - toolHeight - gap;
        // Aim for the outer quarters and limit thumb reach on wide windows.
        int column = Math.min(w * 2 / 5, clamp(Math.min(w / 4, h * 8 / 15), density, 160, 224));
        turnWidth = Math.min(column / 2, clamp(column * 2 / 5, density, 60, 92));
        int cameraHeight = clamp(h / 6, density, 48, 72);
        int margin = clamp(h / 10, density, 12, 60);
        if (!split) {
            turnHeight = Math.min(room / 2, cameraHeight);
            padSize = Math.min(room, Math.min(column, clamp(h * 2 / 5, density, 144, 200)));
            bottom = edge + Math.min(room - Math.max(padSize, 2 * turnHeight), margin);
            return;
        }

        // Reserve the gap and both camera rows before allocating the movement row.
        padding = Math.min(room / 18, clamp(shorter / 30, density, 8, 16));
        turnGap = Math.min(room / 12, clamp(shorter / 22, density, 16, 24));
        keyWidth = Math.max(0, column / 2 - padding);
        int rows = room - turnGap - 2 * padding;
        turnHeight = Math.min(rows / 3, cameraHeight);
        int target = clamp(h * 2 / 9, density, 56, 88);
        keyHeight = Math.min(target, Math.min(rows - 2 * turnHeight, (room - 2 * padding) / 2));
        // Expand both ends of the hit area without taking space from the camera gap.
        int spare = Math.min(room - 2 * (padding + keyHeight), rows - keyHeight - 2 * turnHeight);
        int extra = Math.min(padding, spare / 2);
        verticalPadding = padding + extra;
        bottom = edge + Math.min(spare - 2 * extra, Math.max(0, margin - extra));
    }
}
