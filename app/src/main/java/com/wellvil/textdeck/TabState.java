package com.wellvil.textdeck;

import android.net.Uri;

import java.util.ArrayDeque;
import java.util.Deque;

public class TabState {
    public Uri uri; // null = 未保存の新規
    public String displayName = "無題.txt";
    public String text = "";
    public String charsetName = "UTF-8";
    public boolean bom = false;
    public String newline = "LF";
    public String language = "auto"; // auto / plain / html / php / js / py / json / md / css
    public boolean dirty = false;
    public boolean readOnly = false;
    public boolean restoredDraft = false; // セッション復元でスナップショット本文から戻したタブ（v0.4.0）
    public int selection = 0;
    public int scrollY = 0;
    public int scrollX = 0; // 横スクロール位置（v0.3.0: 親 HorizontalScrollView の位置）
    public byte[] rawBytes; // 開き直し用に保持（最大でも読み取り専用上限付近まで）
    public int diskHash = 0; // 読み込み／保存時点のディスク内容ハッシュ（外部変更検知）
    public boolean hasDiskHash = false;
    public String treeUriString; // フォルダ経由で開いた場合のツリーURI
    public String parentDocId; // フォルダ経由の場合の親ドキュメントID
    public Deque<String> undoStack = new ArrayDeque<>();
    public Deque<String> redoStack = new ArrayDeque<>();

    public String effectiveLanguage() {
        if (!"auto".equals(language)) return language;
        String n = displayName.toLowerCase();
        int dot = n.lastIndexOf('.');
        if (dot < 0) return "plain";
        String ext = n.substring(dot + 1);
        switch (ext) {
            case "html": case "htm": case "xhtml": return "html";
            case "php": return "php";
            case "js": case "mjs": case "ts": return "js";
            case "py": return "py";
            case "json": return "json";
            case "md": case "markdown": return "md";
            case "css": case "scss": return "css";
            default: return "plain";
        }
    }
}
