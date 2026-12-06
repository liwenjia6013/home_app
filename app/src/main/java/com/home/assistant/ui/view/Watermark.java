package com.home.assistant.ui.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;

/**
 * 证件水印：−30° 斜向平铺、白字 60% 不透明度 + 1px 深色描边、横 150/纵 90 间距，
 * 右下角另加一行小字 `<文案> · <yyyy-MM-dd>`。纯 Canvas，无第三方依赖。
 */
public final class Watermark {
    private Watermark() {
    }

    public static Bitmap apply(Bitmap src, String text, String date, float density) {
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);

        float size = 14f * density;
        float cornerSize = 10.5f * density;
        float strokeW = 1f * density;
        float sx = 150f * density;
        float sy = 90f * density;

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

        // 右下角小字
        String stamp = text + " · " + date;
        Paint corner = new Paint(Paint.ANTI_ALIAS_FLAG);
        corner.setTextSize(cornerSize);
        corner.setColor(0xCCFFFFFF);
        float tw = corner.measureText(stamp);
        c.drawText(stamp, w - tw - 12f * density, h - 12f * density, corner);
        return out;
    }
}
