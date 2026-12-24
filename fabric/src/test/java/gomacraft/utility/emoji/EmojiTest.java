package gomacraft.utility.emoji;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** 一覧の読み方・名前の決まり・通信の並び(#201)。名前と ID は合成の値。 */
class EmojiTest {
    private static final EmojiTable TABLE = EmojiTable.parse("""
            {"smile": "<:Smile:100>", "kusa": "<:kusa:101>", "kusa_two": "<a:kusa:102>", "ok": "<:ok:103>",
             "left": "<:Same:104>", "right": "<:Same:105>",
             "0209": "<:0209:107>", "bad id": "<:x_x:106>", "no_id": "<:no_id:>", "url": "https://example.com/x.png", "number": 1}
            """);

    private static List<String> found(String text) {
        return EmojiText.find(text, TABLE).stream()
                .map(s -> text.substring(s.start(), s.end()) + s.emoji().id()).toList();
    }

    @Test
    void readsTheTableAndDropsOnlyTheBrokenItems() {
        assertEquals(List.of("0209", "kusa", "kusa_two", "left", "ok", "right", "smile"),
                TABLE.all().stream().map(EmojiTable.Emoji::name).toList());
        assertEquals(4, TABLE.dropped());
        assertTrue(TABLE.get("kusa_two").animated());
        // Discord の側の名前でも引ける。ゲームの名前と重なればゲームの名前、Discord の側どうしで重なれば引かない
        assertEquals("100", TABLE.get("Smile").id());
        assertEquals("101", TABLE.get("kusa").id());
        assertNull(TABLE.get("Same"));
        assertTrue(EmojiTable.parse("").isEmpty());
        assertTrue(EmojiTable.parse("{}").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> EmojiTable.parse("[]"));
        assertThrows(IllegalArgumentException.class, () -> EmojiTable.parse("{"));
        assertEquals(List.of("ok", "smile"), List.of(TABLE.search("O").getFirst().name(), TABLE.search("mil").getFirst().name()));
    }

    @Test
    void groupsKeepTheirOrderAndSharedNamesStayWithTheFirst() {
        EmojiTable table = EmojiTable.parse("""
                {"先のサーバ": {"zz": "<:zz:1>", "aa": "<:aa:2>"}, "§cB": {"bb": "<:bb:3>", "aa": "<:aa:4>"},
                 "空": {}, "壊れ": {"x": "<:x:5>"}, "alone": "<:alone:6>"}
                """);
        assertEquals(List.of("先のサーバ", "cB", ""), table.groups().stream().map(EmojiTable.Group::name).toList());
        assertEquals(List.of("aa", "zz"),
                table.groups().getFirst().emojis().stream().map(EmojiTable.Emoji::name).toList());
        assertEquals("2", table.get("aa").id());
        assertEquals(2, table.dropped());
        assertEquals(List.of("aa", "alone", "bb", "zz"), table.all().stream().map(EmojiTable.Emoji::name).toList());
    }

    /** Discord へ中継する側と同じ決まり。 */
    @Test
    void findsTheSameEmojisAsTheRelay() {
        assertEquals(List.of(":smile:100"), found("こんにちは:smile:です"));
        assertEquals(List.of(":ok:103", ":ok:103"), found(":ok::ok:"));
        assertEquals(List.of(":smile:100"), found("gg:smile:"));
        assertEquals(List.of(":smile:100"), found(":unknown:smile:"));
        assertEquals(List.of(), found("dim:minecraft:ok:the_nether"));
        // 数字と符号だけの名前は、すぐ隣が数字か符号なら座標と見る
        assertEquals(List.of(":0209:107", ":0209:107", ":0209:107"), found(":0209::0209:と:0209:い"));
        assertEquals(List.of(), found("0:0209:-456 座標:0209:64 0:0209: +:0209:"));
        assertEquals(List.of(), found("https://example.com/#a:ok:b <https://example.com/:smile:>"));
        assertEquals(List.of(), found(":smile"));
    }

    @Test
    void suggestsOnlyAfterAColonThatDoesNotFollowAWord() {
        assertEquals(0, EmojiText.typingStart(":"));
        assertEquals(3, EmojiText.typingStart("これ :sm".substring(0, 6)));
        assertEquals(4, EmojiText.typingStart(":ok::s"));
        assertEquals(-1, EmojiText.typingStart("12:30"));
        assertEquals(-1, EmojiText.typingStart(":ok:"));
        assertEquals(-1, EmojiText.typingStart(":ok: "));
    }

    /** ⚠ Paper のサーバのプラグインも同じ並びを自分で作る。ずれると、入ったクライアントが切断される。 */
    @Test
    void theWireFormatIsOneString() {
        assertEquals("gomacraft_utility:emoji_list", EmojiListPayload.TYPE.id().toString());
        ByteBuf buffer = Unpooled.buffer();
        EmojiListPayload.CODEC.encode(buffer, new EmojiListPayload("{}"));
        assertEquals("027b7d", ByteBufUtil.hexDump(buffer));
        assertEquals("{}", EmojiListPayload.CODEC.decode(buffer).json());
    }

    /** 灰色だけの PNG を getRGB で読むと、Java が明るさを変換して白っぽくなる。 */
    @Test
    void grayPicturesKeepTheirValues() throws IOException {
        BufferedImage gray = new BufferedImage(1, 1, BufferedImage.TYPE_BYTE_GRAY);
        gray.getRaster().setSample(0, 0, 0, 0x40);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(gray, "png", png);
        assertArrayEquals(new int[] {0xFF404040}, EmojiFrames.decode(png.toByteArray(), "png").frames().getFirst().argb());
    }

    @Test
    void shrinksWithoutBleedingTheColourOfTransparentPixels() {
        int red = 0xFFFF0000;
        int clearWhite = 0x00FFFFFF;
        EmojiPixels wide = new EmojiPixels(4, 2, new int[] {red, clearWhite, red, red, red, clearWhite, red, red});
        assertArrayEquals(new int[] {0x80FF0000, red, 0, 0}, wide.fit(2));
    }
}
