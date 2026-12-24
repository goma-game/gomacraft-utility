package gomacraft.utility.screenshot;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 投稿先のチャンネルの名前(画面に出すだけで、送り先は決めない)。Minecraft に依らない。
 *
 * <p>Discord の Bot が、本当の名前をサーバのコマンドで知らせ、サーバがその文のまま入った人へ渡す。
 *
 * @param chat       チャットのチャンネル。空なら、このサーバには無い
 * @param screenshot スクショのチャンネル
 */
public record ChannelNames(String chat, String screenshot) {
    /** Discord のチャンネルの名前の長さの上限。 */
    public static final int MAX_LENGTH = 100;

    /** 渡す文の長さの上限。 */
    public static final int MAX_JSON = 300;

    /** 渡された文を読む。{@code {"chat":"…","screenshot":"…"}}。形が違えば例外。 */
    public static ChannelNames parse(String json) {
        if (json.length() > MAX_JSON) {
            throw new IllegalArgumentException("length");
        }
        JsonObject object = JsonParser.parseString(json).getAsJsonObject();
        return new ChannelNames(name(object, "chat"), name(object, "screenshot"));
    }

    private static String name(JsonObject object, String key) {
        String name = object.get(key).getAsString();
        if (name.length() > MAX_LENGTH || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException(key);
        }
        return name;
    }
}
