package gomacraft.utility.paper;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import gomacraft.utility.location.MapLinks;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * クライアントの Mod が受ける通信の中身を作る。forge 版の {@code UploadTicketPayload}・{@code MapLinksPayload} の
 * {@code CODEC} と同じ並び(文字列は、UTF-8 の長さを VarInt で、その後ろに中身)。Minecraft にも Paper にも依らない。
 *
 * <p>⚠ 並びがずれると、受けたクライアントは読めずに切断する。forge 版・fabric 版・Paper 版の {@code PayloadWireTest} が、
 * 同じ見本を持つ。
 */
final class Payloads {
    static final String TICKET_CHANNEL = "gomacraft_utility:screenshot_ticket";
    static final String MAP_LINKS_CHANNEL = "gomacraft_utility:map_links";
    static final String NAMES_CHANNEL = "gomacraft_utility:screenshot_channels";
    static final String EMOJI_CHANNEL = "gomacraft_utility:emoji_list";
    static final int MAX_EMOJI_LIST = 131072;

    private Payloads() {
    }

    /**
     * 切符と、受け口が受ける 1 枚の上限(バイト)。場所も切符も空なら、取りやめ(クライアントは持っている切符を捨てる)。
     */
    static byte[] ticket(String url, String ticket, int maxBytes) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, url);
        string(out, ticket);
        varInt(out, maxBytes);
        return out.toByteArray();
    }

    /** 文字列 1 つ(中身の形はクライアントが確かめる)。 */
    static byte[] text(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, text);
        return out.toByteArray();
    }

    /**
     * 絵文字の一覧。設定の文をそのまま入れる(中の項目の形はクライアントが確かめる)。空なら null。JSON の object として
     * 読めなければ {@link IllegalArgumentException}。
     *
     * <p>⚠ 上限(クライアントが受ける文字数)を越えた文を送ると、受けたクライアントが切断される。
     */
    static byte[] emojiList(String json) {
        if (json.isBlank()) {
            return null;
        }
        if (json.length() > MAX_EMOJI_LIST) {
            throw new IllegalArgumentException("絵文字の一覧が長すぎる: " + json.length() + " 文字");
        }
        return object(json, "絵文字の一覧").isEmpty() ? null : text(json);
    }

    /**
     * 投稿先のチャンネルの名前({@code {"chat":"…","screenshot":"…"}})。画面にそのまま出るので、制御文字も断る。長さの
     * 上限はクライアントが受ける長さ。形が違えば {@link IllegalArgumentException}。
     */
    static byte[] channelNames(String json) {
        JsonObject names = object(json, "チャンネルの名前");
        for (String key : new String[] {"chat", "screenshot"}) {
            if (!(names.get(key) instanceof JsonPrimitive name) || !name.isString()
                    || name.getAsString().length() > 100
                    || name.getAsString().chars().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("チャンネルの名前の形が違う: " + key);
            }
        }
        if (json.length() > 300) {
            throw new IllegalArgumentException("チャンネルの名前の文が長すぎる");
        }
        return text(json);
    }

    /** ⚠ 読み手の例外の文は、読めない所の中身を含みうるので、付けない。 */
    private static JsonObject object(String json, String what) {
        try {
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException unreadable) {
            throw new IllegalArgumentException(what + "が JSON の object でない");
        }
    }

    static byte[] mapLinks(MapLinks links) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, links.base());
        varInt(out, links.maps().size());
        links.maps().forEach((dimension, id) -> {
            string(out, dimension);
            string(out, id);
        });
        return out.toByteArray();
    }

    private static void string(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        varInt(out, bytes.length);
        out.writeBytes(bytes);
    }

    private static void varInt(ByteArrayOutputStream out, int value) {
        while ((value & ~0x7F) != 0) {
            out.write(value & 0x7F | 0x80);
            value >>>= 7;
        }
        out.write(value);
    }
}
