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
    private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float line;
    private final Directions keys;
    private int pointer = -1, movement;
    private boolean buttons;
    private float x, y;

    ControlPad(Context context, Directions keys) {
        super(context);
        this.keys = keys;
        line = getResources().getDisplayMetrics().density;
        glyph.setTextAlign(Paint.Align.CENTER);
        glyph.setShadowLayer(2 * line, 0, line, SHADOW);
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
        paint.setStrokeWidth(line);
        if (buttons) {
            glyph.setTextSize(r * .33f);
            for (int i = 0; i < ARROWS.length; ++i) {
                if (i == 4) continue;
                float dx = (i % 3 - 1) * r * 2 / 3;
                float dy = (i / 3 - 1) * r * 2 / 3;
                boolean held = movement == Directions.buttons(dx / r, dy / r, 0);
                float half = .29f * r, corner = .16f * r;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(held ? ACTIVE : SURFACE);
                canvas.drawRoundRect(dx - half, dy - half, dx + half, dy + half, corner, corner, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(held ? HIGHLIGHT : BORDER);
                canvas.drawRoundRect(dx - half, dy - half, dx + half, dy + half, corner, corner, paint);
                glyph.setColor(held ? INK : LABEL);
                canvas.drawText(ARROWS[i], dx, dy + r * .11f, glyph);
            }
        } else {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(SURFACE);
            canvas.drawCircle(0, 0, r - line, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(BORDER);
            canvas.drawCircle(0, 0, r - line, paint);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(LABEL);
            for (int direction : Directions.SECTORS) {
                if (movement == direction) {
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setStrokeWidth(.04f * r);
                    paint.setColor(0xffffc66d);
                    float edge = .97f * r;
                    canvas.drawArc(-edge, -edge, edge, edge, -15, 30, false, paint);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(LABEL);
                } else canvas.drawCircle(.84f * r, 0, r * .045f, paint);
                canvas.rotate(45);
            }
            float factor = .63f * r / Math.max(.63f, (float)Math.hypot(x, y));
            paint.setColor(movement == 0 ? 0x80e1efff : ACTIVE);
            canvas.drawCircle(x * factor, y * factor, .32f * r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(line);
            paint.setColor(movement == 0 ? LABEL : HIGHLIGHT);
            canvas.drawCircle(x * factor, y * factor, .32f * r, paint);
        }
    }
}
