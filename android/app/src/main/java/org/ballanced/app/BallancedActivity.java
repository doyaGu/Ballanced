package org.ballanced.app;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.nemo2.android.ProjectActivity;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.function.Consumer;

public final class BallancedActivity extends ProjectActivity {
    private static final int STICK = 0, KEYS = 1, DPAD = 2;
    private Directions keys;
    private TouchLayout controls;
    private int layout;

    @Override protected String title() { return getTitle().toString(); }
    @Override protected boolean openOnStart() { return true; }
    private static native void setPlayOpening(boolean play);

    @Override protected String projectLibrary() {
        System.loadLibrary("ballanced");
        setPlayOpening(getPreferences(MODE_PRIVATE).getBoolean("playOpening", true));
        return "ballanced";
    }
    @Override protected File contentRoot(File root, File entry) { return entry.getParentFile(); }

    @Override protected ArrayList<File> entries(File root) throws IOException {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        File entry = GameProject.cachedEntry(root, preferences.getString("gameEntry", null));
        if (entry == null) {
            GameProject game = new GameProject(root);
            entry = game.entry;
            preferences.edit().putString("gameEntry", game.entryPath(root)).apply();
        }
        ArrayList<File> files = new ArrayList<>();
        files.add(entry);
        return files;
    }

    @Override protected File saves(File root, File file) {
        return new File(getFilesDir(), "saves/main");
    }

