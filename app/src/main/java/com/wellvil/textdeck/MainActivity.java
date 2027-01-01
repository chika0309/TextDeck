package com.wellvil.textdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.TabStopSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public class MainActivity extends Activity {
    private static final int REQ_OPEN = 1001;
    private static final int REQ_SAVE_AS = 1002;
    private static final int REQ_TREE = 1003;
    private static final int REQ_SETTINGS = 1004;
    private static final long WARN_SIZE = 2L * 1024 * 1024;
    private static final long READONLY_SIZE = 5L * 1024 * 1024;

    private Prefs prefs;
    private EditorEditText editor;
    private ScrollView vScroll;
    private HorizontalScrollView hScroll;
    private LinearLayout editorRow;
    private FrameLayout editorFrame;
    private GutterView gutter;
    private EditorBackgroundView bgView;
    private EditorOverlayView overlay;
    private LinearLayout tabLayout;
    private HorizontalScrollView tabScroll;
    private LinearLayout topHolder, bottomHolder;
    private LinearLayout toolbarBar;
    // アップデートのサイン用 (v0.6.1): ツールバーの ⚙ ボタンと、その通常色
    private TextView toolbarSettingsBtn;
    private int toolbarSettingsBtnColor;
    private LinearLayout searchBar;
    private EditText searchEdit, replaceEdit;
    private CheckBox regexCheck, caseCheck;
    private TextView searchInfo, statusText;
    private final List<TabState> tabs = new ArrayList<>();
    private int currentTab = -1;
    private boolean suppressWatch = false;
    private String pendingSnapshot = null;
    private long lastUndoPush = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable highlightRunnable = () -> applyHighlight();
    private final Runnable sessionSaveRunnable = () -> saveSessionNow();
    // インテント起動時は false。この起動ではセッション復元をせず、保存済みセッションも上書きしない（v0.4.0）
    private boolean sessionEnabled = true;
    private Uri pendingTreeUri;
    private static class MatchSpan extends BackgroundColorSpan { MatchSpan(int c) { super(c); } }
    private final List<int[]> matches = new ArrayList<>();
    private int matchIndex = -1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        buildUi();
        Intent in = getIntent();
        if (in != null && in.getData() != null && !Intent.ACTION_MAIN.equals(in.getAction())) {
            // 他アプリからファイルを開く起動: そのファイルを開くことを優先し、
            // セッション復元は行わない。保存済みセッションもこの起動中は上書きしない
            // （次回の通常起動で従来のセッションが復元される）。
            sessionEnabled = false;
            try { getContentResolver().takePersistableUriPermission(in.getData(), Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) {}
            openUri(in.getData(), null, null);
        } else if (prefs.restoreSession && restoreSession()) {
            // 前回のタブを復元した
        } else {
            newTab();
        }
        applyPrefsToEditor();
    }

    // ---------- UI ----------
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        setContentView(root);

        topHolder = new LinearLayout(this);
        root.addView(topHolder);

        tabScroll = new HorizontalScrollView(this);
        tabLayout = new LinearLayout(this);
        tabLayout.setOrientation(LinearLayout.HORIZONTAL);
        tabScroll.addView(tabLayout);
        root.addView(tabScroll);

        // --- エディタ領域（v0.3.0 描画構造の作り替え） ---
        // 縦 ScrollView ＞ 横 HorizontalScrollView ＞ [ガター | 枠(背景レイヤー＋本文＋前面レイヤー)]
        // 本文・ガター・現在行・マーカーはすべて同じスクロールコンテンツ内に同居し、
        // 親スクロールの移動で一緒に動く。描画位置は Layout 座標＋totalPadding のみで決まり、
        // EditText 内部のスクロール量（getScrollY 等）に一切依存しない。
        vScroll = new ScrollView(this);
        vScroll.setFillViewport(true);
        vScroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        hScroll = new HorizontalScrollView(this);
        hScroll.setFillViewport(true);
        editorRow = new LinearLayout(this);
        editorRow.setOrientation(LinearLayout.HORIZONTAL);

        gutter = new GutterView(this);
        gutter.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));
        editorRow.addView(gutter);

        editorFrame = new FrameLayout(this);
        bgView = new EditorBackgroundView(this);
        bgView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        editorFrame.addView(bgView);
        editor = new EditorEditText(this);
        editor.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        editor.setGravity(Gravity.TOP | Gravity.START);
        editor.setTypeface(Typeface.MONOSPACE);
        editor.setTextSize(prefs.fontSizeSp);
        editor.setPadding(dp(8), dp(8), dp(8), dp(8));
        editor.setBackgroundColor(android.graphics.Color.TRANSPARENT); // 背景は bgView が描く
        editorFrame.addView(editor);
        overlay = new EditorOverlayView(this);
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        editorFrame.addView(overlay);
        editorRow.addView(editorFrame);
        hScroll.addView(editorRow);
        vScroll.addView(hScroll);
        root.addView(vScroll);

        gutter.bind(editor);
        bgView.bind(editor);
        overlay.bind(editor);
        // レイアウトが変わったら描画レイヤーを描き直す（IME開閉によるサイズ変更含む。
        // エディタの幅・レイアウト自体は IME では変わらないため、行番号の付き方は変わらない）
        editor.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> invalidateEditorLayers());
        vScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) -> {
            if (r - l > 0 && b - t > 0) {
                editor.setMinHeight(b - t); // 短いファイルでも背景が画面いっぱいに広がるように
                updateEditorWidth();
            }
        });
        editor.selectionListener = (s, e) -> {
            updateStatus();
            invalidateEditorLayers(); // 現在行の位置が変わるため
            ensureCursorVisible();
        };
        editor.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                if (!suppressWatch) pendingSnapshot = s.toString();
            }
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                if (suppressWatch || currentTab < 0) return;
                TabState t = tabs.get(currentTab);
                if (pendingSnapshot != null && !pendingSnapshot.equals(s.toString())) {
                    long now = System.currentTimeMillis();
                    if (now - lastUndoPush > 800 || t.undoStack.isEmpty()) {
                        t.undoStack.push(pendingSnapshot);
                        while (t.undoStack.size() > 100) t.undoStack.removeLast();
                        lastUndoPush = now;
                    }
                    t.redoStack.clear();
                }
                pendingSnapshot = null;
                t.dirty = true;
                refreshTabs();
                gutter.markNumbersDirty();
                invalidateEditorLayers();
                updateGutterWidth();
                updateEditorWidth();
                handler.removeCallbacks(highlightRunnable);
                handler.postDelayed(highlightRunnable, 400);
                scheduleSessionSave();
                updateStatus();
            }
        });

        buildSearchBar();
        root.addView(searchBar);

        bottomHolder = new LinearLayout(this);
        root.addView(bottomHolder);
        buildToolbar();
        placeToolbar();

        statusText = new TextView(this);
        statusText.setTextSize(12);
        statusText.setPadding(dp(8), dp(4), dp(8), dp(2));
        statusText.setOnClickListener(v -> showTabInfoDialog());
        root.addView(statusText);
    }

    // ---------- エディタ描画レイヤー（v0.3.0） ----------
    /** ガター・背景・前面レイヤーをまとめて再描画する。 */
    private void invalidateEditorLayers() {
        if (gutter != null) gutter.invalidate();
        if (bgView != null) bgView.invalidate();
        if (overlay != null) overlay.invalidate();
    }

    /** 行数（桁数）に応じたガター幅を計算して反映する。行番号OFFなら幅0で隠す。 */
    private void updateGutterWidth() {
        if (gutter == null || editor == null) return;
        if (!prefs.showLineNumbers) {
            gutter.setVisibility(View.GONE);
            return;
        }
        gutter.setVisibility(View.VISIBLE);
        TabState t = cur();
        int lineCount = (t != null) ? countLines(t.text) : 1;
        int digits = String.valueOf(Math.max(1, lineCount)).length();
        android.graphics.Paint p = new android.graphics.Paint();
        p.setTextSize(editor.getTextSize() * 0.85f);
        p.setTypeface(Typeface.MONOSPACE);
        float charW = p.measureText("0");
        if (charW <= 0) charW = editor.getTextSize() * 0.6f;
        int w = (int) (charW * digits + dp(16));
        ViewGroup.LayoutParams lp = gutter.getLayoutParams();
        if (lp.width != w) { lp.width = w; gutter.setLayoutParams(lp); }
    }

    /**
     * エディタ枠の幅を決める。折り返しON: 表示幅－ガター幅に固定（IME開閉では幅は変わらない）。
     * 折り返しOFF: 最も長い行が収まる幅まで広げ、横スクロールは HorizontalScrollView が担う
     * （EditText 自身には横スクロールさせない）。
     */
    private void updateEditorWidth() {
        if (editorFrame == null || vScroll == null || editor == null) return;
        int viewport = vScroll.getWidth();
        if (viewport <= 0) return;
        int gutterW = (prefs.showLineNumbers && gutter != null && gutter.getVisibility() == View.VISIBLE)
                ? gutter.getLayoutParams().width : 0;
        int avail = Math.max(dp(80), viewport - gutterW);
        int target = avail;
        if (!prefs.wrap) {
            // 折り返しOFF: 論理行ごとの自然な幅を Paint で実測する
            // （Layout.getLineWidth は現在の枠幅で折り返した後の幅しか返さないため使えない）。
            // タブはタブ幅設定で列を進めて計算する。
            String txt = editor.getText() != null ? editor.getText().toString() : "";
            android.graphics.Paint paint = editor.getPaint();
            float charW = paint.measureText("M");
            float maxLine = 0;
            int lineStart = 0;
            for (int i = 0; i <= txt.length(); i++) {
                if (i == txt.length() || txt.charAt(i) == '\n') {
                    float w = 0;
                    int col = 0;
                    int runStart = lineStart;
                    for (int j = lineStart; j < i; j++) {
                        if (txt.charAt(j) == '\t') {
                            w += paint.measureText(txt, runStart, j);
                            col += (j - runStart);
                            int stopCol = (col / prefs.tabWidth + 1) * prefs.tabWidth;
                            w += (stopCol - col) * charW;
                            col = stopCol;
                            runStart = j + 1;
                        }
                    }
                    w += paint.measureText(txt, runStart, i);
                    if (w > maxLine) maxLine = w;
                    lineStart = i + 1;
                }
            }
            int need = (int) Math.ceil(maxLine) + editor.getTotalPaddingLeft() + editor.getTotalPaddingRight() + dp(4);
            target = Math.max(avail, need);
        }
        ViewGroup.LayoutParams lp = editorFrame.getLayoutParams();
        if (lp == null) {
            editorFrame.setLayoutParams(new LinearLayout.LayoutParams(target, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if (lp.width != target) {
            lp.width = target;
            editorFrame.setLayoutParams(lp);
        }
    }

    /**
     * カーソル行が縦スクロールの表示範囲外なら、見える位置までスクロールする。
     * エディタ自身はスクロールしない（全文の高さを持つ）ため、移動は親の ScrollView で行う。
     */
    private void ensureCursorVisible() {
        if (vScroll == null || editor == null) return;
        vScroll.post(() -> {
            android.text.Layout layout = editor.getLayout();
            if (layout == null) return;
            int sel = editor.getSelectionStart();
            if (sel < 0) return;
            int line = layout.getLineForOffset(Math.min(sel, layout.getText().length()));
            int padTop = editor.getTotalPaddingTop();
            int yTop = padTop + layout.getLineTop(line);
            int yBottom = padTop + layout.getLineBottom(line);
            int sy = vScroll.getScrollY();
            int vh = vScroll.getHeight();
            if (vh <= 0) return;
            if (yBottom > sy + vh) vScroll.scrollTo(vScroll.getScrollX(), yBottom - vh);
            else if (yTop < sy) vScroll.scrollTo(vScroll.getScrollX(), yTop);
            // 横方向（折り返しOFFで長い行の末尾にカーソルがある場合など）
            if (hScroll != null) {
                int gutterW = (gutter != null && gutter.getVisibility() == View.VISIBLE)
                        ? gutter.getLayoutParams().width : 0;
                int cursorX = gutterW + editor.getTotalPaddingLeft()
                        + (int) layout.getPrimaryHorizontal(Math.min(sel, layout.getText().length()));
                int sx = hScroll.getScrollX();
                int hw = hScroll.getWidth();
                if (hw > 0) {
                    if (cursorX > sx + hw - dp(24)) hScroll.scrollTo(cursorX - hw + dp(24), 0);
                    else if (cursorX < sx) hScroll.scrollTo(Math.max(0, cursorX - dp(24)), 0);
                }
            }
        });
    }

    private void buildToolbar() {
        // アイコンのみ・横スクロールなし・画面幅に均等配置（weight=1）
        // v0.4.0: アイコン同士が近く押しにくいとの指摘を受け、高さと間隔を広げた
        // v0.5.0: 画面幅（dp）に応じてアイコン間隔とバーの左右パディングを広げる。
        // 回転時は Activity が作り直されて buildToolbar が再実行されるため、新しい幅が反映される。
        // v0.7.0: 並びは固定ではなく Prefs のツールバーレイアウト（カスタマイズ可能）から作る。
        // セパレーターは固定細幅（14dp）でタップ不可。金色⚙の参照は毎回取り直す。
        int widthDp = getResources().getConfiguration().screenWidthDp;
        final int iconMarginDp, barPadDp;
        if (widthDp >= 720)      { iconMarginDp = 12; barPadDp = 16; }
        else if (widthDp >= 600) { iconMarginDp = 10; barPadDp = 12; }
        else if (widthDp >= 480) { iconMarginDp = 6;  barPadDp = 8; }
        else                     { iconMarginDp = 3;  barPadDp = 4; }
        toolbarBar = new LinearLayout(this);
        toolbarBar.setOrientation(LinearLayout.HORIZONTAL);
        toolbarBar.setPadding(dp(barPadDp), dp(4), dp(barPadDp), dp(4));
        toolbarSettingsBtn = null;
        List<String> layout = (prefs != null && prefs.toolbarLayout != null)
                ? prefs.toolbarLayout : ToolbarCatalog.DEFAULT_LAYOUT;
        for (String key : layout) {
            ToolbarCatalog.Item item = ToolbarCatalog.itemFor(key);
            if (item == null) continue;
            if (ToolbarCatalog.SEP.equals(key)) {
                // セパレーター: 固定細幅の中央に縦線。タップ不可
                LinearLayout sepBox = new LinearLayout(this);
                sepBox.setGravity(Gravity.CENTER);
                sepBox.setContentDescription(item.name);
                sepBox.setLayoutParams(new LinearLayout.LayoutParams(dp(ToolbarCatalog.SEP_WIDTH_DP), dp(56)));
                View line = new View(this);
                line.setBackgroundColor(0x66808080);
                line.setLayoutParams(new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(28)));
                sepBox.addView(line);
                toolbarBar.addView(sepBox);
                continue;
            }
            // v0.3.0: フラットタイプ（背景透明・影なしの TextView ベース）。
            // 押下フィードバックはテーマのリップル（selectableItemBackgroundBorderless）。
            TextView b = new TextView(this);
            b.setText(item.glyph);
            b.setTextSize(18); // グリフは少し小さめにして中央に置き、押し間違いを減らす
            b.setGravity(Gravity.CENTER);
            b.setContentDescription(item.name);
            b.setTooltipText(item.name); // 長押しで表示（API 26+）
            b.setClickable(true);
            b.setFocusable(true);
            TypedValue tv = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)) {
                b.setBackgroundResource(tv.resourceId);
            }
            // タッチ領域は高さ56dpを確保し、左右にマージンを入れてアイコン間に間隔を作る
            // （マージンは画面幅の段階に応じて buildToolbar 冒頭で決めた値を使う）
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, dp(56), 1f);
            blp.setMargins(dp(iconMarginDp), 0, dp(iconMarginDp), 0);
            b.setLayoutParams(blp);
            final String k = key;
            b.setOnClickListener(v -> onToolbar(k));
            toolbarBar.addView(b);
            if ("settings".equals(key)) {
                toolbarSettingsBtn = b;
                toolbarSettingsBtnColor = b.getCurrentTextColor();
            }
        }
        applyUpdateSign();
    }

    /** ツールバーを作り直して再配置する（設定・カスタマイズから戻った時に使う）。 */
    private void refreshToolbar() {
        if (toolbarBar != null && toolbarBar.getParent() != null) {
            ((ViewGroup) toolbarBar.getParent()).removeView(toolbarBar);
        }
        buildToolbar();
        placeToolbar();
    }

    /** 新しい版がある間はツールバーの ⚙ を金色にする (v0.6.1、通知の代わり)。 */
    private void applyUpdateSign() {
        if (toolbarSettingsBtn == null) return;
        toolbarSettingsBtn.setTextColor(UpdateChecker.hasUpdate(this)
                ? 0xFFFFC107 : toolbarSettingsBtnColor);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // アップデート確認をアプリ表示に相乗り (間隔制限つき) し、⚙ の色を最新化する
        UpdateChecker.maybeCheckAsync(this);
        applyUpdateSign();
    }

    private void placeToolbar() {
        if (toolbarBar.getParent() != null) ((ViewGroup) toolbarBar.getParent()).removeView(toolbarBar);
        toolbarBar.setVisibility(prefs.toolbarVisible ? View.VISIBLE : View.GONE);
        // v0.7.1: LayoutParams なしで addView すると、横向き LinearLayout
        // （topHolder/bottomHolder）の既定で WRAP_CONTENT 幅になり、ツールバーが
        // 画面幅いっぱいに広がらずアイコンの weight=1 が効かず左に寄ってしまう。
        // 明示的に MATCH_PARENT 幅を与えて均等割り付けを効かせる。
        toolbarBar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (prefs.toolbarBottom) bottomHolder.addView(toolbarBar); else topHolder.addView(toolbarBar);
    }

    private void onToolbar(String key) {
        switch (key) {
            case "new": newTab(); break;
            case "open": showOpenChoice(); break;
            case "save": saveCurrent(false); break;
            case "saveAs": saveAsPicker(); break;
            case "undo": undo(); break;
            case "redo": redo(); break;
            case "search": toggleSearchBar(true); break;
            case "goto": gotoLine(); break;
            case "settings": startActivityForResult(new Intent(this, SettingsActivity.class), REQ_SETTINGS); break;
            // v0.7.0: カスタマイズで追加できるアクション
            case "close": if (currentTab >= 0) closeTab(currentTab); break;
            case "prevTab": switchTabRelative(-1); break;
            case "nextTab": switchTabRelative(1); break;
            case "charset": chooseEncoding(false); break;
            case "newline": chooseNewline(); break;
            case "language": chooseLanguage(); break;
            case "wrap": toggleWrap(); break;
            case "lineNumbers": toggleLineNumbers(); break;
            case "fontUp": changeFontSize(1); break;
            case "fontDown": changeFontSize(-1); break;
            case "goTop": goToEdge(true); break;
            case "goBottom": goToEdge(false); break;
            case "selectAll": editor.requestFocus(); editor.selectAll(); break;
            case "copy": copySelection(false); break;
            case "cut": copySelection(true); break;
            case "paste": pasteFromClipboard(); break;
            case "insertDate": insertDateTime(); break;
        }
    }

    // ---------- ツールバーの追加アクション（v0.7.0） ----------

    /** 前／次のタブへ循環移動する（端では反対端へ回る）。 */
    private void switchTabRelative(int delta) {
        if (tabs.size() <= 1 || currentTab < 0) return;
        int idx = (currentTab + delta + tabs.size()) % tabs.size();
        switchTab(idx);
    }

    private void toggleWrap() {
        prefs.wrap = !prefs.wrap;
        prefs.save(this);
        applyPrefsToEditor();
        toast("折り返し: " + (prefs.wrap ? "ON" : "OFF"));
    }

    private void toggleLineNumbers() {
        prefs.showLineNumbers = !prefs.showLineNumbers;
        prefs.save(this);
        applyPrefsToEditor();
        toast("行番号: " + (prefs.showLineNumbers ? "表示" : "非表示"));
    }

    /** フォントサイズを設定画面と同じ選択肢（11〜26sp）の刻みで増減する。 */
    private void changeFontSize(int delta) {
        int[] steps = {11, 13, 15, 17, 19, 22, 26};
        int cur = prefs.fontSizeSp;
        int next;
        if (delta > 0) {
            next = steps[steps.length - 1];
            for (int s : steps) { if (s > cur) { next = s; break; } }
        } else {
            next = steps[0];
            for (int i = steps.length - 1; i >= 0; i--) { if (steps[i] < cur) { next = steps[i]; break; } }
        }
        if (next == cur) { toast("フォントサイズは " + cur + "sp です"); return; }
        prefs.fontSizeSp = next;
        prefs.save(this);
        applyPrefsToEditor();
        toast("フォントサイズ: " + next + "sp");
    }

    /** カーソルを先頭／末尾へ移動する（スクロールは選択リスナー経由で親が追随する）。 */
    private void goToEdge(boolean top) {
        editor.requestFocus();
        editor.setSelection(top ? 0 : editor.length());
        ensureCursorVisible();
    }

    /** 選択範囲をクリップボードへコピーする。cut=true の時は切り取り（読専では不可）。 */
    private void copySelection(boolean cut) {
        TabState t = cur(); if (t == null) return;
        if (cut && t.readOnly) { toast("読み取り専用のため切り取りできません"); return; }
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        if (s < 0 || e <= s) { toast("選択されていません"); return; }
        CharSequence text = editor.getText().subSequence(s, e);
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(android.content.ClipData.newPlainText("TextDeck", text));
        if (cut) {
            // 通常の編集として消す（TextWatcher 経由でアンドゥ履歴・未保存フラグに乗る）
            editor.getText().replace(s, e, "");
            toast("切り取りました");
        } else {
            toast("コピーしました");
        }
    }

    private void pasteFromClipboard() {
        TabState t = cur(); if (t == null) return;
        if (t.readOnly) { toast("読み取り専用のため貼り付けできません"); return; }
        android.content.ClipboardManager cm =
                (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                || cm.getPrimaryClip().getItemCount() == 0) {
            toast("クリップボードが空です"); return;
        }
        CharSequence clip = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (clip == null || clip.length() == 0) { toast("クリップボードが空です"); return; }
        int s = Math.max(0, editor.getSelectionStart()), e = Math.max(s, editor.getSelectionEnd());
        editor.requestFocus();
        editor.getText().replace(s, e, clip); // 通常の編集としてアンドゥ履歴に乗る
    }

    /** カーソル位置へ現在日時（yyyy/MM/dd HH:mm）を挿入する。 */
    private void insertDateTime() {
        TabState t = cur(); if (t == null) return;
        if (t.readOnly) { toast("読み取り専用のため挿入できません"); return; }
        String now = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", java.util.Locale.JAPAN)
                .format(new java.util.Date());
        int s = Math.max(0, editor.getSelectionStart()), e = Math.max(s, editor.getSelectionEnd());
        editor.requestFocus();
        editor.getText().replace(s, e, now); // 通常の編集としてアンドゥ履歴に乗る
    }

    /** 「開く」と「フォルダ」を統合したボタン: タップで選択ダイアログを出す。 */
    private void showOpenChoice() {
        String[] items = {"ファイルを開く", "フォルダから開く"};
        new AlertDialog.Builder(this).setTitle("開く").setItems(items, (d, w) -> {
            if (w == 0) openPicker(); else openTreePicker();
        }).show();
    }

    private void buildSearchBar() {
        // v0.3.0: 行を組み替え、全ボタンが常時見えるようにする
        // （v0.2.0 はチェックボックス＋ボタン5個を1行に詰め込み「閉じる」が画面外に出ていた）
        // v0.4.0: パネル全体をカード風（背景色＋上部の区切り線、余白と間隔の統一）にし、
        // ボタンは全て同じ高さ・1行表示にする（「すべて置換」は「全置換」と短縮表示）
        searchBar = new LinearLayout(this);
        searchBar.setOrientation(LinearLayout.VERTICAL);
        searchBar.setVisibility(View.GONE);
        boolean dark = (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        searchBar.setBackgroundColor(dark ? 0xFF1E1E1E : 0xFFF7F7F7);
        searchBar.setPadding(dp(12), dp(10), dp(12), dp(10));
        // 上部の区切り線
        View divider = new View(this);
        divider.setBackgroundColor(dark ? 0xFF444444 : 0xFFCCCCCC);
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        divLp.setMargins(-dp(12), -dp(10), -dp(12), dp(10));
        divider.setLayoutParams(divLp);
        searchBar.addView(divider);
        // 1行目: 検索／置換の入力＋右端に ✕（閉じる）
        LinearLayout row1 = new LinearLayout(this);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        searchEdit = new EditText(this); searchEdit.setHint("検索"); searchEdit.setSingleLine(true);
        LinearLayout.LayoutParams seLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        seLp.setMargins(0, 0, dp(8), 0);
        searchEdit.setLayoutParams(seLp);
        replaceEdit = new EditText(this); replaceEdit.setHint("置換"); replaceEdit.setSingleLine(true);
        replaceEdit.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row1.addView(searchEdit); row1.addView(replaceEdit);
        TextView closeBtn = new TextView(this);
        closeBtn.setText("✕");
        closeBtn.setTextSize(18);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(dp(10), dp(6), dp(2), dp(6));
        closeBtn.setContentDescription("検索バーを閉じる");
        closeBtn.setTooltipText("検索バーを閉じる");
        closeBtn.setClickable(true);
        closeBtn.setOnClickListener(v -> toggleSearchBar(false));
        row1.addView(closeBtn);
        searchBar.addView(row1);
        // 2行目: ON/OFF の行（各項目を weight 均等で揃え、高さを統一）
        LinearLayout row2 = new LinearLayout(this);
        LinearLayout.LayoutParams row2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        row2Lp.setMargins(0, dp(6), 0, 0);
        row2.setLayoutParams(row2Lp);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        regexCheck = new CheckBox(this); regexCheck.setText("正規表現");
        regexCheck.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        caseCheck = new CheckBox(this); caseCheck.setText("大文字小文字を区別");
        caseCheck.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row2.addView(regexCheck); row2.addView(caseCheck);
        searchBar.addView(row2);
        // 3行目: ボタン行（全ボタン同じ高さ48dp・同じ幅・1行表示）
        LinearLayout row3 = new LinearLayout(this);
        LinearLayout.LayoutParams row3Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48));
        row3Lp.setMargins(0, dp(8), 0, 0);
        row3.setLayoutParams(row3Lp);
        row3.addView(equalButton("前", "前へ検索", v -> findPrev(), false));
        row3.addView(equalButton("次", "次へ検索", v -> findNext(), false));
        row3.addView(equalButton("置換", "置換", v -> replaceOne(), false));
        row3.addView(equalButton("全置換", "すべて置換", v -> replaceAll(), false));
        row3.addView(equalButton("閉じる", "検索バーを閉じる", v -> toggleSearchBar(false), true));
        searchBar.addView(row3);
        searchInfo = new TextView(this); searchInfo.setTextSize(12);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        infoLp.setMargins(0, dp(6), 0, 0);
        searchInfo.setLayoutParams(infoLp);
        searchBar.addView(searchInfo);
    }

    private Button equalButton(String t, String desc, View.OnClickListener l, boolean last) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setOnClickListener(l);
        b.setSingleLine(true); // 「全置換」等が折り返して高さが変わらないようにする
        b.setTextSize(13);
        b.setContentDescription(desc);
        b.setTooltipText(desc);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!last) lp.setMargins(0, 0, dp(6), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private Button smallButton(String t, View.OnClickListener l) {
        Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setOnClickListener(l); return b;
    }

    private void toggleSearchBar(boolean show) {
        searchBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) { searchEdit.requestFocus(); }
        else clearMatchSpans();
    }

    // ---------- タブ ----------
    private TabState cur() { return (currentTab >= 0 && currentTab < tabs.size()) ? tabs.get(currentTab) : null; }

    private void newTab() {
        saveCurrentTabState();
        TabState t = new TabState();
        int n = 1;
        for (TabState x : tabs) if (x.uri == null) n++;
        t.displayName = (n == 1) ? "無題.txt" : "無題" + n + ".txt";
        t.charsetName = prefs.defaultEncoding;
        t.bom = prefs.defaultBom;
        t.newline = prefs.defaultNewline;
        tabs.add(t);
        switchTab(tabs.size() - 1);
    }

    private void saveCurrentTabState() {
        TabState t = cur();
        if (t == null) return;
        t.text = editor.getText().toString();
        t.selection = editor.getSelectionStart();
        // スクロール位置は親の ScrollView / HorizontalScrollView が持つ（v0.3.0）
        t.scrollY = (vScroll != null) ? vScroll.getScrollY() : 0;
        t.scrollX = (hScroll != null) ? hScroll.getScrollX() : 0;
    }

    private void switchTab(int idx) {
        if (idx < 0 || idx >= tabs.size()) return;
        saveCurrentTabState();
        currentTab = idx;
        TabState t = tabs.get(idx);
        suppressWatch = true;
        editor.setText(t.text);
        suppressWatch = false;
        editor.setFocusableInTouchMode(!t.readOnly);
        editor.setFocusable(!t.readOnly);
        int sel = Math.min(t.selection, editor.length());
        editor.setSelection(sel);
        final int restoreY = t.scrollY, restoreX = t.scrollX;
        vScroll.post(() -> {
            vScroll.scrollTo(0, restoreY);
            hScroll.scrollTo(restoreX, 0);
        });
        gutter.markNumbersDirty();
        updateGutterWidth();
        updateEditorWidth();
        invalidateEditorLayers();
        applyHighlight();
        refreshTabs();
        updateStatus();
        scheduleSessionSave();
    }

    /** 2色を ratio（0..1、c2 の割合）で混ぜる。タブのくすんだ背景色を作るのに使う。 */
    private static int blendColor(int c1, int c2, float ratio) {
        int r = (int) (android.graphics.Color.red(c1) + (android.graphics.Color.red(c2) - android.graphics.Color.red(c1)) * ratio);
        int g = (int) (android.graphics.Color.green(c1) + (android.graphics.Color.green(c2) - android.graphics.Color.green(c1)) * ratio);
        int b = (int) (android.graphics.Color.blue(c1) + (android.graphics.Color.blue(c2) - android.graphics.Color.blue(c1)) * ratio);
        return android.graphics.Color.rgb(r, g, b);
    }

    private void refreshTabs() {
        tabLayout.removeAllViews();
        // v0.7.0: カレントタブの区別をはっきりさせる。色はすべて Prefs の現在パレットから取る
        // （テーマ・カスタム色のどちらでも破綻しない）。
        // - アクティブ: 背景＝本文の背景色（本文エリアと一体に見せる）、文字＝本文の文字色＋太字、
        //   下辺にアクセント色（キーワード色）の 3dp の帯
        // - 非アクティブ: 背景色をグレー寄りにくすませた背景＋やや薄い文字色で一段落とす
        // - タブバー全体の背景も非アクティブ色に揃える
        final int activeBg = prefs.colBg;
        final int activeText = prefs.colText;
        final int accent = prefs.colKeyword;
        final int inactiveBg = blendColor(prefs.colBg, 0xFF7F7F7F, 0.25f);
        final int inactiveText = android.graphics.Color.argb(150,
                android.graphics.Color.red(prefs.colText),
                android.graphics.Color.green(prefs.colText),
                android.graphics.Color.blue(prefs.colText));
        if (tabScroll != null) tabScroll.setBackgroundColor(inactiveBg);
        for (int i = 0; i < tabs.size(); i++) {
            final int idx = i;
            TabState t = tabs.get(i);
            final boolean active = (i == currentTab);
            // 「ファイル名＋×」のカスタム表示。×タップでそのタブを閉じる
            // v0.5.0: 薄くてミスタップするとの指摘を受け、タブ全体の高さと × のタッチ領域を広げた
            // v0.7.0: 縦並び（本文行＋下辺の帯）にして、アクティブタブには帯を出す
            LinearLayout tabView = new LinearLayout(this);
            tabView.setOrientation(LinearLayout.VERTICAL);
            tabView.setMinimumHeight(dp(48));
            tabView.setBackgroundColor(active ? activeBg : inactiveBg);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12), dp(6), dp(4), dp(3));
            row.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f));
            TextView nameTv = new TextView(this);
            nameTv.setText((t.dirty ? "● " : "") + t.displayName + (t.readOnly ? " (読専)" : ""));
            nameTv.setTextSize(15);
            nameTv.setPadding(0, dp(4), 0, dp(4));
            nameTv.setTextColor(active ? activeText : inactiveText);
            if (active) nameTv.setTypeface(null, Typeface.BOLD);
            nameTv.setOnClickListener(v -> switchTab(idx));
            row.addView(nameTv);
            TextView closeTv = new TextView(this);
            closeTv.setText("✕");
            closeTv.setTextSize(15);
            closeTv.setGravity(Gravity.CENTER);
            closeTv.setTextColor(active ? activeText : inactiveText);
            // × のタップ範囲は最低 40dp × 40dp を確保する（見た目の文字より広く取る）
            closeTv.setMinWidth(dp(40));
            closeTv.setMinHeight(dp(40));
            LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(40), dp(40));
            closeLp.setMargins(dp(4), 0, 0, 0);
            closeTv.setLayoutParams(closeLp);
            closeTv.setContentDescription("タブを閉じる");
            closeTv.setOnClickListener(v -> closeTab(idx));
            row.addView(closeTv);
            tabView.addView(row);
            // 下辺の帯: アクティブだけアクセント色、非アクティブは透明（高さは揃える）
            View strip = new View(this);
            strip.setBackgroundColor(active ? accent : android.graphics.Color.TRANSPARENT);
            strip.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
            tabView.addView(strip);
            tabLayout.addView(tabView);
        }
    }

    private void closeTab(int idx) {
        TabState t = tabs.get(idx);
        boolean isCurrent = idx == currentTab;
        if (isCurrent) saveCurrentTabState();
        if (t.dirty) {
            new AlertDialog.Builder(this).setTitle("未保存の変更")
                    .setMessage("「" + t.displayName + "」には未保存の変更があります。閉じますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("保存せず閉じる", (d, w) -> removeTab(idx))
                    .show();
        } else removeTab(idx);
    }

    private void removeTab(int idx) {
        tabs.remove(idx);
        if (tabs.isEmpty()) { currentTab = -1; newTab(); return; }
        currentTab = -1;
        switchTab(Math.min(idx, tabs.size() - 1));
        scheduleSessionSave();
    }

    private int countLines(String s) {
        int n = 1;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) == '\n') n++;
        return n;
    }

    // ---------- セッションの復元（v0.4.0） ----------
    /** セッション保存をデバウンス予約する（テキスト変更・タブ操作のたびに呼ばれる）。 */
    private void scheduleSessionSave() {
        if (!sessionEnabled) return;
        handler.removeCallbacks(sessionSaveRunnable);
        handler.postDelayed(sessionSaveRunnable, 800);
    }

    /** 現在のタブ一式をセッションとして即時保存する。復元OFFの間は何もしない。 */
    private void saveSessionNow() {
        if (!sessionEnabled || prefs == null || !prefs.restoreSession) return;
        if (tabs.isEmpty()) return;
        saveCurrentTabState();
        SessionStore.save(this, tabs, currentTab);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(sessionSaveRunnable);
        saveSessionNow();
    }

    /**
     * 保存済みセッションからタブを復元する。1件以上戻せたら true。
     * 失敗しても例外は外へ出さず、呼び出し側が通常の新規タブで起動できるようにする。
     */
    private boolean restoreSession() {
        try {
            SessionStore.Data d = SessionStore.load(this);
            if (d == null) return false;
            List<TabState> restored = new ArrayList<>();
            for (SessionStore.Entry e : d.tabs) {
                TabState t = buildRestoredTab(e);
                if (t != null) restored.add(t);
            }
            if (restored.isEmpty()) return false;
            tabs.addAll(restored);
            currentTab = -1;
            switchTab(Math.min(d.active, tabs.size() - 1));
            toast("前回のタブを復元しました（" + restored.size() + "件）");
            return true;
        } catch (Exception ex) {
            tabs.clear();
            currentTab = -1;
            return false;
        }
    }

    /** セッションの1件分からタブを組み立てる。戻せない場合は null。 */
    private TabState buildRestoredTab(SessionStore.Entry e) {
        try {
            TabState t = new TabState();
            t.displayName = e.displayName;
            t.language = e.language != null ? e.language : "auto";
            t.selection = e.selection;
            t.scrollX = e.scrollX;
            t.scrollY = e.scrollY;
            t.treeUriString = e.treeUriString;
            t.parentDocId = e.parentDocId;
            Uri uri = SessionStore.parseUri(e.uri);
            t.uri = uri;
            if (e.readOnly) {
                // 読み取り専用タブは本文スナップショットを持たないため、URI から開き直す。
                // 開き直せなければこのタブだけ落とす。
                if (uri == null) return null;
                byte[] bytes = readAll(uri);
                EncodingUtil.Result dec = EncodingUtil.decode(bytes);
                t.text = dec.text;
                t.charsetName = dec.charsetName;
                t.bom = dec.bom;
                t.newline = dec.newline;
                t.diskHash = Arrays.hashCode(bytes);
                t.hasDiskHash = true;
                t.readOnly = bytes.length > READONLY_SIZE;
                t.dirty = false;
                return t;
            }
            if (uri != null && !e.dirty) {
                // 保存済みで未編集のファイルタブは、ディスクから読み直して最新にする
                try {
                    byte[] bytes = readAll(uri);
                    EncodingUtil.Result dec = EncodingUtil.decode(bytes);
                    t.text = dec.text;
                    t.charsetName = dec.charsetName;
                    t.bom = dec.bom;
                    t.newline = dec.newline;
                    if (bytes.length <= READONLY_SIZE + 1024 * 1024) t.rawBytes = bytes;
                    t.diskHash = Arrays.hashCode(bytes);
                    t.hasDiskHash = true;
                    t.readOnly = bytes.length > READONLY_SIZE;
                    t.dirty = false;
                    return t;
                } catch (Exception ignored) {
                    // 権限切れ等で読み直せなければ、スナップショットで復元する（タブは消さない）
                }
            }
            // 未保存タブ・無題タブ・読み直しに失敗したタブはスナップショットの本文で復元する
            if (!e.hasText) return null;
            t.text = e.text;
            t.charsetName = e.charsetName;
            t.bom = e.bom;
            t.newline = e.newline;
            t.dirty = e.dirty;
            t.hasDiskHash = e.hasDiskHash;
            t.diskHash = e.diskHash;
            t.restoredDraft = true; // ステータスバーに「復元下書き」と出して分かるようにする
            if (e.text.length() <= READONLY_SIZE + 1024 * 1024) {
                t.rawBytes = EncodingUtil.encode(e.text, e.charsetName, e.bom, e.newline);
            }
            return t;
        } catch (Exception ex) {
            return null;
        }
    }

    // ---------- 開く ----------
    private void openPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    private void openTreePicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_TREE);
    }

    private void saveAsPicker() {
        TabState t = cur(); if (t == null) return;
        if (t.readOnly) { toast("読み取り専用のため保存できません"); return; }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TITLE, t.displayName);
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_SAVE_AS);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) { if (req == REQ_SETTINGS) { prefs = Prefs.load(this); applyPrefsToEditor(); refreshToolbar(); } return; }
        Uri uri = data.getData();
        if (req == REQ_SETTINGS) {
            prefs = Prefs.load(this); applyPrefsToEditor(); refreshToolbar();
            // セッション復元をOFFに切り替えたら、保存済みセッションは使わない（破棄する）
            if (!prefs.restoreSession) SessionStore.clear(this);
            // 設定の「アプリ内バックアップの一覧」から開くよう指示された場合
            String bakPath = data.getStringExtra(SettingsActivity.EXTRA_OPEN_BACKUP);
            if (bakPath != null) openBackupFile(new File(bakPath));
            return;
        }
        if (uri == null) return;
        try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) {}
        if (req == REQ_OPEN) openUri(uri, null, null);
        else if (req == REQ_SAVE_AS) {
            TabState t = cur(); if (t == null) return;
            t.uri = uri;
            t.displayName = queryDisplayName(uri);
            writeToTabUri(t, true);
            refreshTabs();
        } else if (req == REQ_TREE) {
            pendingTreeUri = uri;
            listTreeFiles(uri);
        }
    }

    private void listTreeFiles(Uri treeUri) {
        try {
            String rootDocId = DocumentsContract.getTreeDocumentId(treeUri);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, rootDocId);
            List<String> names = new ArrayList<>();
            List<String> docIds = new ArrayList<>();
            Cursor c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE},
                    null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    String mime = c.getString(2);
                    if (mime != null && mime.equals(DocumentsContract.Document.MIME_TYPE_DIR)) continue;
                    docIds.add(c.getString(0)); names.add(c.getString(1));
                }
                c.close();
            }
            if (names.isEmpty()) { toast("フォルダ内にファイルが見つかりませんでした"); return; }
            new AlertDialog.Builder(this).setTitle("フォルダ内のファイル")
                    .setItems(names.toArray(new String[0]), (d, w) -> {
                        Uri docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docIds.get(w));
                        openUri(docUri, treeUri.toString(), rootDocId);
                    }).show();
        } catch (Exception e) {
            toast("フォルダを開けませんでした: " + e.getMessage());
        }
    }

    private String queryDisplayName(Uri uri) {
        try {
            Cursor c = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null) { if (c.moveToFirst()) { String n = c.getString(0); c.close(); if (n != null) return n; } c.close(); }
        } catch (Exception ignored) {}
        String last = uri.getLastPathSegment();
        if (last == null) return "無題.txt";
        int slash = last.lastIndexOf('/');
        return slash >= 0 ? last.substring(slash + 1) : last;
    }

    private byte[] readAll(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("開けませんでした");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192]; int r;
        while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
        in.close();
        return out.toByteArray();
    }

    private void openUri(Uri uri, String treeUriString, String parentDocId) {
        try {
            byte[] bytes = readAll(uri);
            // 既に同じURIが開いていれば切り替える
            for (int i = 0; i < tabs.size(); i++) {
                if (uri.equals(tabs.get(i).uri)) { switchTab(i); return; }
            }
            saveCurrentTabState();
            TabState t = new TabState();
            t.uri = uri;
            t.displayName = queryDisplayName(uri);
            t.treeUriString = treeUriString;
            t.parentDocId = parentDocId;
            if (bytes.length <= READONLY_SIZE + 1024 * 1024) t.rawBytes = bytes;
            EncodingUtil.Result dec = EncodingUtil.decode(bytes);
            t.text = dec.text;
            t.charsetName = dec.charsetName;
            t.bom = dec.bom;
            t.newline = dec.newline;
            t.diskHash = Arrays.hashCode(bytes);
            t.hasDiskHash = true;
            t.readOnly = bytes.length > READONLY_SIZE;
            tabs.add(t);
            // 空の無題タブだけの場合は置き換える
            if (tabs.size() == 2 && tabs.get(0).uri == null && !tabs.get(0).dirty && tabs.get(0).text.isEmpty()) {
                tabs.remove(0);
                currentTab = -1; // エディタ表示中だった無題タブの内容で新タブを上書きしないため
            }
            switchTab(tabs.size() - 1);
            if (bytes.length > READONLY_SIZE) {
                new AlertDialog.Builder(this).setTitle("大きなファイル")
                        .setMessage("5MBを超えているため、読み取り専用で開きました。").setPositiveButton("OK", null).show();
            } else if (bytes.length > WARN_SIZE) {
                new AlertDialog.Builder(this).setTitle("大きなファイル")
                        .setMessage("2MBを超えています。動作が重くなる場合があります。").setPositiveButton("OK", null).show();
            }
        } catch (Exception e) {
            toast("開けませんでした: " + e.getMessage());
        }
    }

    /**
     * アプリ内バックアップを新規タブで開く（v0.3.0）。
     * uri は持たせないため、そのまま「保存」すると保存先の選択（別名保存）になり、
     * 元の場所・名前で保存すれば復元になる。開いた時点では未保存扱いにしない。
     */
    private void openBackupFile(File f) {
        try {
            if (f == null || !f.exists()) { toast("バックアップが見つかりませんでした"); return; }
            byte[] bytes;
            try (InputStream in = new FileInputStream(f)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192]; int r;
                while ((r = in.read(buf)) != -1) out.write(buf, 0, r);
                bytes = out.toByteArray();
            }
            saveCurrentTabState();
            TabState t = new TabState();
            t.uri = null;
            t.displayName = f.getName();
            if (bytes.length <= READONLY_SIZE + 1024 * 1024) t.rawBytes = bytes;
            EncodingUtil.Result dec = EncodingUtil.decode(bytes);
            t.text = dec.text;
            t.charsetName = dec.charsetName;
            t.bom = dec.bom;
            t.newline = dec.newline;
            t.readOnly = bytes.length > READONLY_SIZE;
            t.dirty = false;
            tabs.add(t);
            switchTab(tabs.size() - 1);
            toast("バックアップを開きました。復元するには「名前を付けて保存」で元の場所・名前で保存してください");
        } catch (Exception e) {
            toast("バックアップを開けませんでした: " + e.getMessage());
        }
    }

    // ---------- 保存 ----------
    private void saveCurrent(boolean forceExternal) {
        TabState t = cur(); if (t == null) return;
        saveCurrentTabState();
        if (t.readOnly) { toast("読み取り専用のため保存できません"); return; }
        if (t.uri == null) { saveAsPicker(); return; }
        if (!forceExternal && t.hasDiskHash) {
            try {
                byte[] now = readAll(t.uri);
                if (Arrays.hashCode(now) != t.diskHash) {
                    new AlertDialog.Builder(this).setTitle("外部で変更されています")
                            .setMessage("このファイルは他のアプリで変更されています。上書き保存しますか？")
                            .setNegativeButton("キャンセル", null)
                            .setPositiveButton("上書き保存", (d, w) -> saveCurrent(true))
                            .show();
                    return;
                }
            } catch (Exception ignored) {}
        }
        writeToTabUri(t, false);
    }

    private void writeToTabUri(TabState t, boolean isSaveAs) {
        String backupNote = null;
        boolean backupFailed = false;
        try {
            if (prefs.backupEnabled && t.uri != null && !isSaveAs) {
                BackupResult r = makeBackup(t);
                backupNote = r.note;
                backupFailed = !r.ok;
            }
            byte[] bytes = EncodingUtil.encode(t.text, t.charsetName, t.bom, t.newline);
            OutputStream out = getContentResolver().openOutputStream(t.uri, "wt");
            if (out == null) throw new Exception("保存先を開けませんでした");
            out.write(bytes); out.close();
            t.diskHash = Arrays.hashCode(bytes); t.hasDiskHash = true;
            t.rawBytes = bytes;
            t.dirty = false;
            t.restoredDraft = false; // 保存できたら通常のファイルタブに戻る
            String msg = "保存しました" + (backupNote != null ? "（" + backupNote + "）" : "");
            Toast.makeText(this, msg, backupFailed ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            toast("保存できませんでした: " + e.getMessage());
        }
        refreshTabs(); updateStatus();
        scheduleSessionSave();
    }

    /** 保存先フォルダの表示名（トースト用）。ツリーURIのドキュメントID末尾から作る。 */
    private String backupFolderLabel() {
        if (prefs.backupFolderName != null && !prefs.backupFolderName.isEmpty()) return prefs.backupFolderName;
        if (prefs.backupFolderUri == null) return "指定";
        try {
            String docId = DocumentsContract.getTreeDocumentId(Uri.parse(prefs.backupFolderUri));
            int cut = Math.max(docId.lastIndexOf('/'), docId.lastIndexOf(':'));
            String name = (cut >= 0 && cut + 1 < docId.length()) ? docId.substring(cut + 1) : docId;
            return name.isEmpty() ? "指定" : name;
        } catch (Exception e) {
            return "指定";
        }
    }

    /** バックアップの結果。ok=false の時は note に失敗理由を含む。 */
    private static class BackupResult {
        final boolean ok; final String note;
        BackupResult(boolean ok, String note) { this.ok = ok; this.note = note; }
    }

    /**
     * 案C: ツリー権限があれば隣に .bak、無ければアプリ内フォルダへ。
     * 例外は握り潰さず、結果（場所／失敗理由）を呼び出し側へ返す。
     */
    private BackupResult makeBackup(TabState t) {
        byte[] current;
        try {
            current = readAll(t.uri);
        } catch (Exception e) {
            return new BackupResult(false, "バックアップ失敗: 元ファイルを読めませんでした（" + e.getMessage() + "）");
        }
        String bakName = t.displayName + ".bak";
        String neighborError = null;
        String folderError = null;
        // v0.3.0: 設定で「バックアップ保存先フォルダ」が選ばれている場合は、隣の次に
        // そのフォルダへ作る（ファイルマネージャから見える場所）。隣に作れた場合はそちらが優先。
        boolean hasNeighborRoute = (t.treeUriString != null && t.parentDocId != null);
        if (!hasNeighborRoute && prefs.backupFolderUri != null && !prefs.backupFolderUri.isEmpty()) {
            try {
                Uri tree = Uri.parse(prefs.backupFolderUri);
                String rootDocId = DocumentsContract.getTreeDocumentId(tree);
                Uri existing = findChild(tree, rootDocId, bakName);
                Uri target;
                if (existing != null) target = existing;
                else {
                    Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootDocId);
                    target = DocumentsContract.createDocument(getContentResolver(), parentUri, "application/octet-stream", bakName);
                }
                if (target == null) throw new Exception("バックアップ先を作成できませんでした");
                OutputStream out = getContentResolver().openOutputStream(target, "wt");
                if (out == null) throw new Exception("バックアップ先を開けませんでした");
                out.write(current); out.close();
                return new BackupResult(true, "バックアップ: " + backupFolderLabel() + "フォルダに保存");
            } catch (Exception e) {
                folderError = e.getMessage(); // 保存先フォルダに作れなければアプリ内へフォールバック
            }
        }
        if (t.treeUriString != null && t.parentDocId != null) {
            try {
                Uri tree = Uri.parse(t.treeUriString);
                Uri existing = findChild(tree, t.parentDocId, bakName);
                Uri target;
                if (existing != null) target = existing;
                else {
                    Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, t.parentDocId);
                    target = DocumentsContract.createDocument(getContentResolver(), parentUri, "application/octet-stream", bakName);
                }
                if (target == null) throw new Exception("バックアップ先を作成できませんでした");
                OutputStream out = getContentResolver().openOutputStream(target, "wt");
                if (out == null) throw new Exception("バックアップ先を開けませんでした");
                out.write(current); out.close();
                return new BackupResult(true, "バックアップ: 隣に .bak を作成");
            } catch (Exception e) {
                neighborError = e.getMessage(); // 隣に作れなければアプリ内へフォールバック
            }
        }
        try {
            File dir = new File(getFilesDir(), "backups");
            if (!dir.exists() && !dir.mkdirs()) throw new Exception("アプリ内フォルダを作成できませんでした");
            File f = new File(dir, bakName.replaceAll("[/\\\\]", "_"));
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(current); fos.close();
            if (folderError != null) {
                return new BackupResult(true, "バックアップ: アプリ内に保存（指定フォルダへの作成に失敗: " + folderError + "）");
            }
            return new BackupResult(true, "バックアップ: アプリ内に保存");
        } catch (Exception e) {
            String reason = e.getMessage();
            if (neighborError != null) reason = "隣への作成: " + neighborError + " / アプリ内: " + reason;
            if (folderError != null) reason = "指定フォルダへの作成: " + folderError + " / アプリ内: " + reason;
            return new BackupResult(false, "バックアップ失敗: " + reason);
        }
    }

    private Uri findChild(Uri tree, String parentDocId, String name) {
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocId);
            Cursor c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            if (c != null) {
                while (c.moveToNext()) {
                    if (name.equals(c.getString(1))) {
                        Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
                        c.close(); return u;
                    }
                }
                c.close();
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ---------- 編集 ----------
    private void undo() {
        TabState t = cur(); if (t == null || t.undoStack.isEmpty()) { toast("これ以上戻せません"); return; }
        t.redoStack.push(editor.getText().toString());
        String s = t.undoStack.pop();
        suppressWatch = true; editor.setText(s); suppressWatch = false;
        editor.setSelection(Math.min(editor.length(), s.length()));
        t.dirty = true; applyHighlight(); refreshTabs();
        scheduleSessionSave();
    }

    private void redo() {
        TabState t = cur(); if (t == null || t.redoStack.isEmpty()) { toast("これ以上進めません"); return; }
        t.undoStack.push(editor.getText().toString());
        String s = t.redoStack.pop();
        suppressWatch = true; editor.setText(s); suppressWatch = false;
        t.dirty = true; applyHighlight(); refreshTabs();
        scheduleSessionSave();
    }

    private void pushUndoNow() {
        TabState t = cur(); if (t == null) return;
        t.undoStack.push(editor.getText().toString());
        t.redoStack.clear();
    }

    private void gotoLine() {
        TabState t = cur(); if (t == null) return;
        EditText input = new EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("行番号（1〜" + countLines(editor.getText().toString()) + "）");
        new AlertDialog.Builder(this).setTitle("行へ移動").setView(input)
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("移動", (d, w) -> {
                    try {
                        int line = Integer.parseInt(input.getText().toString());
                        String text = editor.getText().toString();
                        int pos = 0, curLine = 1;
                        while (curLine < line && pos < text.length()) { if (text.charAt(pos) == '\n') curLine++; pos++; }
                        editor.setSelection(pos);
                        editor.requestFocus();
                    } catch (Exception ignored) {}
                }).show();
    }

    private void applyHighlight() {
        TabState t = cur(); if (t == null) return;
        // 検索マッチのスパンと競合しないよう、ハイライトは前景色のみ
        SyntaxHighlighter.apply(editor.getText(), t.effectiveLanguage(), prefs);
        applyTabStops();
    }

    /**
     * タブ幅（表示幅）の適用。本文中の各 '\t' に TabStopSpan.Standard を付ける。
     * - タブストップ位置は絶対座標で「行頭から (次のタブ幅倍数) × 1文字幅」。
     *   1文字幅は等幅フォントの "M" の実測幅。列計算は文字数ベース（全角文字も1文字として数える割り切り）。
     * - ハイライト（ForegroundColorSpan）と検索マッチ（BackgroundColorSpan）とは別種のスパンなので競合しない。
     *   再適用はハイライト再解析と同じタイミング（入力停止後の遅延実行・タブ切替・設定反映）に行う。
     * - ファイル内容は変更しない（表示のみ）。
     */
    private void applyTabStops() {
        Editable e = editor.getText();
        if (e == null || e.length() == 0) return;
        TabStopSpan.Standard[] old = e.getSpans(0, e.length(), TabStopSpan.Standard.class);
        for (TabStopSpan.Standard s : old) e.removeSpan(s);
        if (e.length() > SyntaxHighlighter.MAX_HIGHLIGHT_CHARS) return;
        float charW = editor.getPaint().measureText("M");
        if (charW <= 0) return;
        int tw = prefs.tabWidth;
        String s = e.toString();
        int col = 0; // 行頭からの列（文字数ベース）
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') { col = 0; continue; }
            if (c == '\t') {
                int stopCol = (col / tw + 1) * tw;
                int stopPx = Math.round(stopCol * charW);
                e.setSpan(new TabStopSpan.Standard(stopPx), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                col = stopCol;
            } else {
                col++;
            }
        }
    }

    private void applyPrefsToEditor() {
        if (editor == null) return;
        // 背景色は背景レイヤーが描く（エディタ本体の背景は透明のまま）
        bgView.setColors(prefs.colBg, prefs.colCurrentLine);
        bgView.setCurrentLineMode(prefs.currentLineMode);
        overlay.setCurrentLine(prefs.colCurrentLine, prefs.currentLineMode);
        overlay.setMarkColor(prefs.colLineNumText);
        overlay.setInvisibleMarks(prefs.showNewlineMark, prefs.showTabMark, prefs.showZenkakuMark);
        gutter.setColors(prefs.colLineNumBg, prefs.colLineNumText);
        gutter.setShowNumbers(prefs.showLineNumbers);
        editor.setTextColor(prefs.colText);
        editor.setHighlightColor(prefs.colSelection);
        editor.setTextSize(prefs.fontSizeSp);
        // 折り返しOFFでも EditText 自身にはスクロールさせない（全文を広げて親スクロールに任せる）
        editor.setHorizontallyScrolling(false);
        gutter.markNumbersDirty();
        updateGutterWidth();
        updateEditorWidth();
        invalidateEditorLayers();
        applyHighlight();
        updateStatus();
    }

    // ---------- 検索・置換 ----------
    private Pattern buildPattern() throws PatternSyntaxException {
        String q = searchEdit.getText().toString();
        if (q.isEmpty()) return null;
        int flags = caseCheck.isChecked() ? 0 : Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        if (regexCheck.isChecked()) return Pattern.compile(q, flags);
        return Pattern.compile(Pattern.quote(q), flags);
    }

    private void computeMatches() {
        matches.clear(); matchIndex = -1;
        clearMatchSpans();
        Pattern p;
        try { p = buildPattern(); }
        catch (PatternSyntaxException e) { searchInfo.setText("正規表現エラー: " + e.getDescription()); return; }
        if (p == null) { searchInfo.setText(""); return; }
        Matcher m = p.matcher(editor.getText());
        while (m.find()) {
            matches.add(new int[]{m.start(), m.end()});
            if (m.end() == m.start()) break;
        }
        Editable ed = editor.getText();
        for (int[] mm : matches) {
            if (mm[1] > mm[0]) ed.setSpan(new MatchSpan(prefs.colSearchMatch), mm[0], mm[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        searchInfo.setText(matches.size() + " 件");
    }

    private void clearMatchSpans() {
        Editable ed = editor.getText();
        if (ed == null) return;
        MatchSpan[] spans = ed.getSpans(0, ed.length(), MatchSpan.class);
        for (MatchSpan s : spans) ed.removeSpan(s);
    }

    private void selectMatch(int idx) {
        if (idx < 0 || idx >= matches.size()) return;
        matchIndex = idx;
        int[] mm = matches.get(idx);
        editor.setSelection(mm[0], mm[1]);
        editor.requestFocus();
        searchInfo.setText((idx + 1) + " / " + matches.size() + " 件");
    }

    private void findNext() {
        computeMatches();
        if (matches.isEmpty()) return;
        int from = editor.getSelectionEnd();
        int idx = 0;
        for (int i = 0; i < matches.size(); i++) { if (matches.get(i)[0] >= from) { idx = i; break; } if (i == matches.size() - 1) idx = 0; }
        // 末尾まで無ければ先頭へ
        boolean found = false;
        for (int i = 0; i < matches.size(); i++) if (matches.get(i)[0] >= from) { found = true; break; }
        if (!found) idx = 0;
        selectMatch(idx);
    }

    private void findPrev() {
        computeMatches();
        if (matches.isEmpty()) return;
        int from = editor.getSelectionStart();
        int idx = matches.size() - 1;
        for (int i = matches.size() - 1; i >= 0; i--) { if (matches.get(i)[1] <= from) { idx = i; break; } if (i == 0) idx = matches.size() - 1; }
        boolean found = false;
        for (int i = 0; i < matches.size(); i++) if (matches.get(i)[1] <= from) { found = true; break; }
        if (!found) idx = matches.size() - 1;
        selectMatch(idx);
    }

    private void replaceOne() {
        TabState t = cur(); if (t == null || t.readOnly) return;
        Pattern p;
        try { p = buildPattern(); } catch (PatternSyntaxException e) { searchInfo.setText("正規表現エラー: " + e.getDescription()); return; }
        if (p == null) return;
        int s = editor.getSelectionStart(), e = editor.getSelectionEnd();
        String sel = editor.getText().subSequence(s, e).toString();
        Matcher m = p.matcher(sel);
        if (s != e && m.matches()) {
            String rep = replaceEdit.getText().toString();
            // 正規表現時はグループ参照（$1等）を活かすため replaceFirst を使う
            String newText = regexCheck.isChecked() ? p.matcher(sel).replaceFirst(rep) : rep;
            pushUndoNow();
            suppressWatch = true;
            editor.getText().replace(s, e, newText);
            suppressWatch = false;
            t.dirty = true;
        }
        findNext();
    }

    private void replaceAll() {
        TabState t = cur(); if (t == null || t.readOnly) return;
        Pattern p;
        try { p = buildPattern(); } catch (PatternSyntaxException e) { searchInfo.setText("正規表現エラー: " + e.getDescription()); return; }
        if (p == null) return;
        String text = editor.getText().toString();
        String rep = replaceEdit.getText().toString();
        String result;
        int count;
        if (regexCheck.isChecked()) {
            Matcher m = p.matcher(text);
            count = 0; while (m.find()) { count++; if (m.end() == m.start()) break; }
            result = p.matcher(text).replaceAll(rep);
        } else {
            String q = searchEdit.getText().toString();
            count = 0; int idx = 0;
            String hay = caseCheck.isChecked() ? text : text.toLowerCase();
            String needle = caseCheck.isChecked() ? q : q.toLowerCase();
            while ((idx = hay.indexOf(needle, idx)) >= 0) { count++; idx += Math.max(1, needle.length()); }
            result = text.replace(q, rep);
            if (!caseCheck.isChecked()) {
                // 大文字小文字を区別しない一括置換は正規表現経由で行う
                Pattern pi = Pattern.compile(Pattern.quote(q), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
                result = pi.matcher(text).replaceAll(Matcher.quoteReplacement(rep));
            }
        }
        if (count == 0) { searchInfo.setText("0 件"); return; }
        pushUndoNow(); // すべて置換はアンドゥ1回で戻せる
        suppressWatch = true;
        editor.setText(result);
        suppressWatch = false;
        t.dirty = true;
        searchInfo.setText(count + " 件を置換しました");
        applyHighlight(); refreshTabs();
        scheduleSessionSave();
    }

    // ---------- ステータス／情報ダイアログ ----------
    private void updateStatus() {
        if (statusText == null) return;
        TabState t = cur();
        if (t == null) { statusText.setText(""); return; }
        String text = editor.getText().toString();
        int sel = Math.min(editor.getSelectionStart(), text.length());
        int line = 1, col = 1;
        for (int i = 0; i < sel; i++) { if (text.charAt(i) == '\n') { line++; col = 1; } else col++; }
        String enc = t.charsetName + (t.bom ? " BOM" : "");
        statusText.setText(line + "行 " + col + "列  " + enc + "  " + t.newline
                + "  " + langLabel(t.effectiveLanguage()) + (t.readOnly ? "  読み取り専用" : "") + (t.dirty ? "  未保存" : "")
                + (t.restoredDraft ? "  復元下書き" : ""));
    }

    private String langLabel(String l) {
        switch (l) {
            case "html": return "HTML"; case "php": return "PHP"; case "js": return "JavaScript";
            case "py": return "Python"; case "json": return "JSON"; case "md": return "Markdown";
            case "css": return "CSS"; default: return "テキスト";
        }
    }

    private void showTabInfoDialog() {
        TabState t = cur(); if (t == null) return;
        String[] items = {"文字コードを変更（保存用）", "文字コードを指定して開き直す", "改行コードを変更", "言語（ハイライト）を変更"};
        new AlertDialog.Builder(this).setTitle(t.displayName).setItems(items, (d, w) -> {
            if (w == 0) chooseEncoding(false);
            else if (w == 1) chooseEncoding(true);
            else if (w == 2) chooseNewline();
            else chooseLanguage();
        }).show();
    }

    private void chooseEncoding(boolean reload) {
        TabState t = cur(); if (t == null) return;
        new AlertDialog.Builder(this).setTitle(reload ? "文字コードを指定して開き直す" : "文字コード（保存用）")
                .setItems(EncodingUtil.ENCODINGS, (d, w) -> {
                    String label = EncodingUtil.ENCODINGS[w];
                    if (reload) {
                        byte[] bytes = t.rawBytes;
                        if (bytes == null && t.uri != null) { try { bytes = readAll(t.uri); } catch (Exception ignored) {} }
                        if (bytes == null) { toast("元のデータを読み直せませんでした"); return; }
                        EncodingUtil.Result r = EncodingUtil.decodeAs(bytes, label);
                        t.charsetName = r.charsetName; t.bom = r.bom; t.newline = r.newline;
                        suppressWatch = true; editor.setText(r.text); suppressWatch = false;
                        t.text = r.text; t.dirty = false;
                        applyHighlight();
                    } else {
                        t.bom = label.equals("UTF-8 BOM");
                        t.charsetName = t.bom ? "UTF-8" : label;
                        t.dirty = true;
                    }
                    updateStatus(); refreshTabs();
                }).show();
    }

    private void chooseNewline() {
        TabState t = cur(); if (t == null) return;
        String[] items = {"LF", "CRLF", "CR"};
        new AlertDialog.Builder(this).setTitle("改行コード（保存用）").setItems(items, (d, w) -> {
            t.newline = items[w]; t.dirty = true; updateStatus(); refreshTabs();
        }).show();
    }

    private void chooseLanguage() {
        TabState t = cur(); if (t == null) return;
        String[] labels = {"自動（拡張子）", "テキスト", "HTML", "PHP", "JavaScript", "Python", "JSON", "Markdown", "CSS"};
        String[] codes = {"auto", "plain", "html", "php", "js", "py", "json", "md", "css"};
        new AlertDialog.Builder(this).setTitle("言語（ハイライト）").setItems(labels, (d, w) -> {
            t.language = codes[w]; applyHighlight(); updateStatus();
        }).show();
    }

    // ---------- キーボードショートカット ----------
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.isCtrlPressed()) {
            switch (event.getKeyCode()) {
                case KeyEvent.KEYCODE_S: saveCurrent(false); return true;
                case KeyEvent.KEYCODE_F: toggleSearchBar(true); return true;
                case KeyEvent.KEYCODE_H: toggleSearchBar(true); if (replaceEdit != null) replaceEdit.requestFocus(); return true;
                case KeyEvent.KEYCODE_Z: if (event.isShiftPressed()) redo(); else undo(); return true;
                case KeyEvent.KEYCODE_Y: redo(); return true;
                case KeyEvent.KEYCODE_N: newTab(); return true;
                case KeyEvent.KEYCODE_O: openPicker(); return true;
                case KeyEvent.KEYCODE_G: gotoLine(); return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        TabState t = cur();
        if (t != null && t.dirty) {
            new AlertDialog.Builder(this).setTitle("未保存の変更")
                    .setMessage("未保存の変更があります。終了しますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("保存せず終了", (d, w) -> finish())
                    .show();
        } else super.onBackPressed();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
