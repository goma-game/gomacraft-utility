package gomacraft.utility.emoji;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

class EmojiNamesTest {
    /** 辞書は fabric 版の resources に在る 1 組を、組み立てが jar に入れる。入らなくなると、日本語の検索が黙って効かなくなる。 */
    @Test
    void theSharedDictionaryIsInTheJar() throws Exception {
        Map<String, JapaneseEmojiWords> names = EmojiNames.loadJapanese();
        assertTrue(names.size() > 1800, () -> "名前が少ない: " + names.size());
        assertEquals("イヌの顔", names.get("dog").name());
        assertEquals(1, names.get("dog").rank(JapaneseEmojiWords.plain("いぬ")));
        assertEquals(1, names.get("cat").rank(JapaneseEmojiWords.plain("猫")));
        assertEquals(JapaneseEmojiWords.NO_MATCH, names.get("cat").rank(JapaneseEmojiWords.plain("犬")));
    }
}
