package org.ballanced.app;

import android.app.Dialog;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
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
    private float offsetX, offsetY;

    LayoutEditor(BallancedActivity activity, TouchLayout panel) {
        super(activity, android.R.style.Theme_Material_NoActionBar);
        this.panel = panel;
        FrameLayout page = new FrameLayout(activity);
        page.addView(new Horizon(activity));
        page.addView(panel);
        View glass = new View(activity);
        glass.setOnTouchListener(this::drag);
        page.addView(glass);

        bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xf00b192c);
        background.setCornerRadius(dp(16));
        bar.setBackground(background);
        page.addView(bar, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        bar.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) ->
                bar.setTranslationY(t == 0 ? panel.getPaddingTop() : -panel.getPaddingBottom()));
        Button reset = activity.control("Reset");
        Button smaller = activity.control("−");
        Button larger = activity.control("+");
        Button done = activity.control("Done");
        size = new TextView(activity);
        size.setTextColor(0xffffc66d);
        size.setGravity(Gravity.CENTER);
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
        }
        select(selected);
    }

    private void resize(float delta) {
        if (selected == null) return;
        float scale = Math.max(.7f, Math.min(1.6f, selected.getScaleX() + delta));
        panel.position(selected, selected.getX() + selected.getWidth() / 2f,
                selected.getY() + selected.getHeight() / 2f, scale);
        finishEdit();
    }

    private boolean drag(View glass, MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                for (int i = 0; i < panel.getChildCount(); ++i) {
                    View key = panel.getChildAt(i);
                    if (key.getVisibility() != View.VISIBLE) continue;
                    key.getHitRect(bounds);
                    if (!bounds.contains((int)x, (int)y)) continue;
                    select(key);
                    offsetX = bounds.exactCenterX() - x;
                    offsetY = bounds.exactCenterY() - y;
                    return true;
                }
                // Let the user reach controls underneath the toolbar.
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) bar.getLayoutParams();
                params.gravity = Gravity.CENTER_HORIZONTAL | (bar.getTop() == 0 ? Gravity.BOTTOM : Gravity.TOP);
                bar.setLayoutParams(params);
                select(null);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (selected != null) panel.position(selected, x + offsetX, y + offsetY, selected.getScaleX());
                break;
            case MotionEvent.ACTION_UP:
                if (selected != null) finishEdit();
                break;
            case MotionEvent.ACTION_CANCEL:
                panel.requestLayout();
                break;
        }
        return true;
    }
}
