package com.wellvil.textdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

public class Prefs {
    public boolean backupEnabled = true;
    public boolean restoreSession = true; // 起動時に前回のタブを復元する（v0.4.0）
    public boolean showLineNumbers = true;
    public boolean wrap = true;
    public boolean toolbarVisible = true;
    public boolean toolbarBottom = true; // true=下, false=上
    public boolean showNewlineMark = false;
    public boolean showTabMark = false;
    public boolean showZenkakuMark = false;
    public int currentLineMode = 0; // 0=背景色 1=下線のみ 2=なし
    public int fontSizeSp = 15;
    public int tabWidth = 4; // タブ1つの表示幅（文字数）: 2/4/8
    public String defaultEncoding = "UTF-8";
    public boolean defaultBom = false;
    public String defaultNewline = "LF";
    public String backupFolderUri = null; // バックアップ保存先フォルダ（ツリーURI）。null=未設定（アプリ内）
    public String backupFolderName = null; // 保存先フォルダの表示名（トースト・設定画面用）
    // ツールバーの並び（v0.7.0）: アクションキーの列。セパレーターは "sep" で複数可。
    // 未保存時は ToolbarCatalog.DEFAULT_LAYOUT（従来の9アイコン）。
    public java.util.List<String> toolbarLayout = new java.util.ArrayList<>(ToolbarCatalog.DEFAULT_LAYOUT);

    // ---------- 色（現在のテーマの色。エディタ適用側は従来どおりこのフィールドを読む） ----------
    public int colBg = Color.WHITE;
    public int colText = Color.parseColor("#212121");
    public int colLineNumBg = Color.parseColor("#EEEEEE");
    public int colLineNumText = Color.parseColor("#757575");
    public int colCurrentLine = Color.parseColor("#FFF3C4");
    public int colSelection = Color.parseColor("#BBDEFB");
    public int colSearchMatch = Color.parseColor("#FFEB3B");
    public int colKeyword = Color.parseColor("#1565C0");
    public int colString = Color.parseColor("#2E7D32");
    public int colComment = Color.parseColor("#8A8A8A");
    public int colNumber = Color.parseColor("#AD1457");
    public int colTag = Color.parseColor("#6A1B9A");

    // ---------- テーマ別パレット（v0.5.0） ----------
    // 色はテーマ（ライト／ダーク）ごとに分けて保存する。現在の色フィールドは
    // 「現在のテーマのパレットの写し」で、save() のたびに現在のパレットへ書き戻され、
    // テーマ切替時は切り替え先のパレットから読み込まれる。そのため、テーマを
    // 切り替えても、もう一方のテーマでカスタマイズした色は消えない。
    public static final String THEME_LIGHT = "light";
    public static final String THEME_DARK = "dark";
    public String theme = THEME_LIGHT; // 現在のテーマ
    private int[] paletteLight = lightDefaults();
    private int[] paletteDark = darkDefaults();

    /** 色12項目の順序（パレット配列と保存キーの並びを一致させる）。 */
    private static final String[] COLOR_KEYS = {
            "cBg", "cText", "cLnBg", "cLnTx", "cCur", "cSel",
            "cSearch", "cKw", "cStr", "cCom", "cNum", "cTag"};

    public static int[] lightDefaults() {
        return new int[]{
                Color.WHITE, Color.parseColor("#212121"),
                Color.parseColor("#EEEEEE"), Color.parseColor("#757575"),
                Color.parseColor("#FFF3C4"), Color.parseColor("#BBDEFB"),
                Color.parseColor("#FFEB3B"), Color.parseColor("#1565C0"),
                Color.parseColor("#2E7D32"), Color.parseColor("#8A8A8A"),
                Color.parseColor("#AD1457"), Color.parseColor("#6A1B9A")};
    }

    public static int[] darkDefaults() {
        return new int[]{
                Color.parseColor("#1E1E1E"), Color.parseColor("#E0E0E0"),
                Color.parseColor("#252526"), Color.parseColor("#858585"),
                Color.parseColor("#2A2D2E"), Color.parseColor("#264F78"),
                Color.parseColor("#7A6A00"), Color.parseColor("#569CD6"),
                Color.parseColor("#CE9178"), Color.parseColor("#6A9955"),
                Color.parseColor("#B5CEA8"), Color.parseColor("#4EC9B0")};
    }

