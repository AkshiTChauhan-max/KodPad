package com.akshit.kodpad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

final class MinimapView extends View {
    int barColor = 0xFF3A3A46;
    int viewColor = 0xFF2DD4BF;
    int[] lineLengths = new int[0];
    float viewTop;
    float viewHeight = 1f;
    Runnable onScrub;
    float scrubFraction;

    private final Paint paint = new Paint();

    MinimapView(Context context) {
        super(context);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (lineLengths.length == 0 || height == 0) return;
        paint.setColor(barColor);
        float step = Math.max(2f, (float) height / lineLengths.length);
        int max = 1;
        for (int length : lineLengths) max = Math.max(max, length);
        for (int i = 0; i < lineLengths.length; i++) {
            float y = i * step;
            if (y > height) break;
            float length = 4f + (width - 10f) * lineLengths[i] / max;
            canvas.drawRect(4f, y, 4f + length, y + Math.max(1f, step - 1f), paint);
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(viewColor);
        float top = viewTop * height;
        float bottom = Math.min(height, top + viewHeight * height);
        canvas.drawRect(1f, top, width - 1f, Math.max(top + 24f, bottom), paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_DOWN
                || event.getAction() == MotionEvent.ACTION_MOVE) {
            scrubFraction = Math.max(0f, Math.min(1f, event.getY() / getHeight()));
            if (onScrub != null) onScrub.run();
            return true;
        }
        return super.onTouchEvent(event);
    }
}
