package gomacraft.utility.emoji;

import gomacraft.utility.chatimage.ChatLinks;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文の中の {@code :名前:} を探す(#201)。Minecraft に依らない。
 *
 * <p>⚠ 決まりは、チャットを Discord へ中継する側と同じにする(ここだけ変えると、ゲームでは絵、Discord では文字になる):
 * 名前は英数字と {@code _} の 2〜32 字、両側が英数字に続くもの({@code dim:minecraft:the_nether} のような名前空間の
 * 区切り)は変えない、片側だけ({@code gg:smile:})と続けた形({@code :ok::ok:})は変える。URL の中も変えない。数字と符号だけの名前は、両側が空白か文の端のときだけ
 * ({@link #numeric})。
 */
public final class EmojiText {
    private static final Pattern EMOJI = Pattern.compile(":([A-Za-z0-9_]{2,32}):");
    /** カーソルの前の、打ちかけの名前(「12:30」のように英数字に続く「:」では始めない)。 */
    private static final Pattern TYPING = Pattern.compile("(?<![A-Za-z0-9_]):([A-Za-z0-9_]{0,32})$");

    /** {@code [start, end)} が {@code :名前:}。 */
    public record Span(int start, int end, EmojiTable.Emoji emoji) {
    }

    private EmojiText() {
    }

    public static List<Span> find(String text, EmojiTable table) {
        List<Span> out = new ArrayList<>();
        if (table.isEmpty() || text.indexOf(':') < 0) {
            return out;
        }
        List<ChatLinks.Span> urls = ChatLinks.find(text);
        Matcher matcher = EMOJI.matcher(text);
        int pos = 0;
        while (matcher.find(pos)) {
            int start = matcher.start();
            int end = matcher.end();
            EmojiTable.Emoji emoji = table.get(matcher.group(1));
            boolean namespaced = start > 0 && isWord(text.charAt(start - 1))
                    && end < text.length() && isWord(text.charAt(end));
            boolean coordinate = numeric(matcher.group(1)) && !isolated(text, start, end);
            if (emoji == null || namespaced || coordinate || urls.stream().anyMatch(u -> start < u.end() && end > u.start())) {
                // 表に無い名前の閉じの「:」が、次の絵文字の開きの「:」であることがある(「:ab:smile:」)
                pos = end - 1;
                continue;
            }
            out.add(new Span(start, end, emoji));
            pos = end;
        }
        return out;
    }

    /** カーソルの前が打ちかけの名前なら、その「:」の位置。違えば -1。 */
    public static int typingStart(String beforeCursor) {
        Matcher matcher = TYPING.matcher(beforeCursor);
        return matcher.find() ? matcher.start() : -1;
    }

    /**
     * 名前が数字と符号だけか({@code :100:}・{@code :+1:})。座標({@code 0:100:-456})と見分けられないので、両側が空白か文の
     * 端のときだけ絵文字と見る。
     */
    public static boolean numeric(String name) {
        return name.chars().allMatch(c -> (c >= '0' && c <= '9') || c == '+' || c == '-');
    }

    private static boolean isolated(String text, int start, int end) {
        return (start == 0 || Character.isWhitespace(text.charAt(start - 1)))
                && (end == text.length() || Character.isWhitespace(text.charAt(end)));
    }

    private static boolean isWord(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_';
    }
}
