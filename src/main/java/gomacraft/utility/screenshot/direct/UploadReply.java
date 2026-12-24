package gomacraft.utility.screenshot.direct;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Set;

/**
 * 受け口の応答の読み方。Minecraft に依らない。
 *
 * <p>⚠ サーバを通す道へ戻ってよいのは、Discord へ流れていないと分かるときだけ({@link Kind#RELAY})。分からないときに
 * 戻ると、同じ 1 枚が 2 度出る。
 *
 * @param kind   次の動き
 * @param reason 受け口が挙げた理由(知らせの文を選ぶためだけに使う。無ければ空)
 * @param posted 投稿できた行き先({@link Kind#PARTIAL} のときだけ。ちょうど 1 つ)
 */
public record UploadReply(Kind kind, String reason, Set<Target> posted) {
    /** 次の動き。 */
    public enum Kind {
        /** 頼んだ所の全部へ投稿した。 */
        POSTED,
        /** 片方だけ投稿した。 */
        PARTIAL,
        /** 断られた。サーバを通す道へも戻らない(間隔・枚数・画像の形。戻ると歯止めの抜け道になる)。 */
        STOP,
        /** 流れていない。サーバを通す道で送ってよい。 */
        RELAY,
        /** 投稿できたか分からない。自動では何もしない。 */
        UNKNOWN
    }

    static UploadReply of(Kind kind, String reason) {
        return new UploadReply(kind, reason, Set.of());
    }

    /**
     * 応答を読む。
     *
     * @param asked 頼んだ行き先
     */
    static UploadReply read(int status, byte[] body, Target asked) {
        JsonObject reply = object(body);
        if (reply == null) {
            // 受け口に届く前に断られた形(守りの規則・道が無い・1 日の枠の使い切り)。ほかは、流し始めた後かもしれない
            return status == 403 || status == 404 || status == 429
                    ? of(Kind.RELAY, "http_" + status) : of(Kind.UNKNOWN, "http_" + status);
        }
        try {
            if (reply.get("v").getAsInt() == UploadTicket.VERSION) {
                return read(reply, asked);
            }
        } catch (RuntimeException unreadable) {
            // 下へ
        }
        // ⚠ JSON なのに約束の形でない: 受け口が答えたのかもしれないので、状態の番号によらず「分からない」
        return of(Kind.UNKNOWN, "http_" + status);
    }

    /** JSON のオブジェクトとして読めたものだけ(HTML などは null)。 */
    private static JsonObject object(byte[] body) {
        try {
            JsonElement parsed = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (RuntimeException notJson) {
            return null;
        }
    }

    private static UploadReply read(JsonObject reply, Target asked) {
        switch (reply.get("result").getAsString()) {
            case "posted", "partial":
                return posted(reply, asked);
            case "refused":
                return of(reply.get("fallback").getAsBoolean() ? Kind.RELAY : Kind.STOP,
                        reply.has("reason") ? reason(reply.get("reason").getAsString()) : "");
            default:
                return of(Kind.UNKNOWN, "");
        }
    }

    /**
     * 投稿できた側と頼んだ側を照らす。⚠ {@code result} だけを見ない: 前の送りと同じ番号なら、受け口は前の応答をもう一度
     * 返すので、今回頼んだ行き先と違うことがある(「チャット」で分からなくなり、「両方」で押し直した形など)。
     */
    private static UploadReply posted(JsonObject reply, Target asked) {
        Set<Target> posted = EnumSet.noneOf(Target.class);
        for (JsonElement one : reply.getAsJsonArray("posted")) {
            Target.parse(one.getAsString()).filter(t -> t != Target.BOTH).ifPresent(posted::add);
        }
        if (posted.isEmpty()) {
            return of(Kind.UNKNOWN, "posted_nowhere");
        }
        return posted.size() == 2 || posted.contains(asked) ? of(Kind.POSTED, "")
                : new UploadReply(Kind.PARTIAL, "", Set.copyOf(posted));
    }

    /** 理由はログにも出すので、決まった字の短い語だけを通す。 */
    private static String reason(String value) {
        return value.matches("[a-z0-9_]{1,40}") ? value : "other";
    }
}
