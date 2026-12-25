package gomacraft.utility.emoji.client;

import com.hrznstudio.emojiful.Constants;
import com.hrznstudio.emojiful.api.Emoji;
import gomacraft.utility.emoji.EmojiNames;
import gomacraft.utility.emoji.JapaneseEmojiWords;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Emojiful の一覧の検索の結果に、日本語で当たった物を足す。呼ぶのは {@code mixin/emojiful_japanese_search}。 */
public final class EmojifulSearch {
    /** Emojiful の一覧の 1 行の数。 */
    private static final int ROW = 9;

    /** 英語の名前 → 日本語。読むのは別のスレッド(読み終わるまでは、元の検索のまま)。 */
    private static CompletableFuture<Map<String, JapaneseEmojiWords>> japanese;

    private EmojifulSearch() {
    }

    public static void init() {
        japanese = CompletableFuture.supplyAsync(() -> {
            try {
                return EmojiNames.loadJapanese();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private record Hit(Emoji emoji, int rank) {
    }

    /** {@code rows} は Emojiful の検索の結果(最後の行の余りは null)。足す物が無ければ、そのまま返す。 */
    public static List<Emoji[]> withJapanese(String query, List<Emoji[]> rows) {
        if (query.isBlank() || !japanese.isDone()) {
            return rows;
        }
        Map<String, JapaneseEmojiWords> words = japanese.join();
        String wanted = JapaneseEmojiWords.plain(query.strip());
        List<Emoji> all = new ArrayList<>();
        Set<Emoji> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Emoji[] row : rows) {
            for (Emoji emoji : row) {
                if (emoji != null) {
                    all.add(emoji);
                    seen.add(emoji);
                }
            }
        }
        List<Hit> hits = new ArrayList<>();
        for (Emoji emoji : Constants.EMOJI_LIST) {
            // サーバの渡した絵文字(Discord の)は除く: 同じ名前を持っていても、中身は別の絵。⚠ 型では見分けられない(ふつうの
            // 絵文字も、既定では Emojiful の用意した一覧から素の Emoji 型で入る)
            if (!emoji.worldBased() && !seen.contains(emoji)) {
                int rank = rank(emoji, words, wanted);
                if (rank < JapaneseEmojiWords.NO_MATCH) {
                    hits.add(new Hit(emoji, rank));
                }
            }
        }
        if (hits.isEmpty()) {
            return rows;
        }
        hits.sort(Comparator.comparingInt(Hit::rank).thenComparingInt(hit -> hit.emoji().sort));
        hits.forEach(hit -> all.add(hit.emoji()));
        List<Emoji[]> out = new ArrayList<>();
        for (int from = 0; from < all.size(); from += ROW) {
            out.add(all.subList(from, Math.min(from + ROW, all.size())).toArray(new Emoji[ROW]));
        }
        return out;
    }

    /** Emojiful の {@code strings} は「:名前:」の形。 */
    private static int rank(Emoji emoji, Map<String, JapaneseEmojiWords> words, String wanted) {
        for (String string : emoji.strings) {
            JapaneseEmojiWords found = words.get(string.replace(":", ""));
            if (found != null) {
                return found.rank(wanted);
            }
        }
        return JapaneseEmojiWords.NO_MATCH;
    }
}
