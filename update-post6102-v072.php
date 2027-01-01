<?php
// wellvil.com TextDeck記事 (6102) を v0.7.2 へ更新 (2027-01-01)
// バックアップ: ~/backup-post6102-20270101-v072pre.html (取得済み)
global $wpdb;

function apply_replacements_6102_v072($post_id, $pairs) {
    global $wpdb;
    $post = get_post($post_id);
    if (!$post) { WP_CLI::error("post {$post_id} not found"); }
    $content = $post->post_content;
    $orig = $content;
    foreach ($pairs as $i => $pair) {
        list($old, $new, $expect) = $pair;
        $count = substr_count($content, $old);
        if ($count !== $expect) {
            WP_CLI::error("post {$post_id} pair {$i}: expected {$expect} occurrences, found {$count}. ABORT, no changes saved.");
        }
        $content = str_replace($old, $new, $content);
    }
    if ($content === $orig) { WP_CLI::log("post {$post_id}: no change"); return; }
    $r = $wpdb->update($wpdb->posts, array('post_content' => $content), array('ID' => $post_id));
    if ($r === false) { WP_CLI::error("post {$post_id}: db update failed"); }
    clean_post_cache($post_id);
    WP_CLI::success("post {$post_id} updated");
}

apply_replacements_6102_v072(6102, array(
    // ダウンロードリンク (href + リンクテキストの2箇所)
    array('TextDeck-v0.7.1.apk', 'TextDeck-v0.7.2.apk', 2),
    // バージョン表記
    array('v0.7.1（com.wellvil.textdeck）', 'v0.7.2（com.wellvil.textdeck）', 1),
    // 更新履歴の先頭に v0.7.2 を追加
    array(
        '<li>v0.7.1（2027-01-01）',
        '<li>v0.7.2（2027-01-01）: アップデート確認の失敗表示を修正（照会に失敗した時に「最新版です」と誤って表示しないようにしました）</li>' . "\n" . '<li>v0.7.1（2027-01-01）',
        1
    ),
));
