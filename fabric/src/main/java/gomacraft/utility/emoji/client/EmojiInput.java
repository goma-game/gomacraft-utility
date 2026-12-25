package gomacraft.utility.emoji.client;

import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.EmojiLine;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.emoji.EmojiText;
import gomacraft.utility.emoji.UnicodeEmojis;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.util.FormattedCharSequence;

/**
 * 入力欄 1 つの絵文字(#221)。中身の文は {@code :名前:} のままで、見せ方だけを替える。どれを絵にするかは、チャットの行と同じ
 * {@link EmojiText#find} が決める。
 */
public final class EmojiInput {
    /** 絵文字を絵で見せる入力欄({@code EditBox} に mixin で付く)。 */
    public interface Box {
        /** この欄で絵文字を絵にする(呼ばなければ、バニラの欄のまま)。 */
        void gomacraftUtility$showEmojis();

        /** 欄の出し始めからカーソルまでの幅。絵にしている物が無ければ -1。 */
        int gomacraftUtility$caretX();
    }

    private final Font font;
    private String text = "";
    private EmojiTable table;
    private UnicodeEmojis unicode;
    private List<EmojiText.Span> found = List.of();

    public EmojiInput(Font font) {
        this.font = font;
    }

    /** 今の文の対応。絵にする物が無いか、機能が止まっていれば null(バニラのまま動かす)。 */
    public EmojiLine line(String value, int cursor, int highlight) {
        return Features.guard(EmojiFeatures.INPUT, () -> {
            if (!value.equals(text) || table != EmojiClient.table() || unicode != EmojiClient.unicode()) {
                text = value;
                table = EmojiClient.table();
                unicode = EmojiClient.unicode();
                found = EmojiText.find(value, table, unicode);
            }
            if (found.isEmpty()) {
                return null;
            }
            List<EmojiText.Span> usable = found.stream().filter(e -> EmojiImages.usable(e.emoji().id())).toList();
            EmojiLine line = new EmojiLine(value, usable, c -> font.getSplitter().stringWidth(Character.toString(c)),
                    EmojiGlyphs.ADVANCE).opened(cursor, highlight);
            return line.emojis().isEmpty() ? null : line;
        }, null);
    }

    /**
     * 欄が描く字の列の、絵文字の所を絵に替える。色と書式(コマンドの色分けなど)は元のまま。
     *
     * @param from {@code drawn} の最初の字の、元の文での番号
     * @param to   {@code drawn} の終わり
     */
    public static FormattedCharSequence draw(EmojiLine line, FormattedCharSequence drawn, int from, int to) {
        return sink -> {
            // ⚠ 渡される番号は使わない(つないだ列では、部品ごとに 0 に戻る)
            int[] next = {from, from};
            return drawn.accept((index, style, codePoint) -> {
                int here = next[0];
                next[0] += Character.charCount(codePoint);
                if (here < next[1]) {
                    return true;
                }
                EmojiText.Span e = line.at(here, to);
                if (e == null) {
                    return sink.accept(index, style, codePoint);
                }
                next[1] = e.end();
                EmojiGlyphs.EmojiFont font = new EmojiGlyphs.EmojiFont(e.emoji().id(), e.emoji().animated(), false);
                return sink.accept(index, style.withFont(font), EmojiGlyphs.CHARACTER.codePointAt(0));
            });
        };
    }
}
