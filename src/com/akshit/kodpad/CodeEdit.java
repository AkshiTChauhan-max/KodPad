package com.akshit.kodpad;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.util.TypedValue;
import android.widget.EditText;

final class CodeEdit extends EditText {
    boolean showLineNumbers = true;
    int lineOffset = 0;
    int gutterColor = 0xFF0E0E12;
    int lineNumberColor = 0xFF6E6E7A;
    int dividerColor = 0xFF26262F;
    int currentLineColor = 0xFF191922;
    Runnable onSelectionMoved;

    private final Paint gutterPaint = new Paint();
    private final Paint numberPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int[] starts = {0};
    private int cachedGutter = -1;
    private final Rect clip = new Rect();

    CodeEdit(Context c) {
        super(c);
        numberPaint.setTextAlign(Paint.Align.RIGHT);
    }

    void refreshLineStarts() {
        starts = TextOps.lineStarts(getText());
        cachedGutter = -1;
        updatePadding();
    }

    int[] lineStarts() { return starts; }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private int gutterWidth() {
        if (!showLineNumbers) return 0;
        if (cachedGutter >= 0) return cachedGutter;
        int digits = Math.max(2, String.valueOf(starts.length + lineOffset).length());
        numberPaint.setTextSize(getTextSize() * 0.82f);
        cachedGutter = (int) (numberPaint.measureText("8") * digits) + dp(16);
        return cachedGutter;
    }

    void updatePadding() {
        int left = dp(12) + gutterWidth();
        if (getPaddingLeft() != left) {
            setPadding(left, dp(12), dp(12), dp(48));
        }
    }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (onSelectionMoved != null) onSelectionMoved.run();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        Layout layout = getLayout();
        int sx = getScrollX(), sy = getScrollY();

        if (layout != null && layout.getLineCount() > 0) {
            int sel = Math.max(0, Math.min(getSelectionStart(), getText().length()));
            int visual = layout.getLineForOffset(sel);
            gutterPaint.setColor(currentLineColor);
            canvas.drawRect(sx, getTotalPaddingTop() + layout.getLineTop(visual),
                    sx + getWidth(),
                    getTotalPaddingTop() + layout.getLineBottom(visual), gutterPaint);
        }
        super.onDraw(canvas);
        if (!showLineNumbers || layout == null) return;
        canvas.getClipBounds(clip);
        int gw = gutterWidth();
        gutterPaint.setColor(gutterColor);
        canvas.drawRect(sx, clip.top, sx + gw, clip.bottom, gutterPaint);
        gutterPaint.setColor(dividerColor);
        canvas.drawRect(sx + gw, clip.top, sx + gw + 1, clip.bottom, gutterPaint);
        numberPaint.setColor(lineNumberColor);
        numberPaint.setTypeface(getTypeface());
        numberPaint.setTextSize(getTextSize() * 0.82f);
        CharSequence text = getText();
        int first = layout.getLineForVertical(
                Math.max(0, clip.top - getTotalPaddingTop()));
        int last = layout.getLineForVertical(clip.bottom);
        for (int i = first; i <= last && i < layout.getLineCount(); i++) {
            int start = layout.getLineStart(i);

            if (start > 0 && start <= text.length() && text.charAt(start - 1) != '\n') continue;
            int logical = TextOps.lineOf(starts, start);
            float baseline = getTotalPaddingTop() + layout.getLineBaseline(i);
            canvas.drawText(String.valueOf(logical + lineOffset), sx + gw - dp(8), baseline, numberPaint);
        }
    }
}
