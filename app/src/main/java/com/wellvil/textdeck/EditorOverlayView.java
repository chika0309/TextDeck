package com.wellvil.textdeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.view.MotionEvent;
import android.view.View;

/**
 * エディタの前面に重ねる描画レイヤー（v0.3.0 で新設）。タッチは透過する。
 * 現在行の下線（下線モード）と、見えない文字のマーカー（改行／タブ／全角スペース）を描く。
 *
 * EditorEditText と同じ枠（FrameLayout）の中で同じ大きさに重なり、スクロール
 * コンテンツ内に同居するため、座標は Layout の値＋エディタの totalPadding だけで
 * 決まる（スクロール量の加減算は一切しない）。これが v0.2.0 までの
 * 「EditText.onDraw 内で getScrollY() から自前計算」方式との決定的な違いで、
 * スクロール時・IME 表示時にも本文とずれない。
 */
public class EditorOverlayView extends View {
    private EditorEditText editor;
    private final Paint underlinePaint = new Paint();
    private final Paint markTextPaint = new Paint();
    private final Paint markStrokePaint = new Paint();
    private int currentLineMode = 0; // 0=背景 1=下線のみ 2=なし
    private boolean showNewlineMark = false;
    private boolean showTabMark = false;
    private boolean showZenkakuMark = false;

    public EditorOverlayView(Context c) {
        super(c);
        underlinePaint.setStrokeWidth(3f);
        markTextPaint.setAntiAlias(true);
        markStrokePaint.setStyle(Paint.Style.STROKE);
        markStrokePaint.setStrokeWidth(1.5f);
        setClickable(false);
        setFocusable(false);
    }

    public void bind(EditorEditText editor) { this.editor = editor; }

    public void setCurrentLine(int color, int mode) {
        underlinePaint.setColor(color);
        currentLineMode = mode;
        invalidate();
    }

    /** マーカー色は行番号の文字色に準じる（少し薄くする）。 */
    public void setMarkColor(int color) {
        markTextPaint.setColor(color);
        markTextPaint.setAlpha(150);
        markStrokePaint.setColor(color);
        markStrokePaint.setAlpha(150);
        invalidate();
    }

    public void setInvisibleMarks(boolean newline, boolean tab, boolean zenkaku) {
        showNewlineMark = newline;
        showTabMark = tab;
        showZenkakuMark = zenkaku;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (editor == null) return;
        Layout layout = editor.getLayout();
        if (layout == null || layout.getLineCount() == 0) return;
        int padTop = editor.getTotalPaddingTop();
        int padLeft = editor.getTotalPaddingLeft();
        // 現在行の下線
        if (currentLineMode == 1) {
            int sel = editor.getSelectionStart();
            if (sel >= 0) {
                int line = layout.getLineForOffset(Math.min(sel, layout.getText().length()));
                int bottom = padTop + layout.getLineBottom(line);
                canvas.drawLine(0, bottom - 2, getWidth(), bottom - 2, underlinePaint);
            }
        }
        if (!showNewlineMark && !showTabMark && !showZenkakuMark) return;
        Rect clip = canvas.getClipBounds();
        int first = layout.getLineForVertical(Math.max(0, clip.top - padTop));
        int last = layout.getLineForVertical(Math.max(0, clip.bottom - padTop));
        if (last >= layout.getLineCount()) last = layout.getLineCount() - 1;
        if (first < 0) first = 0;
        CharSequence text = editor.getText();
        markTextPaint.setTextSize(editor.getTextSize() * 0.9f);
        markTextPaint.setTypeface(editor.getTypeface());
        for (int i = first; i <= last; i++) {
            int start = layout.getLineStart(i);
            int end = layout.getLineEnd(i);
            int baseline = padTop + layout.getLineBaseline(i);
            int lineTop = padTop + layout.getLineTop(i);
            int lineBottom = padTop + layout.getLineBottom(i);
            for (int off = start; off < end && off < text.length(); off++) {
                char ch = text.charAt(off);
                if (ch == '\n' && showNewlineMark) {
                    float x = padLeft + layout.getPrimaryHorizontal(off);
                    canvas.drawText("↵", x + 2, baseline, markTextPaint);
                } else if (ch == '\t' && showTabMark) {
                    float x = padLeft + layout.getPrimaryHorizontal(off);
                    canvas.drawText("→", x + 2, baseline, markTextPaint);
                } else if (ch == '　' && showZenkakuMark) {
                    float x1 = padLeft + layout.getPrimaryHorizontal(off);
                    float x2 = padLeft + layout.getPrimaryHorizontal(off + 1);
                    if (x2 <= x1) x2 = x1 + editor.getTextSize();
                    canvas.drawRect(x1 + 1, lineTop + 2, x2 - 1, lineBottom - 2, markStrokePaint);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return false; // タッチは透過させ、背後のエディタへ渡す
    }
}
