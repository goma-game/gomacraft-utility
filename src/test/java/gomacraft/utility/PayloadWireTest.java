package gomacraft.utility;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.emoji.EmojiListPayload;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.location.MapLinksPayload;
import gomacraft.utility.screenshot.net.ScreenshotPayloads;
import gomacraft.utility.screenshot.net.UploadTicketPayload;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.util.Map;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.Test;

/**
 * サーバから受ける通信の並び。Paper 版は同じ並びを自分で作って送る({@code paper/} の {@code PayloadWireTest} が
 * 同じ見本を持つ)。⚠ ここを変えるなら、Paper 版も同時に直す(ずれると、Paper のサーバに入ったクライアントが切断される)。
 */
class PayloadWireTest {
    @Test
    void thePaperPluginSendsTheseBytes() {
        assertBytes("1368747470733a2f2f6578616d706c652f75706c" + "c801" + "61".repeat(200) + "8080c009",
                UploadTicketPayload.CODEC,
                new UploadTicketPayload("https://example/upl", "a".repeat(200), 19 * 1024 * 1024));
        assertBytes("000000", UploadTicketPayload.CODEC, new UploadTicketPayload("", "", 0));
        // 上限の無い、前の形
        assertEquals(new UploadTicketPayload("a", "b", 8 * 1024 * 1024),
                UploadTicketPayload.CODEC.decode(Unpooled.wrappedBuffer(new byte[] {1, 'a', 1, 'b'})));
        assertBytes("1068747470733a2f2f6578616d706c652f" + "01" + "136d696e6563726166743a6f766572776f726c64"
                        + "05776f726c64",
                MapLinksPayload.CODEC,
                new MapLinksPayload("https://example/", Map.of("minecraft:overworld", "world")));
        assertBytes("027b7d", EmojiListPayload.CODEC, new EmojiListPayload("{}"));
        assertEquals(131072, EmojiTable.MAX_TEXT);
        assertBytes("027b7d", ScreenshotPayloads.Channels.CODEC, new ScreenshotPayloads.Channels("{}"));
        assertEquals("gomacraft_utility:emoji_list", EmojiListPayload.TYPE.id().toString());
        assertEquals("gomacraft_utility:screenshot_channels", ScreenshotPayloads.Channels.TYPE.id().toString());
        assertEquals("gomacraft_utility:screenshot_ticket", UploadTicketPayload.TYPE.id().toString());
        assertEquals("gomacraft_utility:map_links", MapLinksPayload.TYPE.id().toString());
    }

    private static <T> void assertBytes(String expected, StreamCodec<ByteBuf, T> codec, T payload) {
        ByteBuf buffer = Unpooled.buffer();
        codec.encode(buffer, payload);
        assertEquals(expected, ByteBufUtil.hexDump(buffer));
        assertEquals(payload, codec.decode(buffer));
    }
}
