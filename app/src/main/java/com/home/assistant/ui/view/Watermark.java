package com.home.assistant.ui.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * 证件水印：−30° 斜向平铺、白字 60% 不透明度 + 0.8dp 深色描边、横 110/纵 60 间距。
 * 纯 Canvas，无第三方依赖；不再在右下角另加横向文字。
 */
public final class Watermark {
    private Watermark() {
    }

    public static Bitmap apply(Bitmap src, String text, float density) {
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);

        float size = 10f * density;
        float strokeW = 0.8f * density;
        float sx = 110f * density;
        float sy = 60f * density;

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setTextSize(size);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(strokeW);
        stroke.setColor(0x66000000); // 深色描边

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setTextSize(size);
        fill.setColor(0x99FFFFFF); // 白 60%

        int w = out.getWidth();
        int h = out.getHeight();
        c.save();
        c.rotate(-30f, w / 2f, h / 2f);
        for (float y = -h; y < h + sy; y += sy) {
            for (float x = -w; x < w + sx; x += sx) {
                c.drawText(text, x, y, stroke);
                c.drawText(text, x, y, fill);
            }
        }
        c.restore();
        return out;
    }
}
