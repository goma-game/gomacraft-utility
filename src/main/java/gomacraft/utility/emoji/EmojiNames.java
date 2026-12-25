package gomacraft.utility.emoji;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * ふつうの絵文字の英語の名前({@code dog})から、日本語の名前と言い換えを引く表。
 *
 * <p>元の 2 つのファイル(名前の表と日本語の辞書)は fabric 版の resources に在る 1 組で、組み立てがこちらの jar にも入れる
 * (build.gradle の {@code processResources})。
 */
public final class EmojiNames {
    private static final String DIR = "/gomacraft_utility/unicode_emoji/";

    private EmojiNames() {
    }

    public static Map<String, JapaneseEmojiWords> loadJapanese() throws IOException {
        Map<String, JapaneseEmojiWords> byText = JapaneseEmojiWords.load(open("ja.json"));
        Map<String, JapaneseEmojiWords> out = new HashMap<>();
        try (InputStreamReader reader = new InputStreamReader(open("table.json"), StandardCharsets.UTF_8)) {
            for (JsonElement sheet : JsonParser.parseReader(reader).getAsJsonArray()) {
                for (JsonElement element : sheet.getAsJsonObject().getAsJsonArray("emojis")) {
                    // 1 つ目が絵文字の字、残りが名前
                    JsonArray row = element.getAsJsonArray();
                    JapaneseEmojiWords words = byText.get(row.get(0).getAsString());
                    for (int i = 1; words != null && i < row.size(); i++) {
                        out.put(row.get(i).getAsString(), words);
                    }
                }
            }
        }
        return out;
    }

    private static InputStream open(String name) throws IOException {
        InputStream in = EmojiNames.class.getResourceAsStream(DIR + name);
        if (in == null) {
            throw new IOException("jar の中に無い: " + name);
        }
        return in;
    }
}
