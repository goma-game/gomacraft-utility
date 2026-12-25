package gomacraft.utility.emoji;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ふつうの絵文字の、日本語の名前と言い換え(#207・#216)。Minecraft に依らない。辞書は jar の中の {@code ja.json}
 * (作る道具は {@code tools/unicode_emoji.py}、出典は同じ所の NOTICE.txt)。
 *
 * @param name  日本語の名前
 * @param words 名前(1 つ目)と言い換え。{@link #plain} で揃えたもの
 */
public record JapaneseEmojiWords(String name, List<String> words) {
    /** {@link #rank} の「当たらない」。 */
    public static final int NO_MATCH = 4;

    /** 辞書を読む(絵文字の字 → 名前と言い換え)。 */
    public static Map<String, JapaneseEmojiWords> load(InputStream in) throws IOException {
        Map<String, JapaneseEmojiWords> out = new LinkedHashMap<>();
        try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                List<String> row = element.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList();
                out.put(row.getFirst(), new JapaneseEmojiWords(row.get(1),
                        row.stream().skip(1).map(JapaneseEmojiWords::plain).toList()));
            }
        }
        return out;
    }

    /** 全角と半角・大文字と小文字・ひらがなとカタカナを揃える。 */
    public static String plain(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).toCharArray()) {
            out.append(c >= 'ぁ' && c <= 'ゖ' ? (char) (c + ('ァ' - 'ぁ')) : c);
        }
        return out.toString();
    }

    /** 探す語({@link #plain} で揃えたもの)の当たり方: 0 = 名前がぴったり、1 = 言い換えがぴったり、2 = 始まる、3 = 含む。 */
    public int rank(String wanted) {
        if (words.getFirst().equals(wanted)) {
            return 0;
        }
        int best = NO_MATCH;
        for (String word : words) {
            int at = word.indexOf(wanted);
            if (at >= 0) {
                best = Math.min(best, word.equals(wanted) ? 1 : at == 0 ? 2 : 3);
            }
        }
        return best;
    }
}
