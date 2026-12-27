package com.wellvil.textdeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.view.View;

/**
 * エディタの背後に置く描画レイヤー（v0.3.0 で新設）。
 * 本文の背景色と、現在行ハイライト（背景色モード）を描く。
 * エディタ本体の背景は透明にし、この View が EditorEditText と同じ枠
 * （FrameLayout）の中で同じ大きさに重なる。スクロールコンテンツ内に同居するため、
 * 座標は Layout の値＋エディタの totalPadding だけで決まり、スクロール量は不要。
 */
public class EditorBackgroundView extends View {
    private EditorEditText editor;
    private final Paint bgPaint = new Paint();
    private final Paint currentLinePaint = new Paint();
    private int currentLineMode = 0; // 0=背景 1=下線のみ 2=なし

    public EditorBackgroundView(Context c) { super(c); }

    public void bind(EditorEditText editor) { this.editor = editor; }

    public void setColors(int bg, int currentLine) {
        bgPaint.setColor(bg);
        currentLinePaint.setColor(currentLine);
        invalidate();
    }

    public void setCurrentLineMode(int mode) {
        currentLineMode = mode;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(canvas.getClipBounds(), bgPaint);
        if (editor == null || currentLineMode != 0) return;
        Layout layout = editor.getLayout();
        if (layout == null) return;
        int sel = editor.getSelectionStart();
        if (sel < 0) return;
        int line = layout.getLineForOffset(Math.min(sel, layout.getText().length()));
        int padTop = editor.getTotalPaddingTop();
        int top = padTop + layout.getLineTop(line);
        int bottom = padTop + layout.getLineBottom(line);
        canvas.drawRect(0, top, getWidth(), bottom, currentLinePaint);
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent event) {
        return false; // タッチは透過させ、背後のエディタへ渡す
    }
}
