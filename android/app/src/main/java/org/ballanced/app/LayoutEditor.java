package org.ballanced.app;

import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Edits the actual touch targets without forwarding gestures to the game. */
final class LayoutEditor extends Dialog {
    private final TouchLayout panel;
    private final LinearLayout bar;
    private final TextView size;
    private final GradientDrawable highlight = new GradientDrawable();
    private final Rect bounds = new Rect();
    private View selected;
    private final int touchSlop;
    private float downX, downY, centerX, centerY;
    private boolean dragging;

    LayoutEditor(BallancedActivity activity, TouchLayout panel) {
        super(activity, android.R.style.Theme_Material_NoActionBar);
        this.panel = panel;
        touchSlop = ViewConfiguration.get(activity).getScaledTouchSlop();
        bar = new LinearLayout(activity);
        FrameLayout preview = new FrameLayout(activity);
        FrameLayout page = new FrameLayout(activity) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                super.onLayout(changed, l, t, r, b);
                fitPreview(preview);
            }
        };
        page.setBackgroundColor(0xff0b192c);
        page.addView(preview);
        preview.addView(new Horizon(activity));
        preview.addView(panel);
        View glass = new View(activity);
        glass.setOnTouchListener(this::drag);
        preview.addView(glass);

        bar.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xf00b192c);
        background.setCornerRadius(dp(16));
        bar.setBackground(background);
        FrameLayout overlay = new FrameLayout(activity);
        page.addView(overlay);
        overlay.addView(bar, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        overlay.setOnApplyWindowInsetsListener(TouchLayout::applySafeArea);
        Button reset = activity.control("Reset");
        Button smaller = activity.control("−");
        Button larger = activity.control("+");
        Button done = activity.control("Done");
        size = new TextView(activity);
        size.setTextColor(0xffffc66d);
        size.setGravity(Gravity.CENTER);
        size.setMaxLines(1);
        size.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        size.setText("Drag a key");
        int unit = dp(48);
        bar.addView(reset, new LinearLayout.LayoutParams(unit * 3 / 2, unit, 1));
        bar.addView(smaller, unit, unit);
        bar.addView(size, new LinearLayout.LayoutParams(unit * 2, unit, 2));
        bar.addView(larger, unit, unit);
        bar.addView(done, new LinearLayout.LayoutParams(unit * 3 / 2, unit, 1));
        smaller.setOnClickListener(v -> resize(-.1f));
        larger.setOnClickListener(v -> resize(.1f));
        done.setOnClickListener(v -> dismiss());
        reset.setOnClickListener(v -> {
            select(null);
            panel.resetProfile();
        });
        highlight.setStroke(dp(2), 0xffffc66d);
        highlight.setCornerRadius(dp(12));
        setContentView(page);
    }

    // Keep game coordinates intact. If the toolbar covers a target, fit the whole
    // preview and its input layer together against the opposite safe edge.
    private void fitPreview(View preview) {
        int top = panel.getPaddingTop(), bottom = panel.getHeight() - panel.getPaddingBottom();
        float scale = 1;
        for (int i = 0; i < panel.getChildCount(); ++i) {
            View key = panel.getChildAt(i);
            if (key.getVisibility() != View.VISIBLE) continue;
            key.getHitRect(bounds);
            if (bounds.intersects(bar.getLeft(), bar.getTop(), bar.getRight(), bar.getBottom())) {
                scale = Math.max(0, 1f - (float) bar.getHeight() / Math.max(1, bottom - top));
                break;
            }
        }
        preview.setPivotX((panel.getPaddingLeft() + panel.getWidth() - panel.getPaddingRight()) / 2f);
        preview.setPivotY(bar.getTop() == top ? bottom : top);
        preview.setScaleX(scale);
        preview.setScaleY(scale);
    }

    private int dp(int value) {
        return Math.round(getContext().getResources().getDisplayMetrics().density * value);
    }

    private void select(View key) {
        if (selected != null) selected.setForeground(null);
        selected = key;
        if (key != null) key.setForeground(highlight);
        size.setText(key == null ? "Drag a key" : Math.round(key.getScaleX() * 100) + "%");
    }

    private void finishEdit() {
        if (panel.overlaps(selected)) {
            panel.restoreProfile();
            Toast.makeText(getContext(), "Leave space between controls", Toast.LENGTH_SHORT).show();
        } else {
            panel.save(selected);
            panel.requestLayout();
        }
        select(selected);
    }

    private void resize(float delta) {
        if (selected == null) return;
        float scale = Math.max(.7f, Math.min(1.6f, selected.getScaleX() + delta));
        if (scale == selected.getScaleX()) return;
        panel.position(selected, selected.getX() + selected.getWidth() / 2f,
                selected.getY() + selected.getHeight() / 2f, scale);
        finishEdit();
    }

    private boolean drag(View glass, MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = false;
                for (int i = 0; i < panel.getChildCount(); ++i) {
                    View key = panel.getChildAt(i);
                    if (key.getVisibility() != View.VISIBLE) continue;
                    key.getHitRect(bounds);
                    if (!bounds.contains((int)x, (int)y)) continue;
                    select(key);
                    downX = x;
                    downY = y;
                    centerX = key.getX() + key.getWidth() / 2f;
                    centerY = key.getY() + key.getHeight() / 2f;
                    return true;
                }
                // Let the user reach controls underneath the toolbar.
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bar.getLayoutParams();
                params.gravity = Gravity.CENTER_HORIZONTAL |
                        ((params.gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP ? Gravity.BOTTOM : Gravity.TOP);
                bar.setLayoutParams(params);
                select(null);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (selected == null) break;
                float dx = x - downX, dy = y - downY;
                if (!dragging && dx * dx + dy * dy <= touchSlop * touchSlop) break;
                dragging = true;
                panel.position(selected, centerX + dx, centerY + dy, selected.getScaleX());
                break;
            case MotionEvent.ACTION_UP:
                // Selecting a key must not pin its adaptive position.
                if (dragging && selected != null) finishEdit();
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                if (dragging) panel.restoreProfile();
                dragging = false;
                select(null);
                break;
        }
        return true;
    }
}
