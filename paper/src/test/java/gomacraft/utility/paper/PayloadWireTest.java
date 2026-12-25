package gomacraft.utility.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import gomacraft.utility.location.MapLinks;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * クライアントへ送る通信の並び。⚠ 見本は forge 版・fabric 版の {@code PayloadWireTest} と同じ物で、片方だけがずれると、
 * Paper のサーバに入ったクライアントが読めずに切断される。
 */
class PayloadWireTest {
    @Test
    void theBytesMatchTheClientsCodec() {
        // 長さが 2 バイトの VarInt になる切符(200 文字)を含める
        assertEquals("1368747470733a2f2f6578616d706c652f75706c" + "c801" + "61".repeat(200) + "8080c009",
                hex(Payloads.ticket("https://example/upl", "a".repeat(200), 19 * 1024 * 1024)));
        assertEquals("000000", hex(Payloads.ticket("", "", 0)));
        assertEquals("1068747470733a2f2f6578616d706c652f" + "01" + "136d696e6563726166743a6f766572776f726c64"
                        + "05776f726c64",
                hex(Payloads.mapLinks(MapLinks.of("https://example/", Map.of("minecraft:overworld", "world")))));
    }

    /** 絵文字の一覧とチャンネルの名前は、文字列 1 つだけ。⚠ 長すぎる一覧を送ると、受けた人が切断される。 */
    @Test
    void aTextIsSentAsItIsAndTooLongAListIsRefused() {
        assertEquals("027b7d", hex(Payloads.text("{}")));
        // 長さは文字数でなく UTF-8 のバイト数
        assertEquals("0b7b2261223a22e38182227d", hex(Payloads.text("{\"a\":\"あ\"}")));
        assertNull(Payloads.emojiList(" {}\n"));
        // 名前 → 絵文字と、まとまり → 名前 → 絵文字の、どちらの形もそのまま渡す
        for (String list : new String[] {"{\"a\":\"<:a:1>\"}\n", "{\"例\":{\"a\":\"<a:a:1>\"}}"}) {
            assertEquals(hex(Payloads.text(list)), hex(Payloads.emojiList(list)));
        }
        String tooLong = "{\"a\":\"" + "a".repeat(131072 - 8 + 1) + "\"}";
        for (String bad : new String[] {tooLong, "[]", "\"secret\"", "{\"secret\":", "{} secret", "secret"}) {
            var error = assertThrows(IllegalArgumentException.class, () -> Payloads.emojiList(bad), bad);
            assertFalse(error.getMessage().contains("secret"), error.getMessage());
        }
    }

    @Test
    void channelNamesKeepTheirSpacesAndRefuseControlCharacters() {
        String names = "{\"chat\":\"a  b\",\"screenshot\":\"\"}";
        assertEquals(hex(Payloads.text(names)), hex(Payloads.channelNames(names)));
        for (String bad : new String[] {"", "{\"chat\":\"a\"}", "{\"chat\":1,\"screenshot\":\"b\"}",
                "{\"chat\":\"a\\nb\",\"screenshot\":\"b\"}",
                "{\"chat\":\"" + "a".repeat(101) + "\",\"screenshot\":\"b\"}",
                "{\"chat\":\"a\",\"screenshot\":\"b\"" + " ".repeat(300) + "}"}) {
            assertThrows(IllegalArgumentException.class, () -> Payloads.channelNames(bad), bad);
        }
    }

    /** ⚠ クライアントの側の名前と上限。ずれると、何も届かない(名前)か、切断される(上限)。 */
    @Test
    void theChannelsAndTheLimitAreTheClientsOwn() {
        assertEquals("gomacraft_utility:screenshot_ticket", Payloads.TICKET_CHANNEL);
        assertEquals("gomacraft_utility:map_links", Payloads.MAP_LINKS_CHANNEL);
        assertEquals("gomacraft_utility:screenshot_channels", Payloads.NAMES_CHANNEL);
        assertEquals("gomacraft_utility:emoji_list", Payloads.EMOJI_CHANNEL);
        assertEquals(131072, Payloads.MAX_EMOJI_LIST);
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
