package com.wellvil.textdeck;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

public class ColorPickerDialog {
    public interface Callback { void onColor(int color); }

    private static final int[] PRESETS = {
            0xFF000000, 0xFF212121, 0xFF616161, 0xFF9E9E9E, 0xFFFFFFFF,
            0xFFB71C1C, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
            0xFF00897B, 0xFF1565C0, 0xFF42A5F5, 0xFF6A1B9A, 0xFFAD1457,
            0xFF1E1E1E, 0xFF252526, 0xFF264F78, 0xFFFFF3C4, 0xFFFFEB3B
    };

    public static void show(Context ctx, String title, int initial, final Callback cb) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * ctx.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, 0);

        final View preview = new View(ctx);
        preview.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int) (44 * ctx.getResources().getDisplayMetrics().density)));
        preview.setBackgroundColor(initial);
        root.addView(preview);

        final EditText hex = new EditText(ctx);
        hex.setText(Prefs.hex(initial));
        hex.setSingleLine(true);
        root.addView(hex);

        LinearLayout row = null;
        for (int i = 0; i < PRESETS.length; i++) {
            if (i % 5 == 0) {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                root.addView(row);
            }
            final int c = PRESETS[i];
            TextView sw = new TextView(ctx);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) (40 * ctx.getResources().getDisplayMetrics().density), 1f);
            lp.setMargins(2, 2, 2, 2);
            sw.setLayoutParams(lp);
            sw.setBackgroundColor(c);
            sw.setText((c == initial) ? "✓" : "");
            sw.setTextColor((Color.red(c) + Color.green(c) + Color.blue(c)) > 380 ? Color.BLACK : Color.WHITE);
            sw.setGravity(android.view.Gravity.CENTER);
            sw.setOnClickListener(v -> { hex.setText(Prefs.hex(c)); preview.setBackgroundColor(c); });
            row.addView(sw);
        }
        hex.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c2) {}
            public void onTextChanged(CharSequence s, int a, int b, int c2) {}
            public void afterTextChanged(android.text.Editable s) {
                Integer col = tryParse(hex.getText().toString());
                if (col != null) preview.setBackgroundColor(col);
            }
        });

        new AlertDialog.Builder(ctx)
                .setTitle(title)
                .setView(root)
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("決定", (d, w) -> {
                    Integer col = tryParse(hex.getText().toString());
                    if (col != null) cb.onColor(col);
                })
                .show();
    }

    static Integer tryParse(String s) {
        try {
            s = s.trim();
            if (!s.startsWith("#")) s = "#" + s;
            if (s.length() == 7) return Color.parseColor(s);
            if (s.length() == 9) return Color.parseColor(s);
        } catch (Exception ignored) {}
        return null;
    }
}
