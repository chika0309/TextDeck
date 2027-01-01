package com.wellvil.textdeck;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * ツールバーのカスタマイズ画面（v0.7.0）。
 * 設定画面（SettingsActivity）と同じカード／行のデザイン言語で、
 * 現在のツールバーの並び替え・削除と、アイコンの追加を行う。
 * 登録上限は「画面の狭い方の幅（smallestScreenWidthDp）」を基準に、
 * アイコン1個=40dp、セパレーター1個=14dp で計算する（回転に依存しない）。
 * 変更はその場で保存し、結果を RESULT_OK で返して MainActivity に再構築させる。
 */
public class ToolbarCustomizeActivity extends Activity {
    private Prefs prefs;
    private List<String> layout;
    private LinearLayout root;
    private int limitWidthDp;

    // 画面テーマ色（端末のダーク／ライトで切り替える。SettingsActivity と同じ値）
    private int colScreenBg, colCardBg, colText, colSubText, colAccent, colDivider;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Prefs.load(this);
        layout = new ArrayList<>(prefs.toolbarLayout);
        limitWidthDp = getResources().getConfiguration().smallestScreenWidthDp;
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

        int used = ToolbarCatalog.usedWidthDp(layout);
        int remain = Math.max(0, limitWidthDp - used);

        // ---------- 使用状況 ----------
        LinearLayout cardInfo = addSection("使用状況");
        TextView usage = new TextView(this);
        usage.setText(limitWidthDp + "dp 中 " + used + "dp 使用（あと約 " + (remain / ToolbarCatalog.ICON_WIDTH_DP) + "個分）");
        usage.setTextSize(15);
        usage.setTextColor(colText);
        usage.setPadding(dp(16), dp(12), dp(16), dp(4));
        cardInfo.addView(usage);
        addNoteInCard(cardInfo, "登録数の上限は、画面の狭い方の幅（" + limitWidthDp
                + "dp）を基準に、アイコン1個＝40dp、セパレーター＝14dp で計算しています。"
                + "縦・横どちらの向きでも収まる数だけ登録できます。");

        // ---------- 現在のツールバー ----------
        LinearLayout cardCurrent = addSection("現在のツールバー");
        if (layout.isEmpty()) {
            addNoteInCard(cardCurrent, "ツールバーは空です。下の一覧からアイコンを追加してください。");
        }
        for (int i = 0; i < layout.size(); i++) {
            final int idx = i;
            ToolbarCatalog.Item item = ToolbarCatalog.itemFor(layout.get(i));
            if (item == null) continue;
            boolean last = (i == layout.size() - 1);
            LinearLayout row = baseRow(cardCurrent, !last);
            row.addView(glyphView(item.glyph));
            row.addView(nameView(item.name));
            row.addView(opButton("↑", "上へ移動", idx > 0, v -> { move(idx, -1); }));
            row.addView(opButton("↓", "下へ移動", !last, v -> { move(idx, 1); }));
            row.addView(opButton("✕", "外す", true, v -> { layout.remove(idx); saveAndRebuild(); }));
        }

        // ---------- 追加できるアイコン ----------
        LinearLayout cardAdd = addSection("追加できるアイコン");
        List<ToolbarCatalog.Item> addable = new ArrayList<>();
        for (ToolbarCatalog.Item it : ToolbarCatalog.CATALOG) {
            if (!layout.contains(it.key)) addable.add(it);
        }
        // セパレーターは常に表示する（複数追加できるため）
        List<ToolbarCatalog.Item> addRows = new ArrayList<>(addable);
        addRows.add(ToolbarCatalog.SEP_ITEM);
        for (int i = 0; i < addRows.size(); i++) {
            final ToolbarCatalog.Item item = addRows.get(i);
            boolean last = (i == addRows.size() - 1);
            int cost = ToolbarCatalog.SEP.equals(item.key)
                    ? ToolbarCatalog.SEP_WIDTH_DP : ToolbarCatalog.ICON_WIDTH_DP;
            boolean fits = used + cost <= limitWidthDp;
            LinearLayout row = baseRow(cardAdd, !last);
            row.addView(glyphView(item.glyph, fits));
            row.addView(nameView(item.name + "（" + cost + "dp）", fits));
            if (fits) {
                makeRowClickable(row, v -> { layout.add(item.key); saveAndRebuild(); });
            } else {
                // 上限に達したものはグレーアウトし、タップで理由を知らせる
                makeRowClickable(row, v -> Toast.makeText(this,
                        "幅の上限に達しているため追加できません（" + limitWidthDp + "dp 中 " + used + "dp 使用中）",
                        Toast.LENGTH_LONG).show());
            }
        }
        if (addable.isEmpty()) {
            addNoteInCard(cardAdd, "セパレーター以外のアイコンはすべて配置済みです。");
        }

