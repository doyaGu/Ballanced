package org.ballanced.app;

import android.content.Context;
import android.graphics.Insets;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Apply insets to the controls independently of the game surface. */
final class TouchLayout extends FrameLayout {
    final LinearLayout tools, vertical, horizontal, turns;
    private final View pad, topView, pause, ok, skip;
    private final boolean pauseLeft;
    private final ControlSizes sizes = new ControlSizes();

    TouchLayout(Context context, View pad, View topView, View pause, View ok, View skip,
                boolean pauseLeft) {
        super(context);
        this.pad = pad;
        this.topView = topView;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        addView(pad);
        addView(topView);
        tools = row();
        this.pause = pause;
        this.ok = ok;
        this.skip = skip;
        this.pauseLeft = pauseLeft;
        addView(pause);
        addView(ok);
        addView(skip);
        turns = row();
        horizontal = row();
        vertical = row();
        vertical.setOrientation(LinearLayout.VERTICAL);
    }

    private LinearLayout row() {
        LinearLayout group = new LinearLayout(getContext());
        addView(group);
        return group;
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        Insets safe;
        if (Build.VERSION.SDK_INT >= 30) {
            safe = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.systemGestures());
        } else {
            safe = Insets.max(insets.getSystemWindowInsets(), insets.getSystemGestureInsets());
            DisplayCutout cutout = insets.getDisplayCutout();
            if (cutout != null) safe = Insets.max(safe, Insets.of(cutout.getSafeInsetLeft(),
                    cutout.getSafeInsetTop(), cutout.getSafeInsetRight(), cutout.getSafeInsetBottom()));
        }
        setPadding(safe.left, safe.top, safe.right, safe.bottom);
        return insets;
    }

    private void place(View child, int gravity, int width, int height, int margin) {
        place(child, gravity, width, height, margin, sizes.edge);
    }

    private void place(View child, int gravity, int width, int height, int margin, int inset) {
        LayoutParams params = (LayoutParams) child.getLayoutParams();
        params.gravity = gravity;
        params.width = width;
        params.height = height;
        params.leftMargin = (gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.LEFT ? inset : 0;
        params.rightMargin = (gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.RIGHT ? inset : 0;
        if ((gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP) params.topMargin = margin;
        else params.bottomMargin = margin;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int height = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
        boolean split = horizontal.getVisibility() == VISIBLE;
        ControlSizes s = sizes;
        s.measure(Math.max(0, width), Math.max(0, height), getResources().getDisplayMetrics().density, split);
        int left = Gravity.BOTTOM | Gravity.LEFT, right = Gravity.BOTTOM | Gravity.RIGHT;
        int camera = s.bottom;
        if (split) {
            int px = s.padding, py = s.verticalPadding;
            vertical.setPadding(2 * px, py, 2 * px, py);
            horizontal.setPadding(px, py, px, py);
            place(vertical, left, s.keyWidth + 4 * px, 2 * (s.keyHeight + py), s.bottom);
            place(horizontal, right, 2 * (s.keyWidth + px), s.keyHeight + 2 * py, s.bottom);
            camera += s.keyHeight + 2 * py + s.turnGap;
        } else {
            place(pad, left, s.padSize, s.padSize, s.bottom);
        }
        place(turns, right, 2 * s.turnWidth, s.turnHeight, camera);
        place(topView, right, 2 * s.turnWidth, s.turnHeight, camera + s.turnHeight);
        int primary = pauseLeft ? left : right, secondary = pauseLeft ? right : left;
        if (s.actionsFit(width, split)) {
            place(tools, Gravity.TOP | Gravity.LEFT, 2 * s.toolWidth, s.toolHeight, s.edge);
            int low = s.bottom + (split ? s.verticalPadding : 0);
            int center = split ? s.keyHeight : s.padSize / 2;
            int pauseCenter = split && !pauseLeft ? s.keyHeight / 2 : center;
            place(pause, primary, s.pauseWidth(), s.pauseHeight(),
                    low + Math.max(0, pauseCenter - s.pauseHeight() / 2), s.actionInset(pauseLeft, split));
            int inset = s.actionInset(!pauseLeft, split);
            int base = low + (split && pauseLeft ? 0 : Math.max(0, center - s.toolHeight));
            place(ok, secondary, s.toolWidth, s.toolHeight, base, inset);
            place(skip, secondary, s.toolWidth, s.toolHeight, base + s.toolHeight, inset);
        } else {
            // Narrow windows have room for just one toolbar above the controls.
            int side = Gravity.TOP | (pauseLeft ? Gravity.RIGHT : Gravity.LEFT);
            place(tools, side, 2 * s.toolWidth, s.toolHeight, s.edge);
            place(skip, side, s.toolWidth, s.toolHeight, s.edge, s.edge + 2 * s.toolWidth);
            place(ok, side, s.toolWidth, s.toolHeight, s.edge, s.edge + 3 * s.toolWidth);
            int above = pauseLeft ? s.bottom + (split ? 2 * (s.keyHeight + s.verticalPadding) : s.padSize)
                    : camera + 2 * s.turnHeight;
            place(pause, primary, s.toolWidth, s.toolHeight, above + s.edge);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
