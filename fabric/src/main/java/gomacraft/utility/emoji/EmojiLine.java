package gomacraft.utility.emoji;

import java.util.List;

/**
 * 入力欄の 1 行の、文字の番号と画面の幅の対応(#221)。描くのも測るのも、この 1 つを通す。Minecraft に依らない。
 *
 * <p>番号は、いつも元の文({@code :名前:} のまま)のもの。絵文字 1 つは、幅が絵 1 つ分の、分けられないひとまとまりとして数える。
 * 範囲の端が絵文字の途中に在るときは、その絵文字だけを文字として数える。
 *
 * @param text    元の文
 * @param emojis  絵で出す絵文字(前から順)
 * @param advance 字 1 つの幅
 * @param emoji   絵 1 つの幅
 */
public record EmojiLine(String text, List<EmojiText.Span> emojis, Advance advance, float emoji) {
    /** 字 1 つの幅。 */
    public interface Advance {
        float of(int codePoint);
    }

    /**
     * カーソルか選択の端({@code cursor}・{@code highlight})が中に在る絵文字を、文字に戻したもの。名前を直している途中や、
     * 後ろの「:」から打ったときに、カーソルの場所が見えるように。
     */
    public EmojiLine opened(int cursor, int highlight) {
        return new EmojiLine(text, emojis.stream().filter(e -> !inside(e, cursor) && !inside(e, highlight)).toList(),
                advance, emoji);
    }

    private static boolean inside(EmojiText.Span emoji, int index) {
        return emoji.start() < index && index < emoji.end();
    }

    /** {@code index} から始まり、{@code limit} までに終わる絵文字。無ければ null。 */
    public EmojiText.Span at(int index, int limit) {
        for (EmojiText.Span e : emojis) {
            if (e.start() == index) {
                return e.end() <= limit ? e : null;
            }
        }
        return null;
    }

    /** {@code [from, to)} の幅。 */
    public float width(int from, int to) {
        float width = 0;
        for (int i = from; i < to;) {
            EmojiText.Span e = at(i, to);
            width += e != null ? emoji : advance.of(text.codePointAt(i));
            i = e != null ? e.end() : i + Character.charCount(text.codePointAt(i));
        }
        return width;
    }

    /** {@code from} から、幅 {@code width} に収まる所までの終わり。 */
    public int fit(int from, float width) {
        float left = width;
        int i = from;
        while (i < text.length()) {
            EmojiText.Span e = at(i, text.length());
            left -= e != null ? emoji : advance.of(text.codePointAt(i));
            if (left < 0) {
                break;
            }
            i = e != null ? e.end() : i + Character.charCount(text.codePointAt(i));
        }
        return i;
    }

    /** 絵文字の途中なら、{@code forward} の向きの端。 */
    public int snap(int index, boolean forward) {
        for (EmojiText.Span e : emojis) {
            if (inside(e, index)) {
                return forward ? e.end() : e.start();
            }
        }
        return index;
    }

    /**
     * 幅 {@code inner} の欄に {@code target} が見えるように、出し始める番号を決める。
     *
     * @param first 今の出し始め
     */
    public int scroll(int first, int target, int inner) {
        int from = Math.min(first, text.length());
        if (target < from) {
            return target;
        }
        if (target == from) {
            // 左の端に来たら、手前を 1 画面分見せる(バニラと同じ)
            while (from > 0 && width(back(from), target) <= inner) {
                from = back(from);
            }
            return from;
        }
        from = snap(from, true);
        while (from < target && width(from, target) > inner) {
            EmojiText.Span e = at(from, target);
            from = e != null ? e.end() : from + Character.charCount(text.codePointAt(from));
        }
        return from;
    }

    private int back(int index) {
        return snap(index - Character.charCount(text.codePointBefore(index)), false);
    }
}
