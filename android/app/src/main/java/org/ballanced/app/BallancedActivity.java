package org.ballanced.app;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.nemo2.android.ProjectActivity;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.function.Consumer;

public final class BallancedActivity extends ProjectActivity {
    private static final int STICK = 0, KEYS = 1, DPAD = 2;
    private static final int KEY_PADDING = 12, TURN_GAP = 16;
    private ControlPad pad;
    private LinearLayout vertical, horizontal, actions, options;
    private int levels;
    private int layout;

    @Override protected String title() { return "Ballanced"; }
    @Override protected String projectLibrary() { return "ballanced"; }
    @Override protected File contentRoot(File root, File entry) { return entry.getParentFile(); }
    @Override protected String description() {
        return "Choose your game folder or ZIP. Both 12 and 13 levels are supported. Reimporting keeps local progress.";
    }

    @Override protected ArrayList<File> entries(File root) throws IOException {
        GameProject game = new GameProject(root);
        levels = game.levels;
        ArrayList<File> files = new ArrayList<>();
        files.add(game.entry);
        return files;
    }

    @Override protected File saves(File root, File file) {
        return new File(getFilesDir(), "saves/main");
    }

    private Button hold(String text, Consumer<Boolean> change) {
        Button button = button(text, () -> {});
        style(button);
        button.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    change.accept(true);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    change.accept(false);
                    break;
            }
            return true;
        });
        return button;
    }

    private void style(Button button) {
        button.setTextSize(14);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setTextColor(Color.WHITE);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xbf17273b));
    }

    private void enterName() {
        releaseControls();
        view.promptText("Score name · A–Z and 0–9", "", 16, view::typeLegacyText);
    }

    private void place(View child, int gravity, int w, int h) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w, h, gravity);
        params.setMargins(dp(14), dp(21), dp(14), dp(76));
        stage.addView(child, params);
    }

    private Button arrow(String label) {
        Button key = new Button(this);
        key.setText(label);
        style(key);
        key.setClickable(false); // The pair owns the gesture across both buttons.
        key.setFocusable(false);
        key.setTextSize(24);
        key.setPadding(0, 0, 0, 0);
        key.setBackgroundTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{0xe244b6a3, 0xbf17273b}));
        return key;
    }

    private void bindArrows(LinearLayout pair, int first, int second) {
        View a = pair.getChildAt(0), b = pair.getChildAt(1);
        boolean across = pair.getOrientation() == LinearLayout.HORIZONTAL;
        int slop = dp(4);
        pair.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            if (layout != KEYS) return false;
            if (action == MotionEvent.ACTION_DOWN) v.requestUnbufferedDispatch(event);
            else if (!a.isPressed() && !b.isPressed()) return true;

            int pressed = 0;
            if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL) {
                // Split the entire touch area, including the gap between the arrows.
                int edge = across ? (a.getRight() + b.getLeft()) / 2 : (a.getBottom() + b.getTop()) / 2;
                if (event.getPointerCount() == 1 && action == MotionEvent.ACTION_MOVE)
                    edge += a.isPressed() ? slop : -slop;
                for (int i = 0; i < event.getPointerCount(); ++i) {
                    if (action == MotionEvent.ACTION_POINTER_UP && i == event.getActionIndex()) continue;
                    float position = across ? event.getX(i) : event.getY(i);
                    pressed |= position < edge ? first : second;
                }
            }
            a.setPressed((pressed & first) != 0);
            b.setPressed((pressed & second) != 0);
            pad.setKeys(first | second, pressed);
            return true;
        });
    }

    private void showLayout(Button toggle) {
        pad.setButtons(layout == DPAD);
        vertical.setPressed(false);
        horizontal.setPressed(false);
        pad.setVisibility(layout == KEYS ? View.GONE : View.VISIBLE);
        vertical.setVisibility(layout == KEYS ? View.VISIBLE : View.GONE);
        horizontal.setVisibility(layout == KEYS ? View.VISIBLE : View.GONE);
        toggle.setText(layout == STICK ? "Keys" : layout == KEYS ? "D-pad" : "Stick");
    }

    private void resizeControls() {
        WindowInsets insets = stage.getRootWindowInsets();
        if (insets == null) return;
        int right = dp(14);
        int bottom = dp(76);
        if (layout == KEYS) {
            right = Math.max(right, insets.getSystemWindowInsetRight());
            int width = stage.getWidth() - right - Math.max(dp(14), insets.getSystemWindowInsetLeft());
            int height = stage.getHeight() - insets.getSystemWindowInsetTop() - insets.getSystemWindowInsetBottom();
            int padding = dp(KEY_PADDING);
            int safeBottom = Math.max(dp(12), insets.getSystemWindowInsetBottom());
            // Reserve the measured toolbar and camera rows before sizing the movement keys.
            int available = stage.getHeight() - options.getBottom() - dp(8 + TURN_GAP)
                    - actions.getChildAt(0).getHeight() - actions.getChildAt(1).getHeight();
            int w = Math.min(width / 10, Math.round(height * .23f));
            w = Math.min(width / 6, Math.max(dp(76), Math.min(dp(96), w)));
            int h = Math.max(dp(68), Math.min(dp(88), height / 5));
            h = Math.max(dp(48), Math.min(h, available - safeBottom - 2 * padding));
            LinearLayout.LayoutParams row = (LinearLayout.LayoutParams) horizontal.getLayoutParams();
            if (row.width != 2 * (w + padding) || row.height != h + 2 * padding) {
                row.width = 2 * (w + padding);
                row.height = h + 2 * padding;
                horizontal.setLayoutParams(row);
            }
            bottom = Math.max(safeBottom, Math.min(bottom - padding, available - h - 2 * padding));
            right -= padding;
        }
        FrameLayout.LayoutParams left = (FrameLayout.LayoutParams) vertical.getLayoutParams();
        if (left.bottomMargin != bottom) {
            left.bottomMargin = bottom;
            vertical.setLayoutParams(left);
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) actions.getLayoutParams();
        if (params.bottomMargin != bottom || params.rightMargin != right) {
            params.bottomMargin = bottom;
            params.rightMargin = right;
            actions.setLayoutParams(params);
        }
    }

    @Override protected void controls(File file) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        layout = preferences.getInt("layout", KEYS);
        if (!preferences.contains("layout") && preferences.contains("buttons"))
            layout = preferences.getBoolean("buttons", false) ? DPAD : STICK;
        pad = new ControlPad(this, view);
        int edge = Math.min(dp(176), getResources().getDisplayMetrics().heightPixels * 37 / 100);
        place(pad, Gravity.BOTTOM | Gravity.START, edge, edge);
        vertical = new LinearLayout(this);
        vertical.setOrientation(LinearLayout.VERTICAL);
        vertical.setGravity(Gravity.CENTER_HORIZONTAL);
        int padding = dp(KEY_PADDING);
        vertical.setPadding(0, padding, 0, padding);
        vertical.addView(arrow("↑"), dp(88), dp(68));
        vertical.addView(arrow("↓"), dp(88), dp(68));
        bindArrows(vertical, Directions.UP, Directions.DOWN);
        place(vertical, Gravity.BOTTOM | Gravity.LEFT, dp(144), -2);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        actions.setGravity(Gravity.CENTER_HORIZONTAL);
        actions.addView(hold("Hold for top view", down -> view.sendKey(44, down)), dp(144), dp(55));
        LinearLayout turns = new LinearLayout(this);
        turns.addView(hold("Turn L", down -> pad.turn(Directions.LEFT, down)), dp(72), dp(58));
        turns.addView(hold("Turn R", down -> pad.turn(Directions.RIGHT, down)), dp(72), dp(58));
        actions.addView(turns, -2, -2);
        horizontal = new LinearLayout(this);
        horizontal.setPadding(padding, padding, padding, padding);
        horizontal.addView(arrow("←"), new LinearLayout.LayoutParams(0, -1, 1));
        horizontal.addView(arrow("→"), new LinearLayout.LayoutParams(0, -1, 1));
        bindArrows(horizontal, Directions.LEFT, Directions.RIGHT);
        LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-2, -2);
        row.topMargin = dp(TURN_GAP);
        actions.addView(horizontal, row);
        place(actions, Gravity.BOTTOM | Gravity.RIGHT, -2, -2);
        options = new LinearLayout(this);
        Button toggle = button("", () -> {});
        showLayout(toggle);
        toggle.setOnClickListener(v -> {
            layout = layout == DPAD ? STICK : layout + 1;
            showLayout(toggle);
            preferences.edit().putInt("layout", layout).apply();
        });
        style(toggle);
        LinearLayout tools = new LinearLayout(this);
        tools.addView(toggle, dp(76), dp(52));
        Button text = button("Name", this::enterName);
        style(text);
        tools.addView(text, dp(62), dp(52));
        place(tools, Gravity.TOP | Gravity.START, -2, -2);
        options.addView(hold("OK", down -> view.sendKey(40, down)), dp(62), dp(52));
        options.addView(hold("Skip", down -> view.sendKey(20, down)), dp(62), dp(52));
        options.addView(hold("Pause", down -> view.sendKey(41, down)), dp(62), dp(52));
        place(options, Gravity.TOP | Gravity.END, -2, -2);
        stage.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) ->
                v.post(() -> {
                    if (v == stage && v.isAttachedToWindow()) resizeControls();
                }));
        if (levels > 0) Toast.makeText(this, "Detected " + levels + " levels", Toast.LENGTH_SHORT).show();
    }

    @Override protected void releaseControls() {
        if (pad == null) return;
        pad.reset();
        vertical.setPressed(false);
        horizontal.setPressed(false);
        view.sendKey(44, false);
        view.sendKey(40, false);
        view.sendKey(20, false);
        view.sendKey(41, false);
    }
}
