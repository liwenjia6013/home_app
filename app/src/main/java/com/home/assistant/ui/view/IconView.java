package com.home.assistant.ui.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

public class IconView extends View {
    private final String name;
    private int tint;
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();

    public IconView(Context c, String name, int tint, int sizePx) {
        super(c);
        this.name = name;
        this.tint = tint;
        setLayoutParams(new android.widget.LinearLayout.LayoutParams(sizePx, sizePx));
    }

    public void setTint(int color) {
        tint = color;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float s = Math.min(getWidth(), getHeight()) / 24f;
        canvas.save();
        canvas.translate((getWidth() - 24f * s) / 2f, (getHeight() - 24f * s) / 2f);
        canvas.scale(s, s);

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.5f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        stroke.setColor(tint);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(tint);

        path.reset();
        boolean filled = false;
        switch (name) {
            case "folder":
                path.moveTo(3.2f, 9.2f);
                path.lineTo(9.0f, 9.2f);
                path.lineTo(11.2f, 6.6f);
                path.lineTo(20.8f, 6.6f);
                path.lineTo(20.8f, 18.4f);
                path.lineTo(3.2f, 18.4f);
                path.close();
                break;
            case "bell":
                path.moveTo(12f, 3.6f);
                path.cubicTo(8.4f, 3.6f, 5.6f, 6.6f, 5.6f, 10.2f);
                path.lineTo(5.6f, 14.4f);
                path.lineTo(3.6f, 18.2f);
                path.lineTo(20.4f, 18.2f);
                path.lineTo(18.4f, 14.4f);
                path.lineTo(18.4f, 10.2f);
                path.cubicTo(18.4f, 6.6f, 15.6f, 3.6f, 12f, 3.6f);
                path.close();
                path.moveTo(9.9f, 20.9f);
                path.quadTo(12f, 22.6f, 14.1f, 20.9f);
                break;
            case "people":
                path.addCircle(9.1f, 8.7f, 3.1f, Path.Direction.CW);
                path.moveTo(3.3f, 20.2f);
                path.cubicTo(3.3f, 16.3f, 5.9f, 14.1f, 9.1f, 14.1f);
                path.cubicTo(12.3f, 14.1f, 14.9f, 16.3f, 14.9f, 20.2f);
                path.addCircle(17.3f, 9.4f, 2.4f, Path.Direction.CW);
                path.moveTo(16.5f, 14.6f);
                path.cubicTo(19.3f, 15.0f, 20.8f, 17.2f, 20.8f, 20.2f);
                break;
            case "settings":
                path.moveTo(3.4f, 8.4f);
                path.lineTo(7.0f, 8.4f);
                path.moveTo(10.8f, 8.4f);
                path.lineTo(20.6f, 8.4f);
                path.addCircle(8.9f, 8.4f, 2.0f, Path.Direction.CW);
                path.moveTo(3.4f, 15.6f);
                path.lineTo(13.2f, 15.6f);
                path.moveTo(17.0f, 15.6f);
                path.lineTo(20.6f, 15.6f);
                path.addCircle(15.1f, 15.6f, 2.0f, Path.Direction.CW);
                break;
            case "back":
                path.moveTo(14.6f, 4.6f);
                path.lineTo(7.0f, 12f);
                path.lineTo(14.6f, 19.4f);
                break;
            case "chev":
                path.moveTo(9.4f, 5.2f);
                path.lineTo(16.2f, 12f);
                path.lineTo(9.4f, 18.8f);
                break;
            case "chevDown":
                path.moveTo(5.4f, 9.3f);
                path.lineTo(12f, 15.9f);
                path.lineTo(18.6f, 9.3f);
                break;
            case "plus":
                path.moveTo(12f, 5.4f);
                path.lineTo(12f, 18.6f);
                path.moveTo(5.4f, 12f);
                path.lineTo(18.6f, 12f);
                break;
            case "x":
                path.moveTo(6.5f, 6.5f);
                path.lineTo(17.5f, 17.5f);
                path.moveTo(17.5f, 6.5f);
                path.lineTo(6.5f, 17.5f);
                break;
            case "copy":
                rect.set(8.6f, 8.6f, 20.4f, 20.4f);

                path.addRoundRect(rect, 2.6f, 2.6f, Path.Direction.CW);
                path.moveTo(15.6f, 5.8f);
                path.lineTo(5.8f, 5.8f);
                path.lineTo(5.8f, 15.6f);
                break;
            case "pin":
                path.moveTo(6.2f, 3.8f);
                path.lineTo(17.8f, 3.8f);
                path.lineTo(17.8f, 20.4f);
                path.lineTo(12f, 16.0f);
                path.lineTo(6.2f, 20.4f);
                path.close();
                break;
            case "file":
                path.moveTo(6.4f, 3.4f);
                path.lineTo(14.2f, 3.4f);
                path.lineTo(19.4f, 8.6f);
                path.lineTo(19.4f, 20.6f);
                path.lineTo(6.4f, 20.6f);
                path.close();
                path.moveTo(14.2f, 3.4f);
                path.lineTo(14.2f, 8.6f);
                path.lineTo(19.4f, 8.6f);
                break;
            case "upload":
                path.moveTo(12f, 15.4f);
                path.lineTo(12f, 4.4f);
                path.moveTo(7.2f, 9.1f);
                path.lineTo(12f, 4.3f);
                path.lineTo(16.8f, 9.1f);
                path.moveTo(4.6f, 15.2f);
                path.lineTo(4.6f, 19.2f);
                path.quadTo(4.6f, 20.5f, 5.9f, 20.5f);
                path.lineTo(18.1f, 20.5f);
                path.quadTo(19.4f, 20.5f, 19.4f, 19.2f);
                path.lineTo(19.4f, 15.2f);
                break;
            case "download":
                path.moveTo(12f, 4.4f);
                path.lineTo(12f, 15.4f);
                path.moveTo(7.2f, 10.7f);
                path.lineTo(12f, 15.5f);
                path.lineTo(16.8f, 10.7f);
                path.moveTo(4.6f, 15.2f);
                path.lineTo(4.6f, 19.2f);
                path.quadTo(4.6f, 20.5f, 5.9f, 20.5f);
                path.lineTo(18.1f, 20.5f);
                path.quadTo(19.4f, 20.5f, 19.4f, 19.2f);
                path.lineTo(19.4f, 15.2f);
                break;
            case "calendar":
                rect.set(3.6f, 5.6f, 20.4f, 20.4f);

                path.addRoundRect(rect, 2.6f, 2.6f, Path.Direction.CW);
                path.moveTo(3.6f, 10.2f);
                path.lineTo(20.4f, 10.2f);
                path.moveTo(8.2f, 3.4f);
                path.lineTo(8.2f, 7.4f);
                path.moveTo(15.8f, 3.4f);
                path.lineTo(15.8f, 7.4f);
                break;
            case "lock":
                rect.set(5.0f, 11.0f, 19.0f, 20.6f);

                path.addRoundRect(rect, 2.6f, 2.6f, Path.Direction.CW);
                path.moveTo(8.5f, 11.0f);
                path.lineTo(8.5f, 8.6f);
                path.cubicTo(8.5f, 6.0f, 10.1f, 4.4f, 12.0f, 4.4f);
                path.cubicTo(13.9f, 4.4f, 15.5f, 6.0f, 15.5f, 8.6f);
                path.lineTo(15.5f, 11.0f);
                break;
            case "cloud":
                path.moveTo(7.4f, 18.2f);
                path.cubicTo(4.6f, 18.2f, 3.0f, 15.2f, 4.6f, 12.8f);
                path.cubicTo(5.6f, 10.8f, 8.0f, 10.2f, 9.6f, 11.2f);
                path.cubicTo(10.1f, 7.7f, 15.0f, 6.7f, 16.6f, 10.2f);
                path.cubicTo(19.5f, 10.2f, 20.6f, 14.0f, 18.6f, 16.5f);
                path.cubicTo(17.7f, 17.6f, 16.8f, 18.2f, 15.4f, 18.2f);
                path.close();
                break;
            case "shield":
                path.moveTo(12f, 3.4f);
                path.lineTo(19.4f, 6.4f);
                path.lineTo(19.4f, 11.4f);
                path.quadTo(19.4f, 17.0f, 12f, 20.6f);
                path.quadTo(4.6f, 17.0f, 4.6f, 11.4f);
                path.lineTo(4.6f, 6.4f);
                path.close();
                break;
            case "info":
                path.addCircle(12f, 12f, 8.6f, Path.Direction.CW);
                path.moveTo(12f, 11.2f);
                path.lineTo(12f, 16.6f);
                path.moveTo(12f, 7.8f);
                path.lineTo(12f, 8.0f);
                break;
            case "share":
                path.addCircle(6.3f, 12f, 2.3f, Path.Direction.CW);
                path.addCircle(17.6f, 6.4f, 2.3f, Path.Direction.CW);
                path.addCircle(17.6f, 17.6f, 2.3f, Path.Direction.CW);
                path.moveTo(8.4f, 10.8f);
                path.lineTo(15.5f, 7.5f);
                path.moveTo(8.4f, 13.2f);
                path.lineTo(15.5f, 16.5f);
                break;
            case "trash":
                path.moveTo(4.4f, 7.0f);
                path.lineTo(19.6f, 7.0f);
                path.moveTo(9.4f, 7.0f);
                path.lineTo(9.4f, 4.6f);
                path.lineTo(14.6f, 4.6f);
                path.lineTo(14.6f, 7.0f);
                path.moveTo(6.4f, 7.0f);
                path.lineTo(7.4f, 19.6f);
                path.quadTo(7.5f, 20.6f, 8.5f, 20.6f);
                path.lineTo(15.5f, 20.6f);
                path.quadTo(16.5f, 20.6f, 16.6f, 19.6f);
                path.lineTo(17.6f, 7.0f);
                break;
            case "check":
                path.moveTo(5.0f, 12.6f);
                path.lineTo(9.8f, 17.4f);
                path.lineTo(19.0f, 7.0f);
                break;
            case "camera":
                rect.set(3.0f, 7.0f, 21.0f, 20.0f);

                path.addRoundRect(rect, 2.8f, 2.8f, Path.Direction.CW);
                path.addCircle(12f, 13.4f, 3.4f, Path.Direction.CW);
                path.moveTo(8.4f, 7.0f);
                path.lineTo(9.6f, 4.6f);
                path.lineTo(14.4f, 4.6f);
                path.lineTo(15.6f, 7.0f);
                break;
            case "image":
                rect.set(3.2f, 5.4f, 20.8f, 18.8f);

                path.addRoundRect(rect, 2.6f, 2.6f, Path.Direction.CW);
                path.addCircle(8.4f, 10.2f, 1.9f, Path.Direction.CW);
                path.moveTo(4.2f, 17.4f);
                path.lineTo(9.6f, 12.2f);
                path.lineTo(13.6f, 16.2f);
                path.lineTo(16.4f, 13.2f);
                path.lineTo(20.0f, 17.0f);
                break;
            case "edit":
                path.moveTo(4.4f, 19.6f);
                path.lineTo(5.4f, 15.4f);
                path.lineTo(15.8f, 5.0f);
                path.lineTo(19.0f, 8.2f);
                path.lineTo(8.6f, 18.6f);
                path.close();
                path.moveTo(14.2f, 6.6f);
                path.lineTo(17.4f, 9.8f);
                break;
            case "logout":
                path.moveTo(13.6f, 4.4f);
                path.lineTo(5.4f, 4.4f);
                path.lineTo(5.4f, 19.6f);
                path.lineTo(13.6f, 19.6f);
                path.moveTo(10.4f, 12.0f);
                path.lineTo(20.6f, 12.0f);
                path.moveTo(17.2f, 8.6f);
                path.lineTo(20.6f, 12.0f);
                path.lineTo(17.2f, 15.4f);
                break;
            case "chart":
                path.moveTo(4.2f, 19.6f);
                path.lineTo(19.8f, 19.6f);
                path.moveTo(7.6f, 19.6f);
                path.lineTo(7.6f, 12.4f);
                path.moveTo(12f, 19.6f);
                path.lineTo(12f, 7.0f);
                path.moveTo(16.4f, 19.6f);
                path.lineTo(16.4f, 10.2f);
                break;
            case "home":
                path.moveTo(4.0f, 11.0f);
                path.lineTo(12f, 4.0f);
                path.lineTo(20.0f, 11.0f);
                path.lineTo(20.0f, 20.0f);
                path.lineTo(4.0f, 20.0f);
                path.close();
                break;
            case "search":
                path.addCircle(10.8f, 10.8f, 6.4f, Path.Direction.CW);
                path.moveTo(15.6f, 15.6f);
                path.lineTo(20.4f, 20.4f);
                break;
            case "clock":
                path.addCircle(12f, 12f, 8.6f, Path.Direction.CW);
                path.moveTo(12f, 7.4f);
                path.lineTo(12f, 12f);
                path.lineTo(15.4f, 14.2f);
                break;
            case "receipt":
                path.moveTo(6.0f, 3.6f);
                path.lineTo(18.0f, 3.6f);
                path.lineTo(18.0f, 20.4f);
                path.lineTo(15.0f, 18.4f);
                path.lineTo(12.0f, 20.4f);
                path.lineTo(9.0f, 18.4f);
                path.lineTo(6.0f, 20.4f);
                path.close();
                path.moveTo(9.2f, 8.6f);
                path.lineTo(14.8f, 8.6f);
                path.moveTo(9.2f, 12.4f);
                path.lineTo(14.8f, 12.4f);
                break;
            case "wallet":
                rect.set(3.2f, 6.0f, 20.8f, 19.0f);

                path.addRoundRect(rect, 3.0f, 3.0f, Path.Direction.CW);
                path.moveTo(3.2f, 10.4f);
                path.lineTo(20.8f, 10.4f);
                break;
            case "database":
                // 圆柱（数据库）：顶椭圆 + 两侧竖线 + 底部弧
                rect.set(5f, 3.8f, 19f, 6.6f);
                path.addOval(rect, Path.Direction.CW);
                path.moveTo(5f, 5.2f);
                path.lineTo(5f, 18.2f);
                path.moveTo(19f, 5.2f);
                path.lineTo(19f, 18.2f);
                path.moveTo(5f, 18.2f);
                path.cubicTo(8f, 20.8f, 16f, 20.8f, 19f, 18.2f);
                break;
            case "sync":
                // 环形双箭头（同步）：近整圆弧 + 两端箭头
                rect.set(4.2f, 4.2f, 19.8f, 19.8f);
                path.addArc(rect, -50f, 280f);
                path.moveTo(19.4f, 6.0f);
                path.lineTo(17.4f, 3.4f);
                path.lineTo(20.4f, 3.6f);
                path.moveTo(4.6f, 18.0f);
                path.lineTo(6.6f, 20.6f);
                path.lineTo(3.6f, 20.4f);
                break;
            case "dot":
                path.addCircle(12f, 12f, 3.4f, Path.Direction.CW);
                filled = true;
                break;
            default:
                path.addCircle(12f, 12f, 8f, Path.Direction.CW);
                break;
        }
        canvas.drawPath(path, filled ? fill : stroke);
        canvas.restore();
    }
}
