package com.wellvil.textdeck;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.EditText;

/**
 * 本文の EditText。
 *
 * v0.3.0: 行番号ガター・現在行ハイライト・見えない文字マーカーの描画は、この EditText の
 * onDraw からは完全に分離した（v0.1/v0.2 の onDraw＋getScrollY() 自前計算方式は、実機で
 * スクロール時と IME 表示時に本文と表示位置がずれたため廃止）。
 * 描画は GutterView（行番号）／EditorBackgroundView（現在行の背景）／EditorOverlayView
 * （現在行の下線・マーカー）が担当し、いずれもこの EditText と同じスクロールコンテンツ
 * （ScrollView の中身）の中に同居するため、スクロール量を介さず Layout の座標だけで
 * 位置が一致する。
 */
public class EditorEditText extends EditText {
    public interface SelectionListener { void onSelectionChanged(int selStart, int selEnd); }

    public SelectionListener selectionListener;

    public EditorEditText(Context c) { super(c); }
    public EditorEditText(Context c, AttributeSet a) { super(c, a); }

    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (selectionListener != null) selectionListener.onSelectionChanged(selStart, selEnd);
    }
}
