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
    private ControlPad pad;
    private int levels;
    private boolean buttons;

    @Override protected String title() { return "Ballanced"; }
    @Override protected String projectLibrary() { return "ballanced"; }
    @Override protected File contentRoot(File root, File entry) { return entry.getParentFile(); }
    @Override protected String description() {
        return "选择自有游戏目录或 ZIP。支持 12 关与 13 关版本，重新导入保留本地进度。";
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
        view.promptText("输入成绩名称  ·  A–Z  0–9", "", 16, view::typeLegacyText);
    }

    private void place(View child, int gravity, int w, int h) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(w, h, gravity);
        params.setMargins(dp(14), dp(21), dp(14), dp(76));
        stage.addView(child, params);
    }

    @Override protected void controls(File file) {
        buttons = getPreferences(0).getBoolean("buttons", false);
        pad = new ControlPad(this, view, buttons);
        int edge = Math.min(dp(176), getResources().getDisplayMetrics().heightPixels * 37 / 100);
        place(pad, Gravity.BOTTOM | Gravity.START, edge, edge);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.addView(hold("按住俯视", down -> view.sendKey(44, down)), dp(144), dp(55));
        LinearLayout turns = new LinearLayout(this);
        turns.addView(hold("左转", down -> pad.turn(Directions.LEFT, down)), dp(72), dp(58));
        turns.addView(hold("右转", down -> pad.turn(Directions.RIGHT, down)), dp(72), dp(58));
        actions.addView(turns);
        place(actions, Gravity.BOTTOM | Gravity.END, -2, -2);
        LinearLayout options = new LinearLayout(this);
        Button toggle = button(buttons ? "摇杆" : "方向键", () -> {});
        toggle.setOnClickListener(v -> {
            buttons = !buttons;
            pad.setButtons(buttons);
            getPreferences(0).edit().putBoolean("buttons", buttons).apply();
            toggle.setText(buttons ? "摇杆" : "方向键");
        });
        style(toggle);
        LinearLayout tools = new LinearLayout(this);
        tools.addView(toggle, dp(76), dp(52));
        Button text = button("录名", this::enterName);
        style(text);
        tools.addView(text, dp(62), dp(52));
        place(tools, Gravity.TOP | Gravity.START, -2, -2);
        options.addView(hold("确认", down -> view.sendKey(40, down)), dp(62), dp(52));
        options.addView(hold("跳过", down -> view.sendKey(20, down)), dp(62), dp(52));
        options.addView(hold("暂停", down -> view.sendKey(41, down)), dp(62), dp(52));
        place(options, Gravity.TOP | Gravity.END, -2, -2);
        if (levels > 0) Toast.makeText(this, "已识别 " + levels + " 关", Toast.LENGTH_SHORT).show();
    }

    @Override protected void releaseControls() {
        if (pad == null) return;
        pad.reset();
        view.sendKey(44, false);
        view.sendKey(41, false);
    }
}