        // ---------- デフォルトに戻す ----------
        LinearLayout cardReset = addSection("リセット");
        LinearLayout row = baseRow(cardReset, false);
        TextView label = new TextView(this);
        label.setText("デフォルトに戻す");
        label.setTextSize(15);
        label.setTextColor(colText);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);
        TextView chevron = new TextView(this);
        chevron.setText("›");
        chevron.setTextSize(20);
        chevron.setTextColor(colSubText);
        chevron.setPadding(dp(8), 0, dp(2), 0);
        row.addView(chevron);
        makeRowClickable(row, v -> {
            new AlertDialog.Builder(this)
                    .setTitle("デフォルトに戻す")
                    .setMessage("ツールバーの並びを初期状態（従来の9アイコン）に戻しますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("戻す", (d, w) -> {
                        layout = new ArrayList<>(ToolbarCatalog.DEFAULT_LAYOUT);
                        saveAndRebuild();
                    })
                    .show();
        });

        TextView ver = new TextView(this);
        ver.setText("TextDeck v" + UpdateChecker.currentVersion(this) + "\n作者: wellvil");
        ver.setTextSize(12);
        ver.setTextColor(colSubText);
        ver.setGravity(Gravity.CENTER);
        ver.setPadding(0, dp(20), 0, dp(8));
        root.addView(ver);
    }

    private void move(int idx, int delta) {
        int to = idx + delta;
        if (to < 0 || to >= layout.size()) return;
        String k = layout.remove(idx);
        layout.add(to, k);
        saveAndRebuild();
    }

    private void saveAndRebuild() {
        prefs.toolbarLayout = new ArrayList<>(layout);
        prefs.save(this);
        setResult(RESULT_OK);
        build();
    }

    // ---------- 行・カードの部品（SettingsActivity と同じデザイン） ----------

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

    private LinearLayout baseRow(LinearLayout card, boolean divider) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(dp(16), dp(8), dp(12), dp(8));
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

    private TextView glyphView(String glyph) { return glyphView(glyph, true); }

    private TextView glyphView(String glyph, boolean enabled) {
        TextView tv = new TextView(this);
        tv.setText(glyph);
        tv.setTextSize(18);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(enabled ? colText : colSubText);
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT));
        return tv;
    }

    private TextView nameView(String name) { return nameView(name, true); }

    private TextView nameView(String name, boolean enabled) {
        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextSize(15);
        tv.setTextColor(enabled ? colText : colSubText);
        tv.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return tv;
    }

    /** ↑ ↓ ✕ の操作ボタン。無効時は薄く表示し、タップできない。 */
    private TextView opButton(String label, String desc, boolean enabled, View.OnClickListener l) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(17);
        tv.setGravity(Gravity.CENTER);
        tv.setTextColor(enabled ? colAccent : colDivider);
        tv.setContentDescription(desc);
        tv.setMinWidth(dp(44));
        tv.setMinHeight(dp(44));
        tv.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        if (enabled) {
            tv.setClickable(true);
            tv.setFocusable(true);
            TypedValue t = new TypedValue();
            if (getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, t, true)) {
                tv.setBackgroundResource(t.resourceId);
            }
            tv.setOnClickListener(l);
        }
        return tv;
    }

    private void addNoteInCard(LinearLayout card, String t) {
        TextView tv = new TextView(this);
        tv.setText(t);
        tv.setTextSize(12);
        tv.setTextColor(colSubText);
        tv.setPadding(dp(16), 0, dp(16), dp(12));
        card.addView(tv);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
}
