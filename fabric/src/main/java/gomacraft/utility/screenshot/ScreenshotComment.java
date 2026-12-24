package gomacraft.utility.screenshot;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * 投稿に付けるコメントの決まり。Minecraft に依らない。
 *
 * <p>1 行・{@link #MAX_LENGTH} 文字まで。空の文字列は「コメントなし」。⚠ 決まりは、受け口・取り出しの helper・Discord の
 * Bot との約束。変えるときは同時に変える。
 */
public final class ScreenshotComment {
    /** 長さの上限(UTF-16 の数え方。{@link String#length()} と同じ)。 */
    public static final int MAX_LENGTH = 300;

    private ScreenshotComment() {
    }

    /** 本人が書いた文を、決まりに合う形にする(改行などは空白に替え、前後の空白を落とす)。 */
    public static String clean(String raw) {
        StringBuilder out = new StringBuilder();
        raw.codePoints().forEach(c -> out.appendCodePoint(forbidden(c) ? ' ' : c));
        String text = out.toString().strip();
        if (text.length() <= MAX_LENGTH) {
            return text;
        }
        // 絵文字などの 2 文字組を、途中で切らない
        int end = Character.isHighSurrogate(text.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH;
        return text.substring(0, end).strip();
    }

    /** 決まりに合う形か(空も合う)。 */
    public static boolean valid(String text) {
        return text.length() <= MAX_LENGTH && text.codePoints().noneMatch(ScreenshotComment::forbidden);
    }

    /** 制御文字・行を分ける字・片割れのサロゲート。 */
    private static boolean forbidden(int c) {
        return Character.isISOControl(c) || c == 0x2028 || c == 0x2029
                || (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE);
    }

    /** 受け口へのヘッダの値。 */
    public static String header(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
