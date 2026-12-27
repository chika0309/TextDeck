package com.wellvil.textdeck;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public class EncodingUtil {
    public static class Result {
        public String text;
        public String charsetName; // UTF-8 / UTF-16LE / UTF-16BE / Shift_JIS / EUC-JP / ISO-2022-JP / ISO-8859-1
        public boolean bom;
        public String newline; // CRLF / LF / CR
    }

    public static final String[] ENCODINGS = {
            "UTF-8", "UTF-8 BOM", "UTF-16LE", "UTF-16BE", "Shift_JIS", "EUC-JP", "ISO-2022-JP", "ISO-8859-1"
    };

    public static Result decode(byte[] b) {
        Result r = new Result();
        // BOM
        if (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) {
            r.charsetName = "UTF-8"; r.bom = true;
            r.text = new String(b, 3, b.length - 3, StandardCharsets.UTF_8);
        } else if (b.length >= 2 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xFE) {
            r.charsetName = "UTF-16LE"; r.bom = true;
            r.text = stripFeff(new String(b, 2, b.length - 2, StandardCharsets.UTF_16LE));
        } else if (b.length >= 2 && (b[0] & 0xFF) == 0xFE && (b[1] & 0xFF) == 0xFF) {
            r.charsetName = "UTF-16BE"; r.bom = true;
            r.text = stripFeff(new String(b, 2, b.length - 2, StandardCharsets.UTF_16BE));
        } else if (hasIso2022JpEscape(b)) {
            r.charsetName = "ISO-2022-JP"; r.bom = false;
            r.text = decodeWith(b, "ISO-2022-JP");
        } else if (tryStrictUtf8(b)) {
            r.charsetName = "UTF-8"; r.bom = false;
            r.text = new String(b, StandardCharsets.UTF_8);
        } else {
            int sjis = scoreJapanese(b, "Shift_JIS");
            int euc = scoreJapanese(b, "EUC-JP");
            if (euc > sjis) { r.charsetName = "EUC-JP"; r.text = decodeWith(b, "EUC-JP"); }
            else { r.charsetName = "Shift_JIS"; r.text = decodeWith(b, "Shift_JIS"); }
            r.bom = false;
        }
        r.newline = detectNewline(r.text);
        r.text = normalizeNewlines(r.text);
        return r;
    }

    /** 指定した文字コードで再デコードする（手動で開き直し用）。encLabel は ENCODINGS の表記。 */
    public static Result decodeAs(byte[] b, String encLabel) {
        Result r = new Result();
        String label = encLabel;
        r.bom = label.equals("UTF-8 BOM");
        String cs = label.equals("UTF-8 BOM") ? "UTF-8" : label;
        r.charsetName = cs;
        byte[] data = b;
        int off = 0;
        if (cs.equals("UTF-8") && b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF) off = 3;
        if ((cs.equals("UTF-16LE") || cs.equals("UTF-16BE")) && b.length >= 2) off = 2;
        r.text = decodeWith(Arrays.copyOfRange(data, off, data.length), cs);
        r.text = stripFeff(r.text);
        r.newline = detectNewline(r.text);
        r.text = normalizeNewlines(r.text);
        return r;
    }

    public static byte[] encode(String text, String charsetName, boolean bom, String newline) {
        String nl = newline.equals("CRLF") ? "\r\n" : newline.equals("CR") ? "\r" : "\n";
        String converted = text.replace("\n", nl);
        byte[] body;
        try { body = converted.getBytes(Charset.forName(charsetName)); }
        catch (Exception e) { body = converted.getBytes(StandardCharsets.UTF_8); }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (bom) {
                if (charsetName.equals("UTF-8")) out.write(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
                else if (charsetName.equals("UTF-16LE")) out.write(new byte[]{(byte) 0xFF, (byte) 0xFE});
                else if (charsetName.equals("UTF-16BE")) out.write(new byte[]{(byte) 0xFE, (byte) 0xFF});
            }
            out.write(body);
        } catch (Exception ignored) {}
        return out.toByteArray();
    }

    public static String detectNewline(String s) {
        int crlf = 0, lf = 0, cr = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') {
                if (i + 1 < s.length() && s.charAt(i + 1) == '\n') { crlf++; i++; }
                else cr++;
            } else if (c == '\n') lf++;
        }
        if (crlf == 0 && lf == 0 && cr == 0) return "LF";
        if (crlf >= lf && crlf >= cr) return "CRLF";
        if (cr > lf) return "CR";
        return "LF";
    }

    public static String normalizeNewlines(String s) {
        return s.replace("\r\n", "\n").replace("\r", "\n");
    }

    private static String stripFeff(String s) {
        return (s != null && s.startsWith("\uFEFF")) ? s.substring(1) : s;
    }

    private static boolean hasIso2022JpEscape(byte[] b) {
        for (int i = 0; i + 2 < b.length; i++) {
            if (b[i] == 0x1B && b[i + 1] == '$' && (b[i + 2] == 'B' || b[i + 2] == '@')) return true;
            if (b[i] == 0x1B && b[i + 1] == '(' && (b[i + 2] == 'B' || b[i + 2] == 'J')) return true;
        }
        return false;
    }

    private static boolean tryStrictUtf8(byte[] b) {
        try {
            CharsetDecoder d = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            d.decode(ByteBuffer.wrap(b));
            return true;
        } catch (Exception e) { return false; }
    }

    private static String decodeWith(byte[] b, String csName) {
        try { return new String(b, Charset.forName(csName)); }
        catch (Exception e) { return new String(b, StandardCharsets.UTF_8); }
    }

    /** 日本語文字の出現と不正シーケンスの少なさでスコア付けする簡易判定。 */
    private static int scoreJapanese(byte[] b, String csName) {
        String s = decodeWith(b, csName);
        int score = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD') score -= 5;
            else if ((c >= 0x3040 && c <= 0x30FF) || (c >= 0x4E00 && c <= 0x9FFF)) score += 2;
            else if (c >= 0xFF61 && c <= 0xFF9F) score += 1;
        }
        return score;
    }
}
