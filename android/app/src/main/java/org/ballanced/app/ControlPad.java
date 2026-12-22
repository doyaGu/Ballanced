package org.ballanced.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

final class ControlPad extends View {
    static final int SURFACE = 0x660b192c;
    static final int BORDER = 0x70e1efff;
    static final int ACTIVE = 0xcfffc66d;
    static final int HIGHLIGHT = 0xffffdfaa;
    static final int INK = 0xff182434;
    static final int LABEL = 0xf5ffffff;
    static final int SHADOW = 0xbb061122;
    private static final String[] ARROWS = {"↖", "↑", "↗", "←", "", "→", "↙", "↓", "↘"};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Directions keys;
    private int pointer = -1, movement;
    private boolean buttons;
    private float x, y;

    ControlPad(Context context, Directions keys) {
        super(context);
        this.keys = keys;
        setContentDescription("Move");
    }

    void setButtons(boolean value) {
        buttons = value;
    }

    void reset() {
        keys.reset();
        clearPointer();
    }

    private void clearPointer() {
        pointer = -1;
        movement = 0;
        x = y = 0;
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            pointer = event.getPointerId(0);
            requestUnbufferedDispatch(event);
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            reset();
            return true;
        }
        if (action == MotionEvent.ACTION_UP ||
                (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.getActionIndex()) == pointer)) {
            keys.lift();
            clearPointer();
            return true;
        }
        int index = event.findPointerIndex(pointer);
        if (index < 0) return true;
        float radius = getWidth() * .5f;
        x = event.getX(index) / radius - 1;
        y = event.getY(index) / radius - 1;
        int direction = buttons ? Directions.buttons(x, y, movement) : Directions.joystick(x, y, movement);
        if (!buttons || direction != movement) {
            movement = direction;
            keys.move(direction, buttons ? 1 : (float)Math.hypot(x, y));
            invalidate();
        }
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        float r = getWidth() * .5f;
        canvas.translate(r, r);
        paint.setStyle(Paint.Style.FILL);
        if (buttons) {
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(r * .33f);
            for (int i = 0; i < ARROWS.length; ++i) {
                if (i == 4) continue;
                float dx = (i % 3 - 1) * r * 2 / 3;
                float dy = (i / 3 - 1) * r * 2 / 3;
                paint.setColor(movement == Directions.buttons(dx / r, dy / r, 0) ? 0xe244b6a3 : 0x99112436);
                canvas.drawRoundRect(dx - r * .31f, dy - r * .31f, dx + r * .31f, dy + r * .31f,
                        r * .08f, r * .08f, paint);
                paint.setColor(0xffecf8ff);
                canvas.drawText(ARROWS[i], dx, dy + r * .11f, paint);
            }
        } else {
            paint.setColor(0x88112436);
            canvas.drawCircle(0, 0, r, paint);
            paint.setColor(0xb0d5f4ff);
            for (int direction : Directions.SECTORS) {
                if (movement == direction) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(.04f * r);
                    paint.setColor(0xff5ce2c7);
                    float edge = .97f * r;
                    canvas.drawArc(-edge, -edge, edge, edge, -15, 30, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(0xb0d5f4ff);
                } else canvas.drawCircle(.84f * r, 0, r * .045f, paint);
                canvas.rotate(45);
            }
            float factor = .63f * r / Math.max(.63f, (float)Math.hypot(x, y));
            paint.setColor(movement == 0 ? 0xced7e9fa : 0xf55ce2c7);
            canvas.drawCircle(x * factor, y * factor, .32f * r, paint);
        }
    }
}
