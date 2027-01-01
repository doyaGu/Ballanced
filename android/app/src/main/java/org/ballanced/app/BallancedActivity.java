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
import android.widget.Toast;
import android.widget.ViewAnimator;

import org.nemo2.android.NemoView;
import org.nemo2.android.ProjectActivity;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.function.Consumer;

public final class BallancedActivity extends ProjectActivity {
    private static final int STICK = 0, KEYS = 1, DPAD = 2;
    // Indices match the desktop Player's Language setting.
    private static final String[] LANGUAGES = {"German", "English", "Spanish", "Italian", "French"};
    private Directions keys;
    private TouchLayout controls;
    private int layout;

    @Override protected String title() { return getTitle().toString(); }
    @Override protected boolean openOnStart() { return true; }
    private static native void setPlayerSettings(int language, boolean playOpening, boolean unlockFramerate);

    private int gameLanguage(SharedPreferences preferences) {
        int language = preferences.getInt("language", 1);
        return language >= 0 && language < LANGUAGES.length ? language : 1;
    }

    @Override protected String projectLibrary() {
        System.loadLibrary("ballanced");
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        setPlayerSettings(gameLanguage(preferences), preferences.getBoolean("playOpening", true),
                preferences.getBoolean("unlockFramerate", true));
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

    private static final ColorStateList OPTION_COLORS = new ColorStateList(
            new int[][]{{android.R.attr.state_checked}, {}}, new int[]{0xffffc66d, 0xff9daebd});

    private Switch option(String key, String label) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        Switch box = new Switch(this);
        box.setText(label);
        box.setTextSize(16);
        box.setTextColor(Color.WHITE);
        box.setMinHeight(dp(48));
        box.setThumbTintList(OPTION_COLORS);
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

    private LinearLayout homePanel() {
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
        panel.addView(heading(title()), -1, dp(64));
        return panel;
    }

    private TextView heading(String title) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(Color.WHITE);
        heading.setMaxLines(1);
        heading.setAutoSizeTextTypeUniformWithConfiguration(16, 46, 1, TypedValue.COMPLEX_UNIT_SP);
        heading.setLetterSpacing(-.04f);
        heading.setTypeface(Typeface.create("sans-serif-black", Typeface.ITALIC));
        return heading;
    }

    private View settingsPage(LinearLayout panel) {
        FrameLayout page = new FrameLayout(this);
        page.addView(new Horizon(this));
        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener(TouchLayout::applySafeArea);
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
        RadioGroup group = new RadioGroup(this) {
            @Override protected void onMeasure(int width, int height) {
                int cell = MeasureSpec.getSize(width) / Math.max(1, getChildCount());
                boolean stack = false;
                for (int i = 0; i < getChildCount(); ++i) {
                    RadioButton item = (RadioButton) getChildAt(i);
                    if (item.getPaint().measureText(item.getText().toString()) +
                            item.getCompoundPaddingLeft() + item.getCompoundPaddingRight() > cell) stack = true;
                }
                if (getOrientation() != (stack ? VERTICAL : HORIZONTAL)) {
                    setOrientation(stack ? VERTICAL : HORIZONTAL);
                    for (int i = 0; i < getChildCount(); ++i) {
                        LayoutParams params = (LayoutParams) getChildAt(i).getLayoutParams();
                        params.width = stack ? -1 : 0;
                        params.weight = stack ? 0 : 1;
                    }
                }
                super.onMeasure(width, height);
            }
        };
        group.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(group, -1, -2);
        return group;
    }

    private void choice(RadioGroup group, String name, boolean selected, Runnable save) {
        RadioButton button = new RadioButton(this);
        button.setText(name);
        button.setTextColor(Color.WHITE);
        button.setMinHeight(dp(48));
        button.setButtonTintList(OPTION_COLORS);
        button.setOnClickListener(v -> save.run());
        group.addView(button, new RadioGroup.LayoutParams(0, -2, 1));
        if (selected) group.check(button.getId());
    }

