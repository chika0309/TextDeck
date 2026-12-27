package com.wellvil.textdeck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.text.Layout;
import android.view.View;

/**
 * 行番号ガター（v0.3.0 で新設）。
 *
 * エディタ（EditorEditText）の左隣に置かれる独立した View で、エディタと同じ
 * スクロールコンテンツ（ScrollView の中身）の中に同居する。そのためスクロールしても
 * ガターと本文は親のスクロールで一緒に動き、描画位置にスクロール量の計算が要らない。
 * 縦位置はエディタの Layout から直接取る:
 *   y = editor.getTotalPaddingTop() + layout.getLineBaseline(visualLine)
 * ガターの上端はエディタの上端と揃っている（同じ行に横並び）ため、これだけで本文と一致する。
 *
 * 論理行番号の計算は LineNumbers.compute（単体テスト合格済み）をそのまま使う。
 * 計算結果はキャッシュし、テキスト変更・レイアウト変更のときだけ再計算する。
 */
public class GutterView extends View {
    private EditorEditText editor;
    private boolean showNumbers = true;
    private final Paint bgPaint = new Paint();
    private final Paint textPaint = new Paint();
    private int[] numbersCache;
    private boolean numbersDirty = true;

    public GutterView(Context c) {
        super(c);
        textPaint.setAntiAlias(true);
    }

    public void bind(EditorEditText editor) { this.editor = editor; }

    public void setColors(int bg, int text) {
        bgPaint.setColor(bg);
        textPaint.setColor(text);
        invalidate();
    }

    public void setShowNumbers(boolean show) {
        showNumbers = show;
        invalidate();
    }

    /** テキストが変わったら呼ぶ。行番号対応の再計算を次回描画で行う。 */
    public void markNumbersDirty() {
        numbersDirty = true;
        invalidate();
    }

    private int[] numbers(Layout layout) {
        int lineCount = layout.getLineCount();
        if (!numbersDirty && numbersCache != null && numbersCache.length == lineCount) {
            return numbersCache;
        }
        int[] starts = new int[lineCount];
        for (int i = 0; i < lineCount; i++) starts[i] = layout.getLineStart(i);
        numbersCache = LineNumbers.compute(editor.getText(), starts);
        numbersDirty = false;
        return numbersCache;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (editor == null) return;
        // ガター背景は表示範囲（クリップ）だけ塗ればよい（スクロールで再描画される）
        canvas.drawRect(canvas.getClipBounds(), bgPaint);
        if (!showNumbers) return;
        Layout layout = editor.getLayout();
        if (layout == null || layout.getLineCount() == 0) return;
        int padTop = editor.getTotalPaddingTop();
        Rect clip = canvas.getClipBounds();
        int first = layout.getLineForVertical(Math.max(0, clip.top - padTop));
        int last = layout.getLineForVertical(Math.max(0, clip.bottom - padTop));
        if (last >= layout.getLineCount()) last = layout.getLineCount() - 1;
        if (first < 0) first = 0;
        int[] numbers = numbers(layout);
        textPaint.setTextSize(editor.getTextSize() * 0.85f);
        textPaint.setTypeface(editor.getTypeface());
        float rightMargin = 6 * getResources().getDisplayMetrics().density;
        for (int i = first; i <= last; i++) {
            int logical = (i < numbers.length) ? numbers[i] : 0;
            if (logical == 0) continue; // 折り返し継続行には番号を出さない
            int baseline = padTop + layout.getLineBaseline(i);
            String num = String.valueOf(logical);
            float w = textPaint.measureText(num);
            canvas.drawText(num, getWidth() - w - rightMargin, baseline, textPaint);
        }
    }
}
