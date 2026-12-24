package gomacraft.utility.screenshot.direct;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * スクショを受け口へ直に送るための切符。サーバが、つないでいる本人の名前と UUID で作って渡す。Minecraft に依らない。
 *
 * <p>形は {@code base64url(JSON) + "." + base64url(HMAC-SHA256(鍵, 前半の文字列))}。クライアントは中身を見ずに、
 * そのまま受け口へ見せる。⚠ 欄の名前・期限の長さ・符号の形は、受け口との約束。変えるときは両方を同時に変える
 * ({@code DirectUploadTest} が約束の見本と 1 文字も違わないことを見る)。
 */
public final class UploadTicket {
    /** 約束の版。 */
    static final int VERSION = 1;
    /** 切符の寿命(秒)。 */
    static final long LIFE_SECONDS = 600;
    /** 切符の長さの上限(文字)。 */
    public static final int MAX_LENGTH = 1024;
    /** 切符の形。HTTP のヘッダに載せてよい字だけ。 */
    static final Pattern FORM = Pattern.compile("[A-Za-z0-9_-]{1,980}\\.[A-Za-z0-9_-]{43}");

    private static final int MAX_NAME = 32;
    private static final Pattern SKIN = Pattern.compile("[0-9a-f]{1,64}");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private UploadTicket() {
    }

    /**
     * 切符を作る。
     *
     * @param skin スキンのテクスチャの ID(分からなければ空。欄ごと省く)
     * @param now  今の時刻(UNIX 時刻の秒)
     */
    public static String create(UploadConfig config, String name, UUID player, Optional<String> skin, long now) {
        if (name.isEmpty() || name.length() > MAX_NAME || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("切符に載せられない形の名前");
        }
        JsonObject body = new JsonObject();
        body.addProperty("v", VERSION);
        body.addProperty("srv", config.server());
        body.addProperty("name", name);
        body.addProperty("uuid", player.toString());
        skin.filter(id -> SKIN.matcher(id).matches()).ifPresent(id -> body.addProperty("skin", id));
        body.addProperty("exp", now + LIFE_SECONDS);
        String payload = ENCODER.encodeToString(body.toString().getBytes(StandardCharsets.UTF_8));
        return payload + "." + ENCODER.encodeToString(sign(config.key(), payload));
    }

    private static byte[] sign(String key, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            // 鍵は設定の文字列のバイトをそのまま使う(16 進や base64 に読み替えない)
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 が使えない", e);
        }
    }

    /**
     * プロフィールの {@code textures} の値(base64 の JSON)から、スキンのテクスチャの ID(URL の最後の部分)を取り出す。
     * 読めなければ空(顔が付かないだけで、投稿はできる)。
     */
    public static Optional<String> skinId(String textures) {
        try {
            String json = new String(Base64.getDecoder().decode(textures), StandardCharsets.UTF_8);
            String url = JsonParser.parseString(json).getAsJsonObject().getAsJsonObject("textures")
                    .getAsJsonObject("SKIN").get("url").getAsString();
            String path = url.replaceAll("/+$", "");
            String id = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
            return SKIN.matcher(id).matches() ? Optional.of(id) : Optional.empty();
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