    private void showSettings() {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Material_NoActionBar);
        LinearLayout sidebar = new LinearLayout(this);
        LinearLayout card = new LinearLayout(this);
        TextView title = heading("Settings");
        RadioGroup tabs = new RadioGroup(this);
        ViewAnimator pages = new ViewAnimator(this);
        GradientDrawable strip = new GradientDrawable();
        strip.setCornerRadius(dp(14));
        strip.setColor(0xe60b192c);
        LinearLayout columns = new LinearLayout(this) {
            @Override protected void onMeasure(int width, int height) {
                int space = MeasureSpec.getSize(width);
                boolean compact = space < dp(540);
                if (getOrientation() != (compact ? VERTICAL : HORIZONTAL)) {
                    setOrientation(compact ? VERTICAL : HORIZONTAL);
                    title.setVisibility(compact ? GONE : VISIBLE);
                    sidebar.setPadding(0, 0, compact ? 0 : dp(20), compact ? dp(8) : 0);
                    sidebar.setLayoutParams(new LayoutParams(compact ? -1 : 0, -2, compact ? 0 : 2));
                    card.setLayoutParams(new LayoutParams(compact ? -1 : 0, -2, compact ? 0 : 3));
                    tabs.setOrientation(compact ? HORIZONTAL : VERTICAL);
                    tabs.setBackground(compact ? strip : null);
                    pages.setMeasureAllChildren(!compact);
                    for (int i = 0; i < tabs.getChildCount(); ++i) {
                        RadioButton tab = (RadioButton) tabs.getChildAt(i);
                        tab.setGravity(compact ? Gravity.CENTER : Gravity.CENTER_VERTICAL);
                        tab.setPadding(compact ? dp(2) : dp(16), 0, compact ? dp(2) : dp(8), 0);
                        tab.setLayoutParams(new RadioGroup.LayoutParams(compact ? 0 : -1, -2, compact ? 1 : 0));
                    }
                }
                int margin = compact ? space / 32 : Math.max(space / 16, (space - dp(780)) / 2);
                int gap = dp(compact ? 8 : 16);
                setPadding(margin, gap, margin, gap);
                super.onMeasure(width, height);
            }
        };
        columns.setGravity(Gravity.CENTER_VERTICAL);
        sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(0, 0, dp(20), 0);
        columns.addView(sidebar, new LinearLayout.LayoutParams(0, -2, 2));
        sidebar.addView(title, -1, dp(64));
        sidebar.addView(tabs);

        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(8), dp(20), dp(20));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(20));
        background.setColor(0xe60b192c);
        background.setStroke(dp(1), 0x508cafc6);
        card.setBackground(background);
        columns.addView(card, new LinearLayout.LayoutParams(0, -2, 3));
        card.addView(pages);
        card.addView(action("Done", true, dialog::dismiss));

        addGameOptions(category(tabs, pages, "Game"));
        LinearLayout graphics = category(tabs, pages, "Graphics");
        graphics.addView(option("widescreen", "Widescreen"));
        graphics.addView(option("unlockFramerate", "Unlock framerate"));
        addInputOptions(category(tabs, pages, "Input"));
        tabs.setOnCheckedChangeListener((group, id) ->
                pages.setDisplayedChild(group.indexOfChild(group.findViewById(id))));
        tabs.check(tabs.getChildAt(0).getId());
        dialog.setContentView(settingsPage(columns));
        dialog.show();
    }

    private LinearLayout category(RadioGroup tabs, ViewAnimator pages, String name) {
        RadioButton tab = new RadioButton(this);
        tab.setButtonDrawable(null);
        tab.setText(name);
        tab.setMaxLines(1);
        tab.setAutoSizeTextTypeUniformWithConfiguration(12, 17, 1, TypedValue.COMPLEX_UNIT_SP);
        tab.setGravity(Gravity.CENTER_VERTICAL);
        tab.setPadding(dp(16), 0, dp(8), 0);
        tab.setMinHeight(dp(50));
        int[][] states = {{android.R.attr.state_checked}, {}};
        tab.setTextColor(new ColorStateList(states, new int[]{0xff182434, Color.WHITE}));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(14));
        shape.setColor(new ColorStateList(states, new int[]{0xffffc66d, Color.TRANSPARENT}));
        tab.setBackground(shape);
        tabs.addView(tab, -1, -2);

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(0, dp(8), 0, dp(16));
        pages.addView(panel, -1, -2);
        return panel;
    }

    private void addGameOptions(LinearLayout game) {
        SharedPreferences preferences = getPreferences(MODE_PRIVATE);
        TextView language = new TextView(this);
        language.setTextSize(16);
        language.setTextColor(Color.WHITE);
        language.setText("Language");
        TextView value = new TextView(this);
        value.setText(LANGUAGES[gameLanguage(preferences)] + "  ▾");
        value.setTextSize(16);
        value.setTextColor(0xffffc66d);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Language")
                .setSingleChoiceItems(LANGUAGES, gameLanguage(preferences), (picker, index) -> {
                    preferences.edit().putInt("language", index).apply();
                    value.setText(LANGUAGES[index] + "  ▾");
                    picker.dismiss();
                }).show());
        row.addView(language, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(value);
        game.addView(row);
        game.addView(option("playOpening", "Play opening"));
    }

    private void addInputOptions(LinearLayout panel) {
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
        pause.setPadding(0, 0, 0, dp(12));
        panel.addView(action("Edit layout", false, () -> {
            TouchLayout preview = makeControls(new Directions(), preferences);
            showLayout(preview, savedLayout(preferences));
            new LayoutEditor(this, preview).show();
        }));
    }

    @Override protected View createHome(Runnable open, Runnable zip, Runnable folder, String message) {
        LinearLayout panel = homePanel();
        if (message != null || open == null) {
            TextView note = new TextView(this);
            note.setText(message != null ? message : "Import your game files once. They stay on this device.");
            note.setTextSize(15);
            note.setTextColor(message == null ? 0xffc1d6e3 : 0xffffbc89);
            panel.addView(note);
        }

        Runnable change = () -> new AlertDialog.Builder(this)
                .setTitle("Replace game files")
                .setMessage("Your saved progress will be kept.")
                .setPositiveButton("ZIP file", (dialog, which) -> zip.run())
                .setNegativeButton("Folder", (dialog, which) -> folder.run())
                .setNeutralButton("Cancel", null).show();
        LinearLayout actions = new LinearLayout(this);
        actions.setPadding(0, dp(16), 0, dp(16));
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

    @Override protected void onProjectBack() {
        new AlertDialog.Builder(this).setTitle("Ballance")
                .setItems(new String[]{"Script settings", "Return to project menu"}, (dialog, item) -> {
                    if (item == 0) showScriptSettings();
                    else super.onProjectBack();
                }).setNegativeButton("Resume", null).show();
    }

    private void showScriptSettings() {
        NemoView current = view;
        current.inspectSettings(items -> {
            if (view != current) return;
            if (items.length == 0) {
                Toast.makeText(this, "Scripts have not requested any settings yet.", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] rows = new String[items.length];
            for (int i = 0; i < items.length; ++i) {
                NemoView.ProjectSetting item = items[i];
                rows[i] = item.name + "  ·  " + item.type + "  ·  " +
                        (item.value == null ? "No value" : item.value) + "\n" + item.section;
            }
            new AlertDialog.Builder(this).setTitle("Script settings").setItems(rows, (dialog, index) -> {
                NemoView.ProjectSetting item = items[index];
                String type = item.type.equals("bool") ? "0 / 1" : item.type;
                current.promptText(item.name + "  ·  " + type, item.value == null ? "" : item.value, 255,
                        value -> current.writeSetting(item, value, ok -> {
                            if (view != current) return;
                            if (!ok) {
                                Toast.makeText(this, "Invalid value or write failed", Toast.LENGTH_LONG).show();
                                return;
                            }
                            new AlertDialog.Builder(this).setTitle("Reopen project?")
                                    .setMessage("Reopen to apply startup settings. Unsaved progress will be lost.")
                                    .setNegativeButton("Later", null)
                                    .setPositiveButton("Reopen", (d, i) -> restartProject()).show();
                        }));
            }).setNegativeButton("Close", null).show();
        });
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
