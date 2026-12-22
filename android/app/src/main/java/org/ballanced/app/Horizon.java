package org.ballanced.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Launcher artwork independent of the imported game files. */
final class Horizon extends View {
    Horizon(Context context) { super(context); }

    @Override protected void onDraw(Canvas canvas) {
        float scale = getHeight() / 500f;
        float width = getWidth() / scale;
        canvas.scale(scale, scale);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 0, 360,
                new int[]{0xff183353, 0xff6599ad, 0xffffcd98}, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, 500, paint);
        paint.setShader(null);
        float x = width * .75f;
        paint.setColor(0xffffe7af);
        canvas.drawCircle(x + 92, 165, 62, paint);

        int[] colors = {0xff8296a0, 0xff496982, 0xff25475f, 0xff122c41};
        Path ridge = new Path();
        for (int i = 0; i < colors.length; ++i) {
            ridge.rewind();
            ridge.moveTo(0, 500);
            for (int j = 0; j < width + 42; j += 42) {
                double peak = 38 * Math.sin(j * .025 + i * 2) + 22 * Math.cos(j * .071 + i);
                ridge.lineTo(j, 243 + 54 * i + (float)peak);
            }
            ridge.lineTo(width, 500);
            paint.setColor(colors[i]);
            canvas.drawPath(ridge, paint);
        }

        canvas.save();
        canvas.translate(x, 286);
        canvas.rotate(-23);
        for (int offset : new int[]{71, 94}) {
            paint.setShader(new LinearGradient(0, offset, 0, offset + 16,
                    new int[]{0xffffe2a2, 0xff8a989f, 0xff14273a, 0xff536d82},
                    new float[]{0, .25f, .8f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(-width, offset, width, offset + 16, paint);
        }
        paint.setShader(new RadialGradient(46, -55, 150,
                new int[]{0xffffefb4, 0xffffb449, 0xffba502b, 0xff401e30},
                new float[]{0, .35f, .68f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(0, 0, 81, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(0x85ffeec2);
        canvas.drawCircle(0, 0, 81, paint);
        canvas.rotate(-18);
        canvas.drawOval(-40, -81, 40, 81, paint);
        canvas.drawOval(-81, -26, 81, 26, paint);
        canvas.restore();

        paint.setStyle(Paint.Style.FILL);
        paint.setAlpha(255);
        paint.setShader(new LinearGradient(0, 0, width, 0,
                new int[]{0xff0b1728, 0xf00b192c, 0x000b192c},
                new float[]{0, .32f, Math.min(1, Math.max(.69f, 480 / width))}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, width, 500, paint);
    }
}
