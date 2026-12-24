package gomacraft.utility.paper;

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

    private Payloads() {
    }

    /** 切符。場所も切符も空なら、取りやめ(クライアントは持っている切符を捨てる)。 */
    static byte[] ticket(String url, String ticket) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, url);
        string(out, ticket);
        return out.toByteArray();
    }

    /** 文字列 1 つ(中身の形はクライアントが確かめる)。 */
    static byte[] text(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        string(out, text);
        return out.toByteArray();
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
