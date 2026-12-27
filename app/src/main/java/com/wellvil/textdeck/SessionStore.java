package com.wellvil.textdeck;

import android.content.Context;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * セッション（開いているタブ一式）の保存／復元（v0.4.0）。
 *
 * 保存先はアプリ内 files/session/session.json（JSON形式、外部ライブラリなし）。
 * タブごとに URI・表示名・文字コード・BOM・改行コード・言語・読み取り専用・
 * 未保存フラグ・カーソル位置・スクロール位置・diskHash・ツリー情報と、
 * 本文スナップショットを保存する。
 * 読み取り専用タブ（5MB超）は本文を保存せず、復元時に URI から開き直す。
 */
public final class SessionStore {
    private SessionStore() {}

    /** 復元用に読み出したタブ1件分のデータ。 */
    public static class Entry {
        public String uri;            // null = 無題タブ
        public String displayName;
        public String charsetName;
        public boolean bom;
        public String newline;
        public String language;
        public boolean readOnly;
        public boolean dirty;
        public int selection;
        public int scrollX;
        public int scrollY;
        public boolean hasDiskHash;
        public int diskHash;
        public String treeUriString;
        public String parentDocId;
        public String text;           // 本文スナップショット（読み取り専用タブは null）
        public boolean hasText;
    }

    public static class Data {
        public int active = 0;
        public final List<Entry> tabs = new ArrayList<>();
    }

    private static File sessionFile(Context c) {
        File dir = new File(c.getFilesDir(), "session");
        return new File(dir, "session.json");
    }

    /** 現在のタブ一覧を保存する。失敗しても呼び出し側の動作は止めない。 */
    public static void save(Context c, List<TabState> tabs, int active) {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("active", active);
            JSONArray arr = new JSONArray();
            for (TabState t : tabs) {
                JSONObject o = new JSONObject();
                o.put("uri", t.uri != null ? t.uri.toString() : JSONObject.NULL);
                o.put("displayName", t.displayName);
                o.put("charsetName", t.charsetName);
                o.put("bom", t.bom);
                o.put("newline", t.newline);
                o.put("language", t.language);
                o.put("readOnly", t.readOnly);
                o.put("dirty", t.dirty);
                o.put("selection", t.selection);
                o.put("scrollX", t.scrollX);
                o.put("scrollY", t.scrollY);
                o.put("hasDiskHash", t.hasDiskHash);
                o.put("diskHash", t.diskHash);
                o.put("treeUriString", t.treeUriString != null ? t.treeUriString : JSONObject.NULL);
                o.put("parentDocId", t.parentDocId != null ? t.parentDocId : JSONObject.NULL);
                if (!t.readOnly) {
                    // 読み取り専用タブは本文を保存しない（復元時に URI から開き直す）
                    o.put("text", t.text != null ? t.text : "");
                }
                arr.put(o);
            }
            root.put("tabs", arr);
            File f = sessionFile(c);
            File dir = f.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            // 書き込み途中で電源が落ちても壊れたファイルが残らないよう、一時ファイル経由で差し替える
            File tmp = new File(dir, "session.json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
            if (!tmp.renameTo(f)) {
                try (FileOutputStream fos = new FileOutputStream(f)) {
                    fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
                }
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (Exception ignored) {
            // セッション保存の失敗で編集作業を妨げない
        }
    }

    /** 保存済みセッションを読み出す。無い／壊れている場合は null。 */
    public static Data load(Context c) {
        try {
            File f = sessionFile(c);
            if (!f.exists()) return null;
            byte[] bytes;
            try (FileInputStream in = new FileInputStream(f)) {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                bytes = out.toByteArray();
            }
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray arr = root.getJSONArray("tabs");
            if (arr.length() == 0) return null;
            Data d = new Data();
            d.active = root.optInt("active", 0);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Entry e = new Entry();
                e.uri = o.isNull("uri") ? null : o.optString("uri", null);
                e.displayName = o.optString("displayName", "無題.txt");
                e.charsetName = o.optString("charsetName", "UTF-8");
                e.bom = o.optBoolean("bom", false);
                e.newline = o.optString("newline", "LF");
                e.language = o.optString("language", "auto");
                e.readOnly = o.optBoolean("readOnly", false);
                e.dirty = o.optBoolean("dirty", false);
                e.selection = o.optInt("selection", 0);
                e.scrollX = o.optInt("scrollX", 0);
                e.scrollY = o.optInt("scrollY", 0);
                e.hasDiskHash = o.optBoolean("hasDiskHash", false);
                e.diskHash = o.optInt("diskHash", 0);
                e.treeUriString = o.isNull("treeUriString") ? null : o.optString("treeUriString", null);
                e.parentDocId = o.isNull("parentDocId") ? null : o.optString("parentDocId", null);
                e.hasText = o.has("text") && !o.isNull("text");
                e.text = e.hasText ? o.optString("text", "") : null;
                d.tabs.add(e);
            }
            if (d.active < 0 || d.active >= d.tabs.size()) d.active = 0;
            return d;
        } catch (Exception e) {
            return null;
        }
    }

    /** 保存済みセッションを破棄する（復元OFFに切り替えた時など）。 */
    public static void clear(Context c) {
        try {
            File f = sessionFile(c);
            if (f.exists()) f.delete();
        } catch (Exception ignored) {}
    }

    /** Entry の URI 文字列を Uri に戻す（null はそのまま null）。 */
    public static Uri parseUri(String s) {
        return (s == null || s.isEmpty()) ? null : Uri.parse(s);
    }
}
