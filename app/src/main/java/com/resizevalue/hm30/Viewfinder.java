package com.resizevalue.hm30;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

final class Viewfinder extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RadialGradient light;

    Viewfinder(Context context) {
        super(context);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        light = new RadialGradient(w / 2f, h * .43f, w * .61f, 0xff183839, 0xff0f1922, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        float d = getResources().getDisplayMetrics().density;
        ink.setShader(light);
        ink.setStyle(Paint.Style.FILL);
        c.drawRect(0, 0, w, h, ink);
        ink.setShader(null);
        ink.setColor(0x2258bba8);
        for (float x = w / 2f % (16*d); x < w; x += 16*d)
            for (float y = h / 2f % (16*d); y < h; y += 16*d)
                c.drawCircle(x, y, d * .72f, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setColor(0x7759c8b9);
        ink.setStrokeWidth(1.6f*d);
        for (int sx = 1; sx >= -1; sx -= 2) for (int sy = 1; sy >= -1; sy -= 2) {
            float x = sx > 0 ? 17*d : w - 17*d;
            float y = sy > 0 ? 17*d : h - 17*d;
            c.drawLine(x, y, x + sx*15*d, y, ink);
            c.drawLine(x, y, x, y + sy*15*d, ink);
        }
        c.translate(w*.5f, h*.41f);
        d = Math.min(d, h / 172f);
        c.scale(d, d);
        ink.setStrokeWidth(1);
        ink.setColor(0x3055ddbe);
        c.drawCircle(0, 0, 56, ink);
        c.drawCircle(0, 0, 43, ink);
        ink.setColor(0xff112129);
        ink.setStyle(Paint.Style.FILL);
        c.drawCircle(0, 0, 32, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(2.5f);
        ink.setColor(0xff63e9c3);
        c.drawCircle(0, 0, 30, ink);
        ink.setColor(0xff327f77);
        c.drawCircle(0, 0, 23, ink);
        ink.setStrokeWidth(1.5f);
        for (int i = 0; i < 36; i++) {
            ink.setColor(i%9 == 0 ? 0xff63e9c3 : 0x555fb5a6);
            c.drawLine(0, 36, 0, i%9 == 0 ? 42 : 38, ink);
            c.rotate(10);
        }
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(0xff64dfbc);
        c.drawCircle(0, 0, 13, ink);
        ink.setColor(0xffe6fff7);
        c.drawCircle(9, -9, 5, ink);
    }
}
