package gomacraft.utility.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
        assertEquals("1368747470733a2f2f6578616d706c652f75706c" + "c801" + "61".repeat(200),
                hex(Payloads.ticket("https://example/upl", "a".repeat(200))));
        assertEquals("0000", hex(Payloads.ticket("", "")));
        assertEquals("1068747470733a2f2f6578616d706c652f" + "01" + "136d696e6563726166743a6f766572776f726c64"
                        + "05776f726c64",
                hex(Payloads.mapLinks(MapLinks.of("https://example/", Map.of("minecraft:overworld", "world")))));
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
