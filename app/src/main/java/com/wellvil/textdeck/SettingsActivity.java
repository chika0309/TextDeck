package com.wellvil.textdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/**
 * 設定画面（v0.4.0 リニューアル）。
 * セクションごとのカード（角丸）の中に「項目名（左）＋値（右）＋›」の行を並べ、
 * ON/OFF は行右側の Switch で直接切り替えるモダンな構成。
 * 画面の色は端末のダーク／ライトに追随させ、エディタ本文の色設定とは混ぜない。
 */
public class SettingsActivity extends Activity {
    /** 一覧から選ばれたアプリ内バックアップのパスを MainActivity へ返すための extra キー。 */
    public static final String EXTRA_OPEN_BACKUP = "openBackupPath";
    private static final int REQ_BACKUP_FOLDER = 2001;
    private static final int REQ_TOOLBAR_CUSTOMIZE = 2002;

    private Prefs prefs;
    private LinearLayout root;

    // 画面テーマ色（端末のダーク／ライトで切り替える）
    private int colScreenBg, colCardBg, colText, colSubText, colAccent, colDivider;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        UpdateChecker.maybeCheckAsync(this);
        build();
    }

    private void initColors() {
        boolean dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            colScreenBg = Color.parseColor("#121212");
            colCardBg = Color.parseColor("#1E1E1E");
            colText = Color.parseColor("#E0E0E0");
            colSubText = Color.parseColor("#9E9E9E");
            colAccent = Color.parseColor("#90CAF9");
            colDivider = Color.parseColor("#333333");
        } else {
            colScreenBg = Color.parseColor("#F2F2F7");
            colCardBg = Color.WHITE;
            colText = Color.parseColor("#212121");
            colSubText = Color.parseColor("#757575");
            colAccent = Color.parseColor("#1565C0");
            colDivider = Color.parseColor("#E0E0E0");
        }
    }

    private void build() {
        initColors();
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(colScreenBg);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(16));
        sv.addView(root);
        setContentView(sv);

        // ---------- 表示 ----------
        LinearLayout cardDisplay = addSection("表示");
        addSwitchRow(cardDisplay, "行番号を表示", prefs.showLineNumbers, v -> { prefs.showLineNumbers = v; save(); }, true);
        addSwitchRow(cardDisplay, "テキストを折り返す", prefs.wrap, v -> { prefs.wrap = v; save(); }, true);
        addSwitchRow(cardDisplay, "ツールバーを表示", prefs.toolbarVisible, v -> { prefs.toolbarVisible = v; save(); }, true);
        addValueRow(cardDisplay, "ツールバーの位置", prefs.toolbarBottom ? "下" : "上", v -> {
            String[] items = {"上", "下"};
            new AlertDialog.Builder(this).setTitle("ツールバーの位置").setItems(items, (d, w) -> {
                prefs.toolbarBottom = (w == 1); save(); rebuild();
            }).show();
        }, true);
        addValueRow(cardDisplay, "ツールバーをカスタマイズ", toolbarLayoutLabel(), v -> {
            startActivityForResult(new Intent(this, ToolbarCustomizeActivity.class), REQ_TOOLBAR_CUSTOMIZE);
        }, true);
        addValueRow(cardDisplay, "現在行の表示", currentLineLabel(), v -> {
            String[] items = {"背景色", "下線のみ", "なし"};
            new AlertDialog.Builder(this).setTitle("現在行の表示").setItems(items, (d, w) -> {
                prefs.currentLineMode = w; save(); rebuild();
            }).show();
        }, true);
        addValueRow(cardDisplay, "フォントサイズ", prefs.fontSizeSp + "sp", v -> {
            String[] items = {"11", "13", "15", "17", "19", "22", "26"};
            new AlertDialog.Builder(this).setTitle("フォントサイズ").setItems(items, (d, w) -> {
                prefs.fontSizeSp = Integer.parseInt(items[w]); save(); rebuild();
            }).show();
        }, true);
        addValueRow(cardDisplay, "タブ幅", String.valueOf(prefs.tabWidth), v -> {
            String[] items = {"2", "4", "8"};
            new AlertDialog.Builder(this).setTitle("タブ幅（タブ1つが何文字分か）").setItems(items, (d, w) -> {
                prefs.tabWidth = Integer.parseInt(items[w]); save(); rebuild();
            }).show();
        }, false);

        // ---------- 見えない文字の表示 ----------
        LinearLayout cardMarks = addSection("見えない文字の表示");
        addSwitchRow(cardMarks, "改行マークを表示", prefs.showNewlineMark, v -> { prefs.showNewlineMark = v; save(); }, true);
        addSwitchRow(cardMarks, "タブマークを表示", prefs.showTabMark, v -> { prefs.showTabMark = v; save(); }, true);
        addSwitchRow(cardMarks, "全角スペースを表示", prefs.showZenkakuMark, v -> { prefs.showZenkakuMark = v; save(); }, false);

        // ---------- テーマ ----------
        // v0.5.0: 色はテーマ別パレットで保存される。現在のテーマが分かる表示にし、
        // 現在のテーマだけをデフォルトへ戻す操作もここに置く。
        LinearLayout cardTheme = addSection("テーマ");
        addValueRow(cardTheme, "テーマ", prefs.isDarkTheme() ? "ダーク" : "ライト", v -> {
            String[] items = {"ライト", "ダーク"};
            new AlertDialog.Builder(this).setTitle("テーマ")
                    .setSingleChoiceItems(items, prefs.isDarkTheme() ? 1 : 0, (d, w) -> {
                        prefs.applyTheme(w == 1 ? Prefs.THEME_DARK : Prefs.THEME_LIGHT);
                        save(); d.dismiss(); rebuild();
                    }).show();
        }, true);
        addValueRow(cardTheme, "現在のテーマの色をデフォルトに戻す", "", v -> {
            new AlertDialog.Builder(this)
                    .setTitle("色をデフォルトに戻す")
                    .setMessage("現在のテーマ（" + (prefs.isDarkTheme() ? "ダーク" : "ライト")
                            + "）の色設定だけをデフォルトに戻します。もう一方のテーマの色には影響しません。")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("戻す", (d, w) -> { prefs.resetCurrentThemeColors(); save(); rebuild(); })
                    .show();
        }, false);
        addNoteInCard(cardTheme, "色の変更はテーマごとに保存されます。テーマを切り替えても、もう一方のテーマで設定した色は残ります。");

        // ---------- 色の変更 ----------
        LinearLayout cardColors = addSection("色の変更");
        addColorRow(cardColors, "背景色", prefs.colBg, c -> { prefs.colBg = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "文字色", prefs.colText, c -> { prefs.colText = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "行番号の背景", prefs.colLineNumBg, c -> { prefs.colLineNumBg = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "行番号の文字", prefs.colLineNumText, c -> { prefs.colLineNumText = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "現在行", prefs.colCurrentLine, c -> { prefs.colCurrentLine = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "選択範囲", prefs.colSelection, c -> { prefs.colSelection = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "検索マッチ", prefs.colSearchMatch, c -> { prefs.colSearchMatch = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "キーワード", prefs.colKeyword, c -> { prefs.colKeyword = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "文字列", prefs.colString, c -> { prefs.colString = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "コメント", prefs.colComment, c -> { prefs.colComment = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "数値", prefs.colNumber, c -> { prefs.colNumber = c; save(); rebuild(); }, true);
        addColorRow(cardColors, "タグ／見出し等", prefs.colTag, c -> { prefs.colTag = c; save(); rebuild(); }, false);

        // ---------- 起動（セッション） ----------
        LinearLayout cardSession = addSection("起動");
        addSwitchRow(cardSession, "前回のタブを復元する", prefs.restoreSession, v -> { prefs.restoreSession = v; save(); }, false);
        addNoteInCard(cardSession, "開いていたタブと未保存の下書きを保存し、次回起動時に復元します。");

        // ---------- 保存 ----------
        LinearLayout cardSave = addSection("保存");
        addSwitchRow(cardSave, "保存時にバックアップを作る", prefs.backupEnabled, v -> { prefs.backupEnabled = v; save(); }, true);
        addValueRow(cardSave, "バックアップ保存先フォルダ", backupFolderLabel(), v -> {
            if (prefs.backupFolderUri == null) {
                pickBackupFolder();
            } else {
                String[] items = {"フォルダを変更する", "未設定に戻す（アプリ内に保存）"};
                new AlertDialog.Builder(this).setTitle("バックアップ保存先フォルダ")
                        .setItems(items, (d, w) -> {
                            if (w == 0) pickBackupFolder();
                            else { prefs.backupFolderUri = null; prefs.backupFolderName = null; save(); rebuild(); }
                        }).show();
            }
        }, true);
        addValueRow(cardSave, "アプリ内バックアップの一覧", "", v -> showInternalBackups(), true);
        addValueRow(cardSave, "新規ファイルの文字コード", prefs.defaultEncoding + (prefs.defaultBom ? " BOM" : ""), v -> {
            new AlertDialog.Builder(this).setTitle("新規ファイルの文字コード")
                    .setItems(EncodingUtil.ENCODINGS, (d, w) -> {
                        String label = EncodingUtil.ENCODINGS[w];
                        prefs.defaultBom = label.equals("UTF-8 BOM");
                        prefs.defaultEncoding = prefs.defaultBom ? "UTF-8" : label;
                        save(); rebuild();
                    }).show();
        }, true);
        addValueRow(cardSave, "新規ファイルの改行コード", prefs.defaultNewline, v -> {
            String[] items = {"LF", "CRLF", "CR"};
            new AlertDialog.Builder(this).setTitle("新規ファイルの改行コード").setItems(items, (d, w) -> {
                prefs.defaultNewline = items[w]; save(); rebuild();
            }).show();
        }, false);
        addNoteBelow("フォルダを選ぶと、元ファイルの隣に作れない場合のバックアップも、そのフォルダ内に .bak として作ります（ファイルマネージャから見える場所です）。未設定の場合はアプリ内に保存します。");
        addNoteBelow("アプリ内バックアップは、一覧でタップすると新しいタブで開いて中身を確認できます。元に戻したい場合は、開いたタブを「名前を付けて保存」で元の場所・名前で保存してください。");

        // ---------- アップデート (v0.6.1) ----------
        LinearLayout cardUpdate = addSection("アップデート");
        addValueRow(cardUpdate, "アップデートを確認", updateStatusLabel(), v -> {
            Toast.makeText(this, "確認しています…", Toast.LENGTH_SHORT).show();
            UpdateChecker.checkNowAsync(this, () -> runOnUiThread(() -> {
                // v0.7.2: 照会に失敗した時は「最新の状態です」と誤表示しない
                String msg;
                if (UpdateChecker.lastResult(this) == UpdateChecker.RESULT_FAIL) {
                    msg = "確認できませんでした（通信エラー）。時間をおいて再度お試しください";
                } else if (UpdateChecker.hasUpdate(this)) {
                    msg = "新しいバージョン v" + UpdateChecker.latestVersion(this) + " があります";
                } else {
                    msg = "確認しました（最新の状態です）";
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                rebuild();
            }));
        }, true);
        addValueRow(cardUpdate, "ダウンロードページを開く", "GitHub Releases", v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse(UpdateChecker.latestUrl(this))));
            } catch (Exception e) {
                Toast.makeText(this, "開けるブラウザがありません。下のアドレスを使ってください",
                        Toast.LENGTH_LONG).show();
            }
        }, false);
        addNoteInCard(cardUpdate, UpdateChecker.latestUrl(this));
        // v0.7.2: 直近の照会が失敗していれば、理由 (HTTPコード等) を小さく出す
        if (UpdateChecker.lastResult(this) == UpdateChecker.RESULT_FAIL) {
            int code = UpdateChecker.lastHttpCode(this);
            addNoteInCard(cardUpdate, "前回の確認に失敗しました（"
                    + (code > 0 ? "HTTP " + code : "通信エラー")
                    + "）。時間をおいて「アップデートを確認」を押してください。");
        }

        TextView ver = new TextView(this);
        ver.setText("TextDeck v" + UpdateChecker.currentVersion(this) + "\n作者: wellvil");
        ver.setTextSize(12);
        ver.setTextColor(colSubText);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(20), 0, dp(8));
        root.addView(ver);
    }

    /** アップデート欄の状態表示 (右側の値)。 */
    private String updateStatusLabel() {
        // v0.7.2: 直近の照会が失敗なら、失敗と分かる表示にする (「最新版です」と誤表示しない)
        if (UpdateChecker.lastResult(this) == UpdateChecker.RESULT_FAIL) {
            long at = UpdateChecker.lastFailAt(this) > 0
                    ? UpdateChecker.lastFailAt(this) : UpdateChecker.lastCheckAt(this);
            if (at > 0) {
                String when = new SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                        .format(new Date(at));
                return "確認できませんでした（" + when + "）";
            }
            return "確認できませんでした";
        }
        if (UpdateChecker.hasUpdate(this)) {
            return "新しい版 v" + UpdateChecker.latestVersion(this) + " があります";
        }
        if (UpdateChecker.lastCheckAt(this) > 0) {
            String when = new SimpleDateFormat("M/d HH:mm", Locale.JAPAN)
                    .format(new Date(UpdateChecker.lastCheckAt(this)));
            return "最新版です（" + when + " 確認）";
        }
        return "まだ確認していません";
    }

    // ---------- 行・カードの部品 ----------

    /** セクション見出し＋カードを作って root に追加し、カードを返す。 */
    private LinearLayout addSection(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(13);
        tv.setTextColor(colAccent);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(dp(4), dp(18), 0, dp(6));
        tv.setLayoutParams(hlp);
        root.addView(tv);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(colCardBg);
        bg.setCornerRadius(dp(12));
        card.setBackground(bg);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, 0, 0, dp(4));
        card.setLayoutParams(clp);
        root.addView(card);
        return card;
    }

    /** 行の土台（左ラベル＋右側コンテナ）。タップ可能にし、必要なら下に区切り線を引く。 */
    private LinearLayout baseRow(LinearLayout card, String label, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(16), dp(8), dp(12), dp(8));
        TextView labelTv = new TextView(this);
        labelTv.setText(label);
        labelTv.setTextSize(15);
        labelTv.setTextColor(colText);
        labelTv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(labelTv);
        card.addView(row);
        if (divider) {
            View line = new View(this);
            line.setBackgroundColor(colDivider);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
            llp.setMargins(dp(16), 0, 0, 0);
            line.setLayoutParams(llp);
            card.addView(line);
        }
        return row;
    }

    private void makeRowClickable(View row, View.OnClickListener l) {
        row.setClickable(true);
        row.setFocusable(true);
        TypedValue tv = new TypedValue();
        if (getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            row.setBackgroundResource(tv.resourceId);
        }
        row.setOnClickListener(l);
    }

    private interface SwitchCb { void on(boolean v); }

    /** ON/OFF 行: 右側に Switch。行タップでも切り替える。 */
    private void addSwitchRow(LinearLayout card, String label, boolean init, SwitchCb cb, boolean divider) {
        LinearLayout row = baseRow(card, label, divider);
        Switch sw = new Switch(this);
        sw.setChecked(init);
        sw.setOnCheckedChangeListener((b, checked) -> cb.on(checked));
        row.addView(sw);
        row.setClickable(true);
        row.setOnClickListener(v -> sw.toggle());
    }

    /** 値つき行: 右側に現在の値（グレー）＋「›」。タップで選択ダイアログ等を開く。 */
    private void addValueRow(LinearLayout card, String label, String value, View.OnClickListener l, boolean divider) {
        LinearLayout row = baseRow(card, label, divider);
        if (value != null && !value.isEmpty()) {
            TextView val = new TextView(this);
            val.setText(value);
            val.setTextSize(14);
            val.setTextColor(colSubText);
            val.setSingleLine(true);
            row.addView(val);
        }
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20);
        chevron.setTextColor(colSubText);
        chevron.setPadding(dp(8), 0, dp(2), 0);
        row.addView(chevron);
        makeRowClickable(row, l);
    }

    /** 色の行: 右側に色見本（角丸の四角＋境界線）とカラーコード＋「›」。 */
    private void addColorRow(LinearLayout card, String label, int color, ColorPickerDialog.Callback cb, boolean divider) {
        LinearLayout row = baseRow(card, label, divider);
        View swatch = new View(this);
        GradientDrawable sd = new GradientDrawable();
        sd.setColor(color);
        sd.setCornerRadius(dp(4));
        sd.setStroke(Math.max(1, dp(1)), colDivider);
        swatch.setBackground(sd);
        swatch.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
        row.addView(swatch);
        TextView val = new TextView(this);
        val.setText(Prefs.hex(color));
        val.setTextSize(14);
        val.setTextColor(colSubText);
        val.setPadding(dp(8), 0, 0, 0);
        row.addView(val);
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20);
        chevron.setTextColor(colSubText);
        chevron.setPadding(dp(8), 0, dp(2), 0);
        row.addView(chevron);
        makeRowClickable(row, v -> ColorPickerDialog.show(this, label, color, cb));
    }

    /** カード内の注記（小さめのグレー文字）。 */
    private void addNoteInCard(LinearLayout card, String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(12);
        tv.setTextColor(colSubText);
        tv.setPadding(dp(16), 0, dp(16), dp(12));
        card.addView(tv);
    }

    /** カードの下に置く注記。 */
    private void addNoteBelow(String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(12);
        tv.setTextColor(colSubText);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(2), dp(4), dp(6));
        tv.setLayoutParams(lp);
        root.addView(tv);
    }

    // ---------- バックアップ関連（従来機能を維持） ----------

    /** アプリ内フォルダ（files/backups/）に保存されたバックアップの一覧を表示する。 */
    private void showInternalBackups() {
        File dir = new File(getFilesDir(), "backups");
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) {
            new AlertDialog.Builder(this).setTitle("アプリ内バックアップ")
                    .setMessage("アプリ内バックアップはありません。\n（フォルダから開いたファイルのバックアップは、元ファイルの隣に作られます）")
                    .setPositiveButton("OK", null).show();
            return;
        }
        Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN);
        String[] items = new String[files.length];
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            items[i] = f.getName() + "\n" + fmt.format(new Date(f.lastModified())) + " / " + formatSize(f.length());
        }
        new AlertDialog.Builder(this).setTitle("アプリ内バックアップ（" + files.length + "件）")
                .setItems(items, (d, w) -> {
                    // タップでそのバックアップを新規タブで開く（MainActivity へ渡して設定を閉じる）
                    Intent r = new Intent();
                    r.putExtra(EXTRA_OPEN_BACKUP, files[w].getAbsolutePath());
                    setResult(RESULT_OK, r);
                    finish();
                })
                .setPositiveButton("閉じる", null).show();
    }

    private String backupFolderLabel() {
        if (prefs.backupFolderUri == null) return "未設定";
        if (prefs.backupFolderName != null && !prefs.backupFolderName.isEmpty()) return prefs.backupFolderName;
        return "設定済み";
    }

    private void pickBackupFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_BACKUP_FOLDER);
    }

    /** ツールバーのカスタマイズ行の右側表示（配置中の項目数）。 */
    private String toolbarLayoutLabel() {
        int n = prefs.toolbarLayout != null ? prefs.toolbarLayout.size() : 0;
        return n + "項目";
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_TOOLBAR_CUSTOMIZE) {
            // カスタマイズで変更があったら、表示を最新化し MainActivity へも伝える
            if (res == RESULT_OK) { prefs = Prefs.load(this); setResult(RESULT_OK); rebuild(); }
            return;
        }
        if (req != REQ_BACKUP_FOLDER || res != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {}
        prefs.backupFolderUri = uri.toString();
        prefs.backupFolderName = folderNameFromTreeUri(uri);
        save();
        rebuild();
    }

    /** ツリーURIから表示名を作る（ドキュメントIDの末尾部分）。 */
    private String folderNameFromTreeUri(Uri uri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(uri);
            int cut = Math.max(docId.lastIndexOf('/'), docId.lastIndexOf(':'));
            String name = (cut >= 0 && cut + 1 < docId.length()) ? docId.substring(cut + 1) : docId;
            return name.isEmpty() ? "選択したフォルダ" : name;
        } catch (Exception e) {
            return "選択したフォルダ";
        }
    }

    private String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.JAPAN, "%.1f KB", bytes / 1024.0);
        return String.format(Locale.JAPAN, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private String currentLineLabel() {
        return prefs.currentLineMode == 0 ? "背景色" : prefs.currentLineMode == 1 ? "下線のみ" : "なし";
    }

    private void rebuild() { build(); }
    private void save() { prefs.save(this); setResult(RESULT_OK); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
