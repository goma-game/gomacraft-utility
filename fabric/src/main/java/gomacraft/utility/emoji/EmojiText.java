package gomacraft.utility.emoji;

import gomacraft.utility.chatimage.ChatLinks;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文の中の絵文字({@code :名前:} と、😄 のような字)を探す(#201・#204)。Minecraft に依らない。
 *
 * <p>⚠ {@code :名前:} の決まりは、チャットを Discord へ中継する側と同じにする(ここだけ変えると、ゲームでは絵、Discord では
 * 文字になる): 名前は英数字と {@code _ + -} の 64 字まで、表に在る名前だけ、カスタム絵文字がふつうの絵文字に勝つ。両側が
 * 英数字に続くもの({@code dim:minecraft:the_nether} のような名前空間の区切り)は変えない、片側だけ({@code gg:smile:})と
 * 続けた形({@code :ok::ok:})は変える。URL の中も変えない。
 * 数字と符号だけの名前と、英字 1 文字の名前は、すぐ隣が数字か符号のときも変えない({@link #inCoordinates})。
 */
public final class EmojiText {
    private static final Pattern EMOJI = Pattern.compile(":([A-Za-z0-9_+-]{1,64}):");
    private static final Pattern AXIS_OR_NUMBER = Pattern.compile("[0-9+-]+|[A-Za-z]");
    /**
     * カーソルの前の、打ちかけの名前。「12:30」のように英数字に続く「:」では始めない。「:-)」のような顔文字で候補を
     * 出さないよう、「-」で始まるのは「:-1:」だけ。
     */
    private static final Pattern TYPING = Pattern.compile(
            "(?<![A-Za-z0-9_]):(|-1|[A-Za-z0-9_+][A-Za-z0-9_+-]{0,63})$");

    /** {@code [start, end)} が 1 つの絵文字。 */
    public record Span(int start, int end, EmojiTable.Emoji emoji) {
    }

    private EmojiText() {
    }

    /**
     * @param table   サーバの渡した一覧。⚠ 空なら、{@code :名前:} はふつうの絵文字も変えない(一覧の無いサーバでは、ほかの人にも
     *                文字のまま見えている)
     * @param unicode ふつうの絵文字
     */
    public static List<Span> find(String text, EmojiTable table, UnicodeEmojis unicode) {
        List<Span> out = new ArrayList<>();
        List<ChatLinks.Span> urls = null;
        Matcher matcher = EMOJI.matcher(text);
        int pos = 0;
        while (pos < text.length()) {
            int start = pos;
            Span span;
            if (text.charAt(pos) == ':') {
                span = table.isEmpty() ? null : named(text, pos, matcher, table, unicode);
                pos++;
            } else {
                UnicodeEmojis.Match match = unicode.match(text, pos);
                span = match == null ? null : new Span(start, match.end(), match.emoji());
                pos = UnicodeEmojis.skip(text, pos);
            }
            if (span == null) {
                continue;
            }
            if (urls == null) {
                urls = ChatLinks.find(text);
            }
            int end = span.end();
            if (urls.stream().noneMatch(u -> start < u.end() && end > u.start())) {
                out.add(span);
                pos = end;
            }
        }
        return out;
    }

    private static Span named(String text, int start, Matcher matcher, EmojiTable table, UnicodeEmojis unicode) {
        matcher.region(start, text.length());
        if (!matcher.lookingAt()) {
            return null;
        }
        EmojiTable.Emoji emoji = table.get(matcher.group(1));
        if (emoji == null) {
            emoji = unicode.get(matcher.group(1));
        }
        int end = matcher.end();
        boolean namespaced = start > 0 && isWord(text.charAt(start - 1))
                && end < text.length() && isWord(text.charAt(end));
        boolean coordinate = inCoordinates(matcher.group(1), text, start, end);
        return emoji == null || namespaced || coordinate ? null : new Span(start, end, emoji);
    }

    /** カーソルの前が打ちかけの名前なら、その「:」の位置。違えば -1。 */
    public static int typingStart(String beforeCursor) {
        Matcher matcher = TYPING.matcher(beforeCursor);
        return matcher.find() ? matcher.start() : -1;
    }

    /**
     * 座標({@code 0:100:-456}・{@code 座標:x:100 y:64})の一部か: 名前が数字と符号だけ({@code :100:}・{@code :-1:})か英字 1 文字
     * ({@code :x:})で、すぐ隣の 1 字が半角の数字か符号。
     */
    public static boolean inCoordinates(String name, String text, int start, int end) {
        return AXIS_OR_NUMBER.matcher(name).matches() && ((start > 0 && numeric(text.charAt(start - 1)))
                || (end < text.length() && numeric(text.charAt(end))));
    }

    private static boolean numeric(int c) {
        return (c >= '0' && c <= '9') || c == '+' || c == '-';
    }

    private static boolean isWord(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_';
    }
}
