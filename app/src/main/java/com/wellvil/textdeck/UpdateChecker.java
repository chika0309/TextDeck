package com.wellvil.textdeck;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * アップデート確認 (v0.6.1、WeatherDeck v0.5.1 の試作を展開)。
 * GitHub Releases の最新版を照会し、自分のバージョンより新しければ
 * 覚えておく。ツールバーの ⚙ が金色になるのと、設定画面の表示が
 * その印を見る。
 *
 * 照会はアプリ起動時に相乗りし、成功時は12時間に1回まで、
 * 失敗時は1時間に1回までに絞る。通信量は数KB。
 */
public final class UpdateChecker {

    private static final String PREFS = "update_check";
    private static final String API_URL =
            "https://api.github.com/repos/chika0309/TextDeck/releases/latest";
    public static final String RELEASES_URL =
            "https://github.com/chika0309/TextDeck/releases/latest";
    private static final long INTERVAL_OK_MS = 12L * 60L * 60L * 1000L;
    private static final long INTERVAL_FAIL_MS = 60L * 60L * 1000L;

    /** 直近の照会結果の種別 (v0.7.2: 失敗と「本当に最新」を区別するために保存する)。 */
    public static final int RESULT_NONE = 0;
    public static final int RESULT_OK_UPDATE = 1;
    public static final int RESULT_OK_LATEST = 2;
    public static final int RESULT_FAIL = 3;

    private UpdateChecker() {}

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String currentVersion(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "0.0.0";
        } catch (Exception e) {
            return "0.0.0";
        }
    }

    public static boolean hasUpdate(Context ctx) {
        return prefs(ctx).getBoolean("update_available", false);
    }

    public static String latestVersion(Context ctx) {
        return prefs(ctx).getString("latest_version", "");
    }

    public static String latestUrl(Context ctx) {
        String u = prefs(ctx).getString("latest_url", "");
        return (u == null || u.isEmpty()) ? RELEASES_URL : u;
    }

    public static long lastCheckAt(Context ctx) {
        return prefs(ctx).getLong("last_check_at", 0);
    }

    /** 直近の照会結果の種別 (RESULT_*)。まだ照会していなければ RESULT_NONE。 */
    public static int lastResult(Context ctx) {
        return prefs(ctx).getInt("last_result", RESULT_NONE);
    }

    /** 直近の照会が失敗した時の HTTP ステータスコード。取れなかった場合は 0。 */
    public static int lastHttpCode(Context ctx) {
        return prefs(ctx).getInt("last_http_code", 0);
    }

    /** 直近の照会が失敗した時刻 (ミリ秒)。失敗が無ければ 0。 */
    public static long lastFailAt(Context ctx) {
        return prefs(ctx).getLong("last_fail_at", 0);
    }

    /** 間隔が来ていれば裏側で確認する (ワーカースレッドを起こすだけ)。 */
    public static void maybeCheckAsync(Context ctx) {
        long nextDue = prefs(ctx).getLong("next_due", 0);
        if (System.currentTimeMillis() < nextDue) return;
        final Context app = ctx.getApplicationContext();
        new Thread(() -> check(app), "update-check").start();
    }

    /** 間隔を無視して今すぐ確認する。終わったら onDone を (作業スレッドで) 呼ぶ。 */
    public static void checkNowAsync(Context ctx, Runnable onDone) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            check(app);
            if (onDone != null) onDone.run();
        }, "update-check-now").start();
    }

    /**
     * 実際に照会する (ワーカースレッドで呼ぶこと)。
     * 結果は prefs に保存し、更新あり/なしが変わったらウィジェットを描き直す。
     */
    static void check(Context ctx) {
        boolean ok = false;
        boolean changed = false;
        boolean availNow = false;
        int httpCode = 0;
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(API_URL).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "TextDeck/" + currentVersion(ctx));
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            httpCode = conn.getResponseCode();
            if (httpCode == HttpURLConnection.HTTP_OK) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = br.readLine()) != null) sb.append(line);
                } finally {
                    conn.disconnect();
                }
                JSONObject root = new JSONObject(sb.toString());
                String tag = root.optString("tag_name", "");
                String latest = tag.startsWith("v") ? tag.substring(1) : tag;
                String url = root.optString("html_url", "");
                if (!latest.isEmpty()) {
                    boolean avail = compareVersions(latest, currentVersion(ctx)) > 0;
                    SharedPreferences p = prefs(ctx);
                    changed = avail != p.getBoolean("update_available", false);
                    p.edit()
                            .putString("latest_version", latest)
                            .putString("latest_url", url)
                            .putBoolean("update_available", avail)
                            .apply();
                    availNow = avail;
                    ok = true;
                }
            } else {
                conn.disconnect();
            }
        } catch (Exception ignored) {
        }
        long now = System.currentTimeMillis();
        // v0.7.2: 直近の照会結果 (種別・HTTPコード・失敗時刻) を保存する。
        // 失敗時は update_available を触らない (前回の成功結果を保持し、
        // 失敗で金色⚙が誤って立つことも消えることもない)。
        SharedPreferences.Editor ed = prefs(ctx).edit()
                .putLong("last_check_at", now)
                .putLong("next_due", now + (ok ? INTERVAL_OK_MS : INTERVAL_FAIL_MS));
        if (ok) {
            ed.putInt("last_result", availNow ? RESULT_OK_UPDATE : RESULT_OK_LATEST)
                    .putInt("last_http_code", 0)
                    .putLong("last_fail_at", 0);
        } else {
            ed.putInt("last_result", RESULT_FAIL)
                    .putInt("last_http_code", httpCode)
                    .putLong("last_fail_at", now);
        }
        ed.apply();
        // TextDeck にはウィジェットが無いので、ここでは再描画しない。
        // ツールバーの ⚙ の色は MainActivity が表示のたびに最新の状態で付ける。
        // (changed は将来の拡張用に計算だけしてある)
        if (changed) {
            // no-op
        }
    }

    /** "0.5.1" のようなドット区切り数値の比較。a>b で正、a<b で負、同等で 0。 */
    static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            int va = i < pa.length ? parsePart(pa[i]) : 0;
            int vb = i < pb.length ? parsePart(pb[i]) : 0;
            if (va != vb) return va - vb;
        }
        return 0;
    }

    private static int parsePart(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