    private Switch option(String key, String label) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        Switch box = new Switch(this);
        box.setText(label);
        box.setTextSize(16);
        box.setTextColor(Color.WHITE);
        box.setMinHeight(dp(48));
        box.setThumbTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xffffc66d, 0xff9daebd}));
        box.setChecked(preferences.getBoolean(key, true));
        box.setOnCheckedChangeListener((button, checked) ->
                preferences.edit().putBoolean(key, checked).apply());
        return box;
    }

    private Button action(String text, boolean primary, Runnable click) {
        Button button = button(text, click);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(14));
        shape.setColor(primary ? 0xffffc66d : 0x253b5569);
        if (!primary) shape.setStroke(dp(1), 0x708cafc6);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x40ffffff), shape, null));
        button.setTextColor(primary ? 0xff182434 : Color.WHITE);
        button.setTextSize(16);
        button.setMinHeight(dp(50));
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        return button;
    }

    private LinearLayout settingsPanel(String title) {
        LinearLayout panel = new LinearLayout(this) {
            @Override protected void onMeasure(int width, int height) {
                int space = MeasureSpec.getSize(width);
                int left = Math.round(space * .08f);
                int size = Math.min(dp(368), Math.max(dp(300), Math.round(space * .40f)));
                setPadding(left, dp(16), Math.max(left, space - left - size), dp(16));
                super.onMeasure(width, height);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(46);
        heading.setLetterSpacing(-.04f);
        heading.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));
        panel.addView(heading);
        return panel;
    }

    private View settingsPage(LinearLayout panel) {
        FrameLayout page = new FrameLayout(this);
        page.addView(new Horizon(this));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(panel, -1, -2);
        page.addView(scroll);
        return page;
    }

    private int savedLayout(SharedPreferences preferences) {
        if (!preferences.contains("layout") && preferences.contains("buttons"))
            return preferences.getBoolean("buttons", false) ? DPAD : STICK;
        return preferences.getInt("layout", KEYS);
    }

    private RadioGroup choices(LinearLayout panel, String title) {
        TextView label = new TextView(this);
        label.setText(title);
        label.setTextSize(15);
        label.setTextColor(0xffc1d6e3);
        label.setPadding(0, dp(12), 0, 0);
        panel.addView(label);
        RadioGroup group = new RadioGroup(this);
        group.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(group, -1, -2);
        return group;
    }

    private void choice(RadioGroup group, String name, boolean selected, Runnable save) {
        RadioButton button = new RadioButton(this);
        button.setText(name);
        button.setTextColor(Color.WHITE);
        button.setMinHeight(dp(48));
        button.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xffffc66d, 0xff9daebd}));
        button.setOnClickListener(v -> save.run());
        group.addView(button, new RadioGroup.LayoutParams(0, -2, 1));
        if (selected) group.check(button.getId());
    }

    private void showSettingsPage(LinearLayout panel, Button next) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, dp(16), 0, 0);
        actions.addView(next, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams end = new LinearLayout.LayoutParams(0, -2, 1);
        end.setMarginStart(dp(12));
        actions.addView(action("Done", true, dialog::dismiss), end);
        panel.addView(actions);
        dialog.setContentView(settingsPage(panel));
        dialog.show();
    }

    private void showSettings() {
        LinearLayout panel = settingsPanel("Settings");
        panel.addView(option("widescreen", "Widescreen"));
        panel.addView(option("playOpening", "Play opening"));
        showSettingsPage(panel, action("Input", false, this::showInput));
    }

    private void showInput() {
        LinearLayout panel = settingsPanel("Input");
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        int current = savedLayout(preferences);
        RadioGroup movement = choices(panel, "Movement");
        choice(movement, "Keys", current == KEYS, () -> preferences.edit().putInt("layout", KEYS).apply());
        choice(movement, "D-pad", current == DPAD, () -> preferences.edit().putInt("layout", DPAD).apply());
        choice(movement, "Stick", current == STICK, () -> preferences.edit().putInt("layout", STICK).apply());
        boolean left = preferences.getBoolean("pauseLeft", false);
        RadioGroup pause = choices(panel, "Pause button");
        choice(pause, "Left", left, () -> preferences.edit().putBoolean("pauseLeft", true).apply());
        choice(pause, "Right", !left, () -> preferences.edit().putBoolean("pauseLeft", false).apply());
        showSettingsPage(panel, action("Edit layout", false, () -> {
            TouchLayout preview = makeControls(new Directions(), preferences);
            showLayout(preview, savedLayout(preferences));
            new LayoutEditor(this, preview).show();
        }));
    }

    @Override protected View createHome(Runnable open, Runnable zip, Runnable folder, String message) {
        LinearLayout panel = settingsPanel(title());
        TextView note = new TextView(this);
        note.setText(message != null ? message : open == null
                ? "Import your game files once. They stay on this device."
                : "Game files saved on this device");
        note.setTextSize(15);
        note.setTextColor(message == null ? 0xffc1d6e3 : 0xffffbc89);
        note.setPadding(0, dp(3), 0, dp(22));
        panel.addView(note);

        Runnable change = () -> new AlertDialog.Builder(this)
                .setTitle("Replace game files")
                .setMessage("Your saved progress will be kept.")
                .setPositiveButton("ZIP file", (dialog, which) -> zip.run())
                .setNegativeButton("Folder", (dialog, which) -> folder.run())
                .setNeutralButton("Cancel", null).show();
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, 0, 0, dp(16));
        actions.addView(open == null ? action("Import ZIP", true, zip) : action("Play", true, open),
                new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0, -2, 1);
        second.setMarginStart(dp(12));
        actions.addView(open == null ? action("Import folder", false, folder) : action("Change files", false, change), second);
        panel.addView(actions);
        panel.addView(action("Settings", false, this::showSettings));
        return settingsPage(panel);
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

    private void hold(Button button, Consumer<Boolean> change) {
        button.setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            boolean down = action == MotionEvent.ACTION_DOWN;
            if (down || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                v.setPressed(down);
                change.accept(down);
            }
            return true;
        });
    }

    private static ColorStateList keyColors(int pressed, int idle) {
        return new ColorStateList(new int[][]{{android.R.attr.state_pressed}, {}}, new int[]{pressed, idle});
    }

    private Button createKey(String text, int minSize, int maxSize) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setMaxLines(1);
        button.setAutoSizeTextTypeUniformWithConfiguration(minSize, maxSize, 1, TypedValue.COMPLEX_UNIT_SP);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(14));
        shape.setColor(keyColors(ControlPad.ACTIVE, ControlPad.SURFACE));
        shape.setStroke(dp(1), keyColors(ControlPad.HIGHLIGHT, ControlPad.BORDER));
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setBackground(new InsetDrawable(shape, dp(3)));
        button.setTextColor(keyColors(ControlPad.INK, ControlPad.LABEL));
        button.setShadowLayer(dp(2), 0, dp(1), ControlPad.SHADOW);
        return button;
    }

    Button control(String text) {
        Button button = createKey(text, 9, 16);
        button.setPadding(dp(4), 0, dp(4), 0);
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
        controls.pad.reset();
        controls.vertical.setPressed(false);
        controls.horizontal.setPressed(false);
    }

    private TouchLayout makeControls(Directions directions, SharedPreferences preferences) {
        TouchLayout panel = new TouchLayout(this, new ControlPad(this, directions), preferences);
        bindArrows(panel.vertical);
        bindArrows(panel.horizontal);
        return panel;
    }

    private void showLayout(TouchLayout panel, int mode) {
        panel.selectProfile(mode);
        panel.pad.setButtons(mode == DPAD);
        panel.pad.setVisibility(mode == KEYS ? View.GONE : View.VISIBLE);
        panel.vertical.setVisibility(mode == KEYS ? View.VISIBLE : View.GONE);
        panel.horizontal.setVisibility(mode == KEYS ? View.VISIBLE : View.GONE);
        panel.toggle.setText(mode == STICK ? "Keys" : mode == KEYS ? "D-pad" : "Stick");
    }

    @Override protected void controls(File file) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        layout = savedLayout(preferences);
        keys = new Directions();
        view.setKeySource(Directions.SCANS, keys::poll);
        controls = makeControls(keys, preferences);
        hold(controls.topView, down -> view.sendKey(44, down));
        hold(controls.pause, down -> view.sendKey(41, down));
        hold(controls.ok, down -> view.sendKey(40, down));
        hold(controls.skip, down -> view.sendKey(20, down));
        hold(controls.turnLeft, down -> { if (down) keys.turn(Directions.LEFT); });
        hold(controls.turnRight, down -> { if (down) keys.turn(Directions.RIGHT); });
        showLayout(controls, layout);
        controls.toggle.setOnClickListener(v -> {
            layout = layout == DPAD ? STICK : layout + 1;
            resetDirections();
            showLayout(controls, layout);
            preferences.edit().putInt("layout", layout).apply();
        });
        controls.name.setOnClickListener(v -> enterName());
        stage.addView(controls);
    }

    @Override protected void releaseControls() {
        if (controls == null) return;
        resetDirections();
        view.sendKey(44, false);
        view.sendKey(40, false);
        view.sendKey(20, false);
        view.sendKey(41, false);
    }
}
