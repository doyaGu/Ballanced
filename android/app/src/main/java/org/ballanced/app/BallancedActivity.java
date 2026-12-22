package org.ballanced.app;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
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
    private Directions keys;
    private ControlPad pad;
    private TouchLayout controls;
    private int levels;
    private int layout;

    @Override protected String title() { return "Ballanced"; }
    private static native void setPlayOpening(boolean play);

    @Override protected String projectLibrary() {
        System.loadLibrary("ballanced");
        setPlayOpening(getPreferences(MODE_PRIVATE).getBoolean("playOpening", true));
        return "ballanced";
    }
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

    private CheckBox option(String key, String label) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(Color.WHITE);
        box.setMinHeight(dp(48));
        box.setPaddingRelative(dp(2), 0, dp(12), 0);
        box.setChecked(preferences.getBoolean(key, true));
        box.setOnCheckedChangeListener((button, checked) ->
                preferences.edit().putBoolean(key, checked).apply());
        return box;
    }

    @Override protected void homeOptions(LinearLayout panel) {
        LinearLayout options = new LinearLayout(this);
        options.setGravity(Gravity.CENTER);
        options.addView(option("widescreen", "Widescreen"));
        options.addView(option("playOpening", "Play opening"));
        panel.addView(options);
    }

    @Override protected FrameLayout createStage() {
        if (getPreferences(MODE_PRIVATE).getBoolean("widescreen", true)) return super.createStage();

        // Only the game surface is fitted. Touch controls keep the entire safe area.
        FrameLayout classic = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (view != null) {
                    int unit = Math.min(MeasureSpec.getSize(widthSpec) / 4, MeasureSpec.getSize(heightSpec) / 3);
                    LayoutParams params = (LayoutParams) view.getLayoutParams();
                    params.width = unit * 4;
                    params.height = unit * 3;
                    params.gravity = Gravity.CENTER;
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        classic.setBackgroundColor(Color.BLACK);
        return classic;
    }

    private Button hold(String text, Consumer<Boolean> change) {
        Button button = control(text);
        button.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            boolean down = action == MotionEvent.ACTION_DOWN;
            if (down || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.setPressed(down);
                change.accept(down);
            }
            return true;
        });
        return button;
    }

    private Button createKey(String text, int minSize, int maxSize) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setMaxLines(1);
        button.setAutoSizeTextTypeUniformWithConfiguration(minSize, maxSize, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setTextColor(Color.WHITE);
        return button;
    }

    private Button control(String text) {
        Button button = createKey(text, 9, 16);
        button.setPadding(dp(4), 0, dp(4), 0);
        button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xbf17273b));
        return button;
    }

    private void enterName() {
        releaseControls();
        view.promptText("Score name · A–Z and 0–9", "", 16, view::typeLegacyText);
    }

    private void addKey(LinearLayout group, Button button) {
        boolean row = group.getOrientation() == LinearLayout.HORIZONTAL;
        group.addView(button, new LinearLayout.LayoutParams(row ? 0 : -1, row ? -1 : 0, 1));
    }

    private Button arrow(String label) {
        Button key = createKey(label, 16, 28);
        key.setClickable(false); // The pair owns the gesture across both buttons.
        key.setFocusable(false);
        key.setPadding(0, 0, 0, 0);
        key.setBackgroundTintList(new android.content.res.ColorStateList(
                new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{0xe244b6a3, 0xbf17273b}));
        return key;
    }

    private void bindArrows(LinearLayout pair) {
        boolean across = pair.getOrientation() == LinearLayout.HORIZONTAL;
        int first = across ? Directions.LEFT : Directions.UP;
        int second = across ? Directions.RIGHT : Directions.DOWN;
        Button a = arrow(across ? "←" : "↑");
        Button b = arrow(across ? "→" : "↓");
        addKey(pair, a);
        addKey(pair, b);
        int slop = dp(4);
        pair.setOnTouchListener(new View.OnTouchListener() {
            int pointers;

            @Override public boolean onTouch(View v, MotionEvent event) {
                if (layout != KEYS) return false;
                int action = event.getActionMasked();
                int index = event.getActionIndex();
                int bit = 1 << event.getPointerId(index);
                if (!a.isPressed() && !b.isPressed()) pointers = 0;
                if (action == MotionEvent.ACTION_DOWN) {
                    v.requestUnbufferedDispatch(event);
                    pointers = bit;
                } else if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    // Android can route a second touch in empty space to the active pair.
                    float x = event.getX(index), y = event.getY(index);
                    if (x < 0 || x >= v.getWidth() || y < 0 || y >= v.getHeight()) return true;
                    pointers |= bit;
                } else if (action == MotionEvent.ACTION_POINTER_UP) {
                    if ((pointers & bit) == 0) return true;
                    pointers &= ~bit;
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    pointers = 0;
                }

                int edge = across ? (a.getRight() + b.getLeft()) / 2 : (a.getBottom() + b.getTop()) / 2;
                if (Integer.bitCount(pointers) == 1 && action == MotionEvent.ACTION_MOVE)
                    edge += a.isPressed() ? slop : -slop;
                int pressed = 0;
                for (int i = 0; i < event.getPointerCount(); ++i) {
                    if ((pointers & (1 << event.getPointerId(i))) == 0) continue;
                    float position = across ? event.getX(i) : event.getY(i);
                    pressed |= position < edge ? first : second;
                }
                a.setPressed((pressed & first) != 0);
                b.setPressed((pressed & second) != 0);
                keys.setKeys(first | second, pressed);
                return true;
            }
        });
    }

    private void resetDirections() {
        pad.reset();
        controls.vertical.setPressed(false);
        controls.horizontal.setPressed(false);
    }

    private void showLayout(Button toggle) {
        pad.setButtons(layout == DPAD);
        resetDirections();
        pad.setVisibility(layout == KEYS ? View.GONE : View.VISIBLE);
        controls.vertical.setVisibility(layout == KEYS ? View.VISIBLE : View.GONE);
        controls.horizontal.setVisibility(layout == KEYS ? View.VISIBLE : View.GONE);
        toggle.setText(layout == STICK ? "Keys" : layout == KEYS ? "D-pad" : "Stick");
    }

    @Override protected void controls(File file) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        layout = preferences.getInt("layout", KEYS);
        if (!preferences.contains("layout") && preferences.contains("buttons"))
            layout = preferences.getBoolean("buttons", false) ? DPAD : STICK;
        keys = new Directions();
        view.setKeySource(Directions.SCANS, keys::poll);
        pad = new ControlPad(this, keys);
        controls = new TouchLayout(this, pad, hold("Hold for top view", down -> view.sendKey(44, down)));
        bindArrows(controls.vertical);
        bindArrows(controls.horizontal);
        addKey(controls.turns, hold("Turn L", down -> { if (down) keys.turn(Directions.LEFT); }));
        addKey(controls.turns, hold("Turn R", down -> { if (down) keys.turn(Directions.RIGHT); }));
        Button toggle = control("");
        showLayout(toggle);
        toggle.setOnClickListener(v -> {
            layout = layout == DPAD ? STICK : layout + 1;
            showLayout(toggle);
            preferences.edit().putInt("layout", layout).apply();
        });
        addKey(controls.tools, toggle);
        Button text = control("Name");
        text.setOnClickListener(v -> enterName());
        addKey(controls.tools, text);
        addKey(controls.options, hold("OK", down -> view.sendKey(40, down)));
        addKey(controls.options, hold("Skip", down -> view.sendKey(20, down)));
        addKey(controls.options, hold("Pause", down -> view.sendKey(41, down)));
        stage.addView(controls);
        if (levels > 0) Toast.makeText(this, "Detected " + levels + " levels", Toast.LENGTH_SHORT).show();
    }

    @Override protected void releaseControls() {
        if (pad == null) return;
        resetDirections();
        view.sendKey(44, false);
        view.sendKey(40, false);
        view.sendKey(20, false);
        view.sendKey(41, false);
    }
}
