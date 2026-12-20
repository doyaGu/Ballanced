package org.ballanced.app;

import android.graphics.Color;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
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
    private ControlPad pad;
    private FrameLayout arrows;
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

    private void arrow(String label, int direction, int gravity, int size) {
        Button key = hold(label, down -> {
            if (layout == KEYS) pad.key(direction, down);
        });
        key.setTextSize(24);
        key.setPadding(0, 0, 0, 0);
        key.setBackgroundTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{0xe244b6a3, 0xbf17273b}));
        arrows.addView(key, new FrameLayout.LayoutParams(size, size, gravity));
    }

    private void showLayout(Button toggle) {
        pad.setButtons(layout == DPAD);
        arrows.setPressed(false);
        pad.setVisibility(layout == KEYS ? View.GONE : View.VISIBLE);
        arrows.setVisibility(layout == KEYS ? View.VISIBLE : View.GONE);
        toggle.setText(layout == STICK ? "Keys" : layout == KEYS ? "D-pad" : "Stick");
    }

    @Override protected void controls(File file) {
        layout = getPreferences(0).getInt("layout", getPreferences(0).getBoolean("buttons", false) ? DPAD : STICK);
        pad = new ControlPad(this, view);
        int edge = Math.min(dp(176), getResources().getDisplayMetrics().heightPixels * 37 / 100);
        place(pad, Gravity.BOTTOM | Gravity.START, edge, edge);
        arrows = new FrameLayout(this);
        arrows.setClickable(true);
        arrow("↑", Directions.UP, Gravity.TOP | Gravity.CENTER_HORIZONTAL, edge / 3);
        arrow("↓", Directions.DOWN, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, edge / 3);
        arrow("←", Directions.LEFT, Gravity.LEFT | Gravity.CENTER_VERTICAL, edge / 3);
        arrow("→", Directions.RIGHT, Gravity.RIGHT | Gravity.CENTER_VERTICAL, edge / 3);
        place(arrows, Gravity.BOTTOM | Gravity.START, edge, edge);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.addView(hold("Hold for top view", down -> view.sendKey(44, down)), dp(144), dp(55));
        LinearLayout turns = new LinearLayout(this);
        turns.addView(hold("Left", down -> pad.turn(Directions.LEFT, down)), dp(72), dp(58));
        turns.addView(hold("Right", down -> pad.turn(Directions.RIGHT, down)), dp(72), dp(58));
        actions.addView(turns);
        place(actions, Gravity.BOTTOM | Gravity.END, -2, -2);
        LinearLayout options = new LinearLayout(this);
        Button toggle = button("", () -> {});
        showLayout(toggle);
        toggle.setOnClickListener(v -> {
            layout = layout == DPAD ? STICK : layout + 1;
            showLayout(toggle);
            getPreferences(0).edit().putInt("layout", layout).apply();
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
        if (levels > 0) Toast.makeText(this, "Detected " + levels + " levels", Toast.LENGTH_SHORT).show();
    }

    @Override protected void releaseControls() {
        if (pad == null) return;
        pad.reset();
        arrows.setPressed(false);
        view.sendKey(44, false);
        view.sendKey(40, false);
        view.sendKey(20, false);
        view.sendKey(41, false);
    }
}
