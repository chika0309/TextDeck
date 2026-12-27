package com.wellvil.textdeck;

import android.text.Editable;
import android.text.style.ForegroundColorSpan;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 正規表現ベースの簡易シンタックスハイライト。完全な構文解析はしない。 */
public class SyntaxHighlighter {
    public static final int MAX_HIGHLIGHT_CHARS = 1_000_000;

    public static void apply(Editable e, String lang, Prefs p) {
        ForegroundColorSpan[] old = e.getSpans(0, e.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan s : old) e.removeSpan(s);
        if (lang == null || lang.equals("plain") || e.length() == 0 || e.length() > MAX_HIGHLIGHT_CHARS) return;
        String s = e.toString();
        switch (lang) {
            case "json":
                applyPattern(e, s, "\"(?:\\\\.|[^\"\\\\])*\"\\s*:", p.colTag);
                applyPattern(e, s, "\"(?:\\\\.|[^\"\\\\])*\"", p.colString);
                applyPattern(e, s, "\\b-?\\d+(\\.\\d+)?([eE][+-]?\\d+)?\\b", p.colNumber);
                applyPattern(e, s, "\\b(true|false|null)\\b", p.colKeyword);
                break;
            case "py":
                applyPattern(e, s, "(?m)#.*$", p.colComment);
                applyPattern(e, s, "\"\"\"[\\s\\S]*?\"\"\"|'''[\\s\\S]*?'''|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'", p.colString);
                applyPattern(e, s, "\\b(def|class|return|if|elif|else|for|while|import|from|as|with|try|except|finally|raise|lambda|pass|break|continue|and|or|not|in|is|None|True|False|global|nonlocal|yield|async|await|print)\\b", p.colKeyword);
                applyPattern(e, s, "@[A-Za-z_]\\w*", p.colTag);
                applyPattern(e, s, "\\b\\d+(\\.\\d+)?\\b", p.colNumber);
                break;
            case "js":
                applyPattern(e, s, "//.*$|/\\*[\\s\\S]*?\\*/", p.colComment, Pattern.MULTILINE);
                applyPattern(e, s, "\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'|`(?:\\\\.|[^`\\\\])*`", p.colString);
                applyPattern(e, s, "\\b(const|let|var|function|return|if|else|for|while|do|switch|case|break|continue|new|class|extends|super|this|typeof|instanceof|in|of|try|catch|finally|throw|async|await|import|export|from|default|null|undefined|true|false|void|delete|yield|static|get|set)\\b", p.colKeyword);
                applyPattern(e, s, "\\b\\d+(\\.\\d+)?\\b", p.colNumber);
                break;
            case "css":
                applyPattern(e, s, "/\\*[\\s\\S]*?\\*/", p.colComment);
                applyPattern(e, s, "\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'", p.colString);
                applyPattern(e, s, "(?m)^\\s*[^{}\\n]+(?=\\s*\\{)", p.colTag);
                applyPattern(e, s, "[A-Za-z-]+(?=\\s*:)", p.colKeyword);
                applyPattern(e, s, "#[0-9A-Fa-f]{3,8}\\b|\\b\\d+(\\.\\d+)?(px|em|rem|%|vh|vw|s|ms|fr)?\\b", p.colNumber);
                break;
            case "md":
                applyPattern(e, s, "(?m)^#{1,6}.*$", p.colTag);
                applyPattern(e, s, "(?m)^>.*$", p.colComment);
                applyPattern(e, s, "`[^`\\n]+`|```[\\s\\S]*?```", p.colString);
                applyPattern(e, s, "!\\[[^\\]]*\\]\\([^)]*\\)|\\[[^\\]]*\\]\\([^)]*\\)", p.colKeyword);
                applyPattern(e, s, "\\*\\*[^*]+\\*\\*|__[^_]+__", p.colKeyword);
                applyPattern(e, s, "(?m)^\\s*([-*+]|\\d+\\.)\\s", p.colNumber);
                break;
            case "html":
            case "php":
                if (lang.equals("php")) {
                    applyPattern(e, s, "<\\?php[\\s\\S]*?(\\?>|$)", p.colText, true, p);
                }
                applyPattern(e, s, "<!--[\\s\\S]*?-->", p.colComment);
                applyPattern(e, s, "</?[A-Za-z][^>\\s]*", p.colTag);
                applyPattern(e, s, "[A-Za-z-]+(?==)", p.colTag);
                applyPattern(e, s, "\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*'", p.colString);
                if (lang.equals("php")) {
                    applyPattern(e, s, "(?m)(//|#).*$", p.colComment);
                    applyPattern(e, s, "\\$[A-Za-z_]\\w*", p.colNumber);
                    applyPattern(e, s, "\\b(echo|function|return|if|else|elseif|foreach|for|while|class|public|private|protected|static|new|include|include_once|require|require_once|use|namespace|try|catch|finally|throw|global|isset|empty|array|print|switch|case|break|continue|default|extends|implements|abstract|final|const|var|do|instanceof|and|or|not|true|false|null)\\b", p.colKeyword);
                    applyPattern(e, s, "\\b\\d+(\\.\\d+)?\\b", p.colNumber);
                }
                break;
            default:
                break;
        }
    }

    private static void applyPattern(Editable e, String s, String regex, int color) {
        applyPattern(e, s, regex, color, 0);
    }

    private static void applyPattern(Editable e, String s, String regex, int color, int flags) {
        try {
            Matcher m = Pattern.compile(regex, flags).matcher(s);
            while (m.find()) {
                if (m.end() > m.start())
                    e.setSpan(new ForegroundColorSpan(color), m.start(), m.end(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } catch (Exception ignored) {}
    }

    // PHPブロック内は素のテキスト色に戻すためのダミー（ブロック内の他ルール適用の土台）
    private static void applyPattern(Editable e, String s, String regex, int color, boolean dummy, Prefs p) {
        // 何もしない: PHP固有ルールは呼び出し側で別途適用する
    }
}
