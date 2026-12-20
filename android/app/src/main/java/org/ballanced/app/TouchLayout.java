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

/** Apply insets to the controls only. The engine surface stays full screen. */
final class TouchLayout extends FrameLayout {
    final LinearLayout tools, options, vertical, horizontal, turns;
    private final View pad, topView;
    private final ControlSizes sizes = new ControlSizes();

    TouchLayout(Context context, View pad, View topView) {
        super(context);
        this.pad = pad;
        this.topView = topView;
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        addView(pad);
        addView(topView);
        tools = row();
        options = row();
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
        LayoutParams params = (LayoutParams) child.getLayoutParams();
        params.gravity = gravity;
        params.width = width;
        params.height = height;
        params.leftMargin = params.rightMargin = sizes.edge;
        if ((gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP) params.topMargin = margin;
        else params.bottomMargin = margin;
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        int height = MeasureSpec.getSize(heightSpec) - getPaddingTop() - getPaddingBottom();
        boolean split = horizontal.getVisibility() == VISIBLE;
        ControlSizes s = sizes;
        s.measure(Math.max(0, width), Math.max(0, height), getResources().getDisplayMetrics().density, split);
        place(tools, Gravity.TOP | Gravity.LEFT, 2 * s.toolWidth, s.toolHeight, s.edge);
        place(options, Gravity.TOP | Gravity.RIGHT, 3 * s.toolWidth, s.toolHeight, s.edge);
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
        super.onMeasure(widthSpec, heightSpec);
    }
}