    private int[] currentColors() {
        return new int[]{colBg, colText, colLineNumBg, colLineNumText,
                colCurrentLine, colSelection, colSearchMatch, colKeyword,
                colString, colComment, colNumber, colTag};
    }

    private void setCurrentColors(int[] a) {
        colBg = a[0]; colText = a[1]; colLineNumBg = a[2]; colLineNumText = a[3];
        colCurrentLine = a[4]; colSelection = a[5]; colSearchMatch = a[6]; colKeyword = a[7];
        colString = a[8]; colComment = a[9]; colNumber = a[10]; colTag = a[11];
    }

    private int[] paletteOf(String themeName) {
        return THEME_DARK.equals(themeName) ? paletteDark : paletteLight;
    }

    /** 現在の色フィールドを、現在のテーマのパレットへ記録する。 */
    private void storeCurrentIntoPalette() {
        int[] cur = currentColors();
        int[] pal = paletteOf(theme);
        System.arraycopy(cur, 0, pal, 0, cur.length);
    }

    public boolean isDarkTheme() { return THEME_DARK.equals(theme); }

    /**
     * テーマを切り替える。現在のパレットを保存したうえで、
     * 切り替え先のパレット（過去に設定した色、無ければデフォルト）を現在の色にする。
     */
    public void applyTheme(String newTheme) {
        if (!THEME_DARK.equals(newTheme)) newTheme = THEME_LIGHT;
        storeCurrentIntoPalette();
        theme = newTheme;
        setCurrentColors(paletteOf(theme));
    }

    public void applyLight() { applyTheme(THEME_LIGHT); }
    public void applyDark() { applyTheme(THEME_DARK); }

    /** 現在のテーマのパレットだけをデフォルトに戻す（もう一方には影響しない）。 */
    public void resetCurrentThemeColors() {
        int[] def = THEME_DARK.equals(theme) ? darkDefaults() : lightDefaults();
        int[] pal = paletteOf(theme);
        System.arraycopy(def, 0, pal, 0, def.length);
        setCurrentColors(def);
    }

    private static final String NAME = "textdeck_settings";

