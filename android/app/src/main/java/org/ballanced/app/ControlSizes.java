package org.ballanced.app;

/** Pixel dimensions within the window's safe rectangle. */
final class ControlSizes {
    int edge, bottom, toolWidth, toolHeight, turnWidth, turnHeight;
    int keyWidth, keyHeight, padding, verticalPadding, turnGap, padSize;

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
        padding = Math.min(room / 18, clamp(shorter / 30, density, 8, 16));
        turnGap = Math.min(room / 12, clamp(shorter / 22, density, 16, 24));
        // Aim for the outer quarters and limit thumb reach on wide windows.
        int column = Math.min(w * 2 / 5, clamp(Math.min(w / 4, h * 8 / 15), density, 160, 224));
        keyWidth = Math.max(0, column / 2 - padding);
        turnWidth = Math.min(column / 2, clamp(column * 2 / 5, density, 60, 92));

        // Reserve the gap and both camera rows before allocating the movement row.
        int rows = split ? room - turnGap - 2 * padding : room;
        turnHeight = Math.min(rows / (split ? 3 : 2), clamp(h / 6, density, 48, 72));
        int target = clamp(h * 2 / 9, density, 56, 88);
        keyHeight = Math.min(target, Math.min(rows - 2 * turnHeight, (room - 2 * padding) / 2));
        padSize = Math.min(room, Math.min(column, clamp(h * 2 / 5, density, 144, 200)));
        int stack = split ? 2 * padding + Math.max(2 * keyHeight, keyHeight + turnGap + 2 * turnHeight)
                : Math.max(padSize, 2 * turnHeight);
        // Expand both ends of the hit area without taking space from the camera gap.
        int spare = room - stack;
        int extra = split ? Math.min(padding, spare / 2) : 0;
        verticalPadding = padding + extra;
        bottom = edge + Math.min(spare - 2 * extra, Math.max(0, clamp(h / 10, density, 12, 60) - extra));
    }
}
