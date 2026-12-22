package org.ballanced.app;

import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** Apply insets to the controls independently of the game surface. */
final class TouchLayout extends FrameLayout {
    final LinearLayout vertical, horizontal;
    final Button topView, pause, ok, skip, turnLeft, turnRight, toggle, name;
    final ControlPad pad;
    private final boolean pauseLeft;
    private final ControlSizes sizes = new ControlSizes();
    private final SharedPreferences settings;
    private final Rect bounds = new Rect(), other = new Rect();
    private String profile;

    TouchLayout(BallancedActivity activity, ControlPad pad, SharedPreferences settings) {
        super(activity);
        this.settings = settings;
        pauseLeft = settings.getBoolean("pauseLeft", false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        this.pad = add("pad", pad);
        topView = add("top", activity.control("Hold for top view"));
        pause = add("pause", activity.control("Pause"));
        ok = add("ok", activity.control("OK"));
        skip = add("skip", activity.control("Skip"));
        turnLeft = add("turnL", activity.control("Turn L"));
        turnRight = add("turnR", activity.control("Turn R"));
        toggle = add("layout", activity.control(""));
        name = add("name", activity.control("Name"));
        horizontal = add("horizontal", new LinearLayout(activity));
        vertical = add("vertical", new LinearLayout(activity));
        vertical.setOrientation(LinearLayout.VERTICAL);
    }

    private <T extends View> T add(String key, T view) {
        view.setTag(key);
        addView(view);
        return view;
    }

    void selectProfile(int layout) {
        profile = "touch." + layout + (pauseLeft ? ".left." : ".right.");
        requestLayout();
    }

    private int safeWidth() { return getWidth() - getPaddingLeft() - getPaddingRight(); }
    private int safeHeight() { return getHeight() - getPaddingTop() - getPaddingBottom(); }

    // Android maps pointer coordinates through the inverse view transform, including
    // the padding and the sliding boundary inside each direction pair.
    void position(View key, float x, float y, float scale) {
        float w = key.getWidth(), h = key.getHeight();
        if (w == 0 || h == 0 || safeWidth() <= 0 || safeHeight() <= 0) return;
        scale = Math.min(scale, Math.min(safeWidth() / w, safeHeight() / h));
        float dx = w * scale / 2, dy = h * scale / 2;
        x = Math.max(getPaddingLeft() + dx, Math.min(x, getWidth() - getPaddingRight() - dx));
        y = Math.max(getPaddingTop() + dy, Math.min(y, getHeight() - getPaddingBottom() - dy));
        key.setScaleX(scale);
        key.setScaleY(scale);
        key.setX(x - w / 2);
        key.setY(y - h / 2);
    }

    boolean overlaps(View key) {
        key.getHitRect(bounds);
        for (int i = 0; i < getChildCount(); ++i) {
            View child = getChildAt(i);
            if (child == key || child.getVisibility() != VISIBLE) continue;
            child.getHitRect(other);
            if (Rect.intersects(bounds, other)) return true;
        }
        return false;
    }

    void save(View key) {
        if (safeWidth() <= 0 || safeHeight() <= 0) return;
        String prefix = profile + key.getTag();
        settings.edit()
                .putFloat(prefix + ".x", (key.getX() + key.getWidth() / 2f - getPaddingLeft()) / safeWidth())
                .putFloat(prefix + ".y", (key.getY() + key.getHeight() / 2f - getPaddingTop()) / safeHeight())
                .putFloat(prefix + ".scale", key.getScaleX()).apply();
    }

    void resetProfile() {
        SharedPreferences.Editor edit = settings.edit();
        for (String key : settings.getAll().keySet())
            if (key.startsWith(profile)) edit.remove(key);
        edit.apply();
        requestLayout();
    }

    private static void resetPosition(View key) {
        key.setScaleX(1);
        key.setScaleY(1);
        key.setTranslationX(0);
        key.setTranslationY(0);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        restoreProfile();
    }

    void restoreProfile() {
        for (int i = 0; i < getChildCount(); ++i) {
            View key = getChildAt(i);
            if (key.getVisibility() != VISIBLE) continue;
            String prefix = profile + key.getTag();
            if (!settings.contains(prefix + ".scale")) {
                resetPosition(key);
                continue;
            }
            position(key, getPaddingLeft() + settings.getFloat(prefix + ".x", 0) * safeWidth(),
                    getPaddingTop() + settings.getFloat(prefix + ".y", 0) * safeHeight(),
                    settings.getFloat(prefix + ".scale", 1));
        }
        // Restoring a default can displace another custom key. Recheck only until
        // the remaining transforms fit, without changing the saved profile.
        for (int i = 0; i < getChildCount(); ++i) {
            View key = getChildAt(i);
            if (key.getVisibility() == VISIBLE && !key.getMatrix().isIdentity() && overlaps(key)) {
                resetPosition(key);
                i = -1;
            }
        }
    }

    private static Insets safeInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= 30) {
            return insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                    | WindowInsets.Type.systemGestures());
        }
        Insets safe = Insets.max(insets.getSystemWindowInsets(), insets.getSystemGestureInsets());
        DisplayCutout cutout = insets.getDisplayCutout();
        if (cutout == null) return safe;
        return Insets.max(safe, Insets.of(cutout.getSafeInsetLeft(), cutout.getSafeInsetTop(),
                cutout.getSafeInsetRight(), cutout.getSafeInsetBottom()));
    }

    static WindowInsets applySafeArea(View view, WindowInsets insets) {
        Insets safe = safeInsets(insets);
        view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
        return insets;
    }

    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        return applySafeArea(this, insets);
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
        boolean top = (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.TOP;
        params.topMargin = top ? margin : 0;
        params.bottomMargin = top ? 0 : margin;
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
        place(turnLeft, right, s.turnWidth, s.turnHeight, camera, s.edge + s.turnWidth);
        place(turnRight, right, s.turnWidth, s.turnHeight, camera);
        place(topView, right, 2 * s.turnWidth, s.turnHeight, camera + s.turnHeight);
        int primary = pauseLeft ? left : right, secondary = pauseLeft ? right : left;
        boolean fit = s.actionsFit(width, split);
        int side = Gravity.TOP | (!fit && pauseLeft ? Gravity.RIGHT : Gravity.LEFT);
        place(toggle, side, s.toolWidth, s.toolHeight, s.edge);
        place(name, side, s.toolWidth, s.toolHeight, s.edge, s.edge + s.toolWidth);
        if (fit) {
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
            place(skip, side, s.toolWidth, s.toolHeight, s.edge, s.edge + 2 * s.toolWidth);
            place(ok, side, s.toolWidth, s.toolHeight, s.edge, s.edge + 3 * s.toolWidth);
            int above = pauseLeft ? s.bottom + (split ? 2 * (s.keyHeight + s.verticalPadding) : s.padSize)
                    : camera + 2 * s.turnHeight;
            place(pause, primary, s.toolWidth, s.toolHeight, above + s.edge);
        }
        super.onMeasure(widthSpec, heightSpec);
    }
}
