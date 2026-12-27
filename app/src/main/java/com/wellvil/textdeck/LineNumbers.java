package com.wellvil.textdeck;

/**
 * 視覚行（レイアウト行）→ 論理行番号の対応を計算する純粋関数。
 * Android のクラスに依存しないため、JVM 上で単体検証できる。
 *
 * 正しさの考え方:
 * - 視覚行の開始オフセット visualLineStarts は昇順であること（Layout の仕様どおり）。
 * - テキストを先頭から1回だけ走査し、'\n' を数えながら論理行番号を進める。
 *   走査位置 scanned は単調にしか進まないので、各文字は最大1回だけ調べる（全体で O(文字数+行数)）。
 * - 視覚行が論理行の先頭である条件は「開始オフセットが 0」または「直前の文字が '\n'」。
 *   その場合の論理行番号は「開始オフセットより前にある '\n' の個数 + 1」に等しい。
 * - 折り返しの継続行は上記条件を満たさないため 0 を返す（呼び出し側は番号を描かない）。
 */
public final class LineNumbers {
    private LineNumbers() {}

    /**
     * @param text             テキスト全体
     * @param visualLineStarts 各視覚行の開始オフセット（昇順、長さ=視覚行数）
     * @return 各視覚行の論理行番号（1始まり）。折り返し継続行は 0。
     */
    public static int[] compute(CharSequence text, int[] visualLineStarts) {
        int[] result = new int[visualLineStarts.length];
        int logical = 1;   // scanned 位置までに確定した論理行番号
        int scanned = 0;   // ここまで '\n' を数え終えたオフセット
        int len = text.length();
        for (int v = 0; v < visualLineStarts.length; v++) {
            int start = visualLineStarts[v];
            if (start > len) start = len;
            // [scanned, start) の '\n' を数えて論理行番号を進める（走査は1回だけ）
            for (int i = scanned; i < start; i++) {
                if (text.charAt(i) == '\n') logical++;
            }
            if (start > scanned) scanned = start;
            boolean isLogicalStart = (start == 0)
                    || (start > 0 && text.charAt(start - 1) == '\n');
            result[v] = isLogicalStart ? logical : 0;
        }
        return result;
    }
}
