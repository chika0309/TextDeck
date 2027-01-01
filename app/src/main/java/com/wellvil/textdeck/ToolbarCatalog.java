package com.wellvil.textdeck;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * ツールバーに置けるアクションのカタログ（v0.7.0 ツールバーのカスタマイズ化）。
 * MainActivity（ツールバーの描画・実行）と ToolbarCustomizeActivity（並びの編集）で共有する。
 * グリフは既存の絵文字／記号の流儀、名前はツールチップと contentDescription に使う日本語名。
 */
public final class ToolbarCatalog {
    private ToolbarCatalog() {}

    /** セパレーターのキー。通常アクションと違い、複数配置できる。 */
    public static final String SEP = "sep";

    /** 容量計算の換算幅: アイコン1個 = 40dp、セパレーター1個 = 14dp。 */
    public static final int ICON_WIDTH_DP = 40;
    public static final int SEP_WIDTH_DP = 14;

    public static final class Item {
        public final String key;
        public final String glyph;
        public final String name;
        Item(String key, String glyph, String name) {
            this.key = key;
            this.glyph = glyph;
            this.name = name;
        }
    }

    /** カタログ全体（追加一覧の表示順）。セパレーターは含めない（別枠で扱う）。 */
    public static final List<Item> CATALOG = Arrays.asList(
            new Item("new", "📄", "新規"),
            new Item("open", "📂", "開く"),
            new Item("save", "💾", "保存"),
            new Item("saveAs", "📑", "名前を付けて保存"),
            new Item("undo", "↩", "元に戻す"),
            new Item("redo", "↪", "やり直し"),
            new Item("search", "🔍", "検索・置換"),
            new Item("goto", "↕", "行へ移動"),
            new Item("settings", "⚙", "設定"),
            new Item("close", "✕", "タブを閉じる"),
            new Item("prevTab", "◀", "前のタブ"),
            new Item("nextTab", "▶", "次のタブ"),
            new Item("charset", "🔤", "文字コード"),
            new Item("newline", "⏎", "改行コード"),
            new Item("language", "Aa", "言語切替"),
            new Item("wrap", "↵", "折り返し切替"),
            new Item("lineNumbers", "#", "行番号切替"),
            new Item("fontUp", "A+", "フォント大"),
            new Item("fontDown", "A-", "フォント小"),
            new Item("goTop", "⤒", "先頭へ"),
            new Item("goBottom", "⤓", "末尾へ"),
            new Item("selectAll", "▣", "すべて選択"),
            new Item("copy", "⧉", "コピー"),
            new Item("cut", "✂", "切り取り"),
            new Item("paste", "📋", "貼り付け"),
            new Item("insertDate", "📅", "日時を挿入")
    );

    public static final Item SEP_ITEM = new Item(SEP, "│", "セパレーター");

    /** 未保存時のデフォルト配置（〜v0.6.1 の固定9アイコン）。 */
    public static final List<String> DEFAULT_LAYOUT = Arrays.asList(
            "new", "open", "save", "saveAs", "undo", "redo", "search", "goto", "settings");

    public static Item itemFor(String key) {
        if (SEP.equals(key)) return SEP_ITEM;
        for (Item it : CATALOG) if (it.key.equals(key)) return it;
        return null;
    }

    public static boolean isValid(String key) {
        return key != null && itemFor(key) != null;
    }

    /** 並び全体の使用幅（dp）。アイコン×40＋セパレーター×14。 */
    public static int usedWidthDp(List<String> layout) {
        int w = 0;
        for (String k : layout) w += SEP.equals(k) ? SEP_WIDTH_DP : ICON_WIDTH_DP;
        return w;
    }

    /**
     * 保存文字列（カンマ区切りキー列）を検証して並びに戻す。
     * 不正なキーは除去し、セパレーター以外の重複も除去する。
     */
    public static List<String> sanitize(List<String> in) {
        List<String> out = new ArrayList<>();
        for (String k : in) {
            if (!isValid(k)) continue;
            if (!SEP.equals(k) && out.contains(k)) continue;
            out.add(k);
        }
        return out;
    }

    public static List<String> parse(String csv) {
        List<String> raw = new ArrayList<>();
        if (csv != null && !csv.isEmpty()) {
            for (String k : csv.split(",")) raw.add(k.trim());
        }
        return sanitize(raw);
    }

    public static String join(List<String> layout) {
        StringBuilder sb = new StringBuilder();
        for (String k : layout) {
            if (sb.length() > 0) sb.append(',');
            sb.append(k);
        }
        return sb.toString();
    }
}
