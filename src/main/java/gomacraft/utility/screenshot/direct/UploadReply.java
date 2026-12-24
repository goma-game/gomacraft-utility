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
 * @param posted 投稿できた行き先({@link Kind#PARTIAL} のときだけ)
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

    /** 応答を読む。約束の形でなければ、状態の番号だけで決める。 */
    static UploadReply read(int status, byte[] body) {
        try {
            JsonElement parsed = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
            if (parsed.isJsonObject() && parsed.getAsJsonObject().get("v").getAsInt() == UploadTicket.VERSION) {
                return read(parsed.getAsJsonObject());
            }
        } catch (RuntimeException notOurs) {
            // 下へ: 受け口の手前の仕組みが返した応答など
        }
        // 受け口に届く前に断られた形(守りの規則・道が無い・1 日の枠の使い切り)。ほかは、流し始めた後かもしれない
        return status == 403 || status == 404 || status == 429
                ? of(Kind.RELAY, "http_" + status) : of(Kind.UNKNOWN, "http_" + status);
    }

    private static UploadReply read(JsonObject reply) {
        switch (reply.get("result").getAsString()) {
            case "posted":
                return of(Kind.POSTED, "");
            case "partial":
                Set<Target> posted = EnumSet.noneOf(Target.class);
                for (JsonElement one : reply.getAsJsonArray("posted")) {
                    Target.parse(one.getAsString()).filter(t -> t != Target.BOTH).ifPresent(posted::add);
                }
                return posted.size() == 1 ? new UploadReply(Kind.PARTIAL, "", Set.copyOf(posted))
                        : of(Kind.UNKNOWN, "partial");
            case "refused":
                return of(reply.get("fallback").getAsBoolean() ? Kind.RELAY : Kind.STOP,
                        reply.has("reason") ? reason(reply.get("reason").getAsString()) : "");
            default:
                return of(Kind.UNKNOWN, "");
        }
    }

    /** 理由はログにも出すので、決まった字の短い語だけを通す。 */
    private static String reason(String value) {
        return value.matches("[a-z0-9_]{1,40}") ? value : "other";
    }
}