    public static Prefs load(Context c) {
        SharedPreferences sp = c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
        Prefs p = new Prefs();
        p.backupEnabled = sp.getBoolean("backup", true);
        p.restoreSession = sp.getBoolean("restoreSession", true);
        p.showLineNumbers = sp.getBoolean("lineNumbers", true);
        p.wrap = sp.getBoolean("wrap", true);
        p.toolbarVisible = sp.getBoolean("toolbarVisible", true);
        p.toolbarBottom = sp.getBoolean("toolbarBottom", true);
        p.showNewlineMark = sp.getBoolean("visNewline", false);
        p.showTabMark = sp.getBoolean("visTab", false);
        p.showZenkakuMark = sp.getBoolean("visZenkaku", false);
        p.currentLineMode = sp.getInt("currentLineMode", 0);
        p.fontSizeSp = sp.getInt("fontSize", 15);
        p.tabWidth = sp.getInt("tabWidth", 4);
        if (p.tabWidth != 2 && p.tabWidth != 4 && p.tabWidth != 8) p.tabWidth = 4;
        p.defaultEncoding = sp.getString("defEnc", "UTF-8");
        p.defaultBom = sp.getBoolean("defBom", false);
        p.defaultNewline = sp.getString("defNl", "LF");
        p.backupFolderUri = sp.getString("bakFolderUri", null);
        p.backupFolderName = sp.getString("bakFolderName", null);
        // ツールバーの並び（v0.7.0）。キーが保存されている場合だけ読み、
        // 不正なキー・重複は ToolbarCatalog.parse が除去する。未保存ならデフォルト。
        if (sp.contains("toolbarLayout")) {
            p.toolbarLayout = ToolbarCatalog.parse(sp.getString("toolbarLayout", ""));
        }
        // 従来キー（〜v0.4.0）の色。現在の色フィールドの初期値として読み、
        // パレット未初期化の場合は移行処理の元データになる。
        int[] legacy = new int[COLOR_KEYS.length];
        int[] lightDef = lightDefaults();
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            legacy[i] = sp.getInt(COLOR_KEYS[i], lightDef[i]);
        }
        p.setCurrentColors(legacy);
        if (sp.getBoolean("palettesInit", false)) {
            // パレット初期化済み: テーマと両パレットを読み、現在の色は現在のテーマのパレットから取る
            String th = sp.getString("theme", null);
            p.theme = THEME_DARK.equals(th) ? THEME_DARK : THEME_LIGHT;
            p.paletteLight = readPalette(sp, THEME_LIGHT, lightDefaults());
            p.paletteDark = readPalette(sp, THEME_DARK, darkDefaults());
            p.setCurrentColors(p.paletteOf(p.theme));
        } else {
            // 移行処理（v0.5.0）: 従来の色を失わないよう、背景色の明暗から現在のテーマを
            // 推定し、その色一式をそのテーマのパレットの初期値として取り込む。
            // もう一方のパレットはそのテーマのデフォルトで初期化する。
            p.theme = Color.luminance(legacy[0]) < 0.5f ? THEME_DARK : THEME_LIGHT;
            int[] cur = p.currentColors();
            int[] pal = p.paletteOf(p.theme);
            System.arraycopy(cur, 0, pal, 0, cur.length);
            // 移行結果をその場で保存し、次回以降はパレットが正になるようにする
            p.save(c);
        }
        return p;
    }

    private static int[] readPalette(SharedPreferences sp, String themeName, int[] def) {
        int[] a = new int[COLOR_KEYS.length];
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            a[i] = sp.getInt("pal_" + themeName + "_" + COLOR_KEYS[i], def[i]);
        }
        return a;
    }

    private static void writePalette(SharedPreferences.Editor e, String themeName, int[] a) {
        for (int i = 0; i < COLOR_KEYS.length; i++) {
            e.putInt("pal_" + themeName + "_" + COLOR_KEYS[i], a[i]);
        }
    }

    public void save(Context c) {
        // 色フィールドへの直接代入（設定画面の各色行）も、現在のテーマのパレットへ漏れなく記録する
        storeCurrentIntoPalette();
        SharedPreferences.Editor e = c.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit();
        e.putBoolean("backup", backupEnabled);
        e.putBoolean("restoreSession", restoreSession);
        e.putBoolean("lineNumbers", showLineNumbers);
        e.putBoolean("wrap", wrap);
        e.putBoolean("toolbarVisible", toolbarVisible);
        e.putBoolean("toolbarBottom", toolbarBottom);
        e.putBoolean("visNewline", showNewlineMark);
        e.putBoolean("visTab", showTabMark);
        e.putBoolean("visZenkaku", showZenkakuMark);
        e.putInt("currentLineMode", currentLineMode);
        e.putInt("fontSize", fontSizeSp);
        e.putInt("tabWidth", tabWidth);
        e.putString("defEnc", defaultEncoding);
        e.putBoolean("defBom", defaultBom);
        e.putString("defNl", defaultNewline);
        if (backupFolderUri != null) e.putString("bakFolderUri", backupFolderUri);
        else e.remove("bakFolderUri");
        if (backupFolderName != null) e.putString("bakFolderName", backupFolderName);
        else e.remove("bakFolderName");
        e.putString("toolbarLayout", ToolbarCatalog.join(toolbarLayout));
        // テーマと両パレット（v0.5.0）
        e.putString("theme", theme);
        e.putBoolean("palettesInit", true);
        writePalette(e, THEME_LIGHT, paletteLight);
        writePalette(e, THEME_DARK, paletteDark);
        // 従来キーにも現在の色を書き続ける（旧バージョンへ戻した場合の保険と移行判定用）
        int[] cur = currentColors();
        for (int i = 0; i < COLOR_KEYS.length; i++) e.putInt(COLOR_KEYS[i], cur[i]);
        e.apply();
    }

    public static String hex(int c) {
        return String.format("#%06X", c & 0xFFFFFF);
    }
}
