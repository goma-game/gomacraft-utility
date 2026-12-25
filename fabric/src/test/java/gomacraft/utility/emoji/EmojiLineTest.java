package gomacraft.utility.emoji;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class EmojiLineTest {
    private static final EmojiTable TABLE = EmojiTable.parse("{\"smile\": \"<:smile:100>\"}");

    /** 文字の番号 ⇔ 画面の幅。ずれると、カーソル・選択・クリックが、見えている字と違う所を指す。 */
    @Test
    void indexesAndWidthsAgreeEverywhere() throws IOException {
        String text = "座標:x:100 a:smile::dog:い\uD83D\uDC36:nai:".repeat(3);
        EmojiLine line = new EmojiLine(text, EmojiText.find(text, TABLE, UnicodeEmojis.load()),
                c -> c < 0x80 ? 6 : c < 0x10000 ? 9 : 4.5f, 10);
        assertEquals(9, line.emojis().size());
        for (int from = 0; from < text.length(); from = line.snap(from + 1, true)) {
            for (int to = from; to <= text.length(); to = line.snap(to + 1, true)) {
                // 測った幅の所を押すと、同じ番号へ戻る
                assertEquals(to, line.fit(from, line.width(from, to)));
                // 分けて描いても、続けて描いた幅と同じ
                assertEquals(line.width(from, text.length()), line.width(from, to) + line.width(to, text.length()));
                // 横にずらした後は、必ず欄の中に見えている
                int first = line.scroll(from, to, 40);
                assertTrue(first <= to && line.width(first, to) <= 40);
            }
        }
        // カーソルが名前の途中に在る間だけ、その 1 つを文字に戻す
        int smile = text.indexOf(":smile:");
        assertEquals(10, line.width(smile, smile + 7));
        assertEquals(42, line.opened(smile + 3, 0).width(smile, smile + 7));
        assertEquals(10, line.opened(smile + 7, smile).width(smile, smile + 7));
    }
}
