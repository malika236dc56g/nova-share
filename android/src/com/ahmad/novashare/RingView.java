package com.ahmad.novashare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Pink progress ring like the Nova Share design. */
public class RingView extends View {
    public int percent = 0;
    public String speed = "";
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public RingView(Context context) {
        super(context);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(w, w);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth(), h = getHeight();
        float stroke = w * 0.075f;
        RectF oval = new RectF(stroke, stroke, w - stroke, h - stroke);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(stroke);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.parseColor("#E6E1F5"));
        canvas.drawArc(oval, -90, 360, false, paint);
        paint.setColor(Color.parseColor("#FF5A76"));
        canvas.drawArc(oval, -90, 360f * percent / 100f, false, paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setFakeBoldText(true);
        paint.setColor(Color.parseColor("#1B1440"));
        paint.setTextSize(w * 0.20f);
        canvas.drawText(percent + "%", w / 2f, h / 2f + w * 0.05f, paint);
        paint.setFakeBoldText(false);
        paint.setColor(Color.parseColor("#7A7396"));
        paint.setTextSize(w * 0.075f);
        canvas.drawText(speed, w / 2f, h / 2f + w * 0.17f, paint);
    }
}
