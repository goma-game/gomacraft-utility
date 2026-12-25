package gomacraft.utility.screenshot.direct;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import gomacraft.utility.screenshot.direct.UploadReply.Kind;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

/** 受け口へ直に送る道: 切符の形(受け口との約束)・応答の読み方・偽の受け口への通し。 */
class DirectUploadTest {
    private static final String URL = "https://shots.example.com/v1/screenshots";
    private static final long NOW = 1_800_000_000L;

    // ---- 切符。⚠ 期待する値は受け口の側の試験と同じ見本(鍵は公開してよい作り物)

    @Test
    void ticketsMatchTheAgreedSamplesToTheLetter() {
        assertEquals("eyJ2IjoxLCJzcnYiOiJleGFtcGxlX2EiLCJuYW1lIjoiRXhhbXBsZV9QbGF5ZXIiLCJ1dWlkIjoiMDAwMDAwMDAtMDAw"
                        + "MC00MDAwLTgwMDAtMDAwMDAwMDAwMDAxIiwic2tpbiI6IjAxMjM0NTY3ODlhYmNkZWYwMTIzNDU2Nzg5YWJjZGVmMDEy"
                        + "MzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWYiLCJleHAiOjE4MDAwMDA2MDB9"
                        + ".UOn97CUVbmWGQh82tQ0QtwgfSUoagp43sd_k4eJ2gwg",
                ticket("a", "example_a", "Example_Player", "00000000-0000-4000-8000-000000000001",
                        Optional.of("0123456789abcdef".repeat(4))));
        assertEquals("eyJ2IjoxLCJzcnYiOiJleGFtcGxlX2IiLCJuYW1lIjoiLkJlZHJvY2sgVXNlciIsInV1aWQiOiIwMDAwMDAwMC0wMDAw"
                        + "LTAwMDAtMDAwOS0wMWYwMDAwMDAwMDIiLCJleHAiOjE4MDAwMDA2MDB9"
                        + ".W6rmcyeFs-G_IU1p5mH1mlX9T-YXEk6NVXUNm74O44g",
                ticket("b", "example_b", ".Bedrock User", "00000000-0000-0000-0009-01f000000002", Optional.empty()));
        assertEquals("eyJ2IjoxLCJzcnYiOiJleGFtcGxlX2EiLCJuYW1lIjoi5L6L44Gu5Lq6IiwidXVpZCI6IjAwMDAwMDAwLTAwMDAtNDAw"
                        + "MC04MDAwLTAwMDAwMDAwMDAwMyIsInNraW4iOiJhYmMxMjMiLCJleHAiOjE4MDAwMDA2MDB9"
                        + ".ZrM5mQlVgm1aLcR_ZHn5qAUKpu1JzND15-07LoOhbF8",
                ticket("c", "example_a", "例の人", "00000000-0000-4000-8000-000000000003", Optional.of("abc123")));
    }

    private static String ticket(String key, String server, String name, String uuid, Optional<String> skin) {
        UploadConfig config = new UploadConfig(URL, server, "example-key-" + key.repeat(28));
        String ticket = UploadTicket.create(config, name, UUID.fromString(uuid), skin, NOW);
        assertTrue(UploadTicket.FORM.matcher(ticket).matches());
        return ticket;
    }

    @Test
    void theSkinIsTheLastPartOfTheTextureUrlAndMayBeMissing() {
        String textures = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.example.com/texture/abc123\"}}}";
        assertEquals(Optional.of("abc123"), UploadTicket.skinId(base64(textures)));
        assertEquals(Optional.of("abc123"), UploadTicket.skinId(base64(textures.replace("abc123", "ABC123/"))));
        assertEquals(Optional.empty(), UploadTicket.skinId(base64("{\"textures\":{}}")));
        assertEquals(Optional.empty(), UploadTicket.skinId("not base64 !"));
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    // ---- サーバの設定

    @Test
    void anEmptyUrlTurnsItOffAndBadValuesAreRefusedWithoutShowingThem() {
        String key = "k".repeat(40);
        UploadConfig config = UploadConfig.parse(
                "# 説明\nurl = \"" + URL + "\"\nserver = \"example\"  # 名前\nkey = \"" + key + "\"\n");
        assertEquals(new UploadConfig(URL, "example", key), config);
        assertFalse(config.toString().contains(key));
        assertFalse(UploadConfig.parse("url = \"\"\n").enabled());
        for (String bad : new String[] {
                "", "url = \"http://shots.example.com/v1\"", "url = \"https://shots.example.com:70000/v1\"", "url = \"" + URL + "?a=b\"", "url = \"" + URL + "\"",
                "url = \"" + URL + "\"\nserver = \"example\"\nkey = \"secret!\"",
                "url = \"" + URL + "\"\nserver = \"example\"\nkey = secret",
                "url = \"\"\nurl = \"\"", "url = \"\"\nsecret = \"x\""}) {
            var error = assertThrows(IllegalArgumentException.class, () -> UploadConfig.parse(bad), bad);
            assertFalse(error.getMessage().contains("secret"), error.getMessage());
        }
    }

    // ---- クライアントの帳簿

    @Test
    void ticketsBelongToOneConnectionAndExpireByTheMonotonicClock() {
        UploadLedger ledger = new UploadLedger();
        Object here = new Object();
        String ticket = "a." + "b".repeat(43);
        assertTrue(ledger.receive(here, URL, ticket, 1 << 20, 1_000));
        assertTrue(ledger.pass(here, 1_000 + UploadLedger.USABLE_MILLIS - 1).isPresent());
        assertTrue(ledger.pass(here, 1_000 + UploadLedger.USABLE_MILLIS).isEmpty());
        assertTrue(ledger.pass(new Object(), 1_000).isEmpty(), "別のサーバの切符は使わない");
        assertTrue(ledger.receive(here, "", "", 0, 2_000), "取りやめ");
        assertTrue(ledger.pass(here, 2_000).isEmpty());
        assertFalse(ledger.receive(here, "http://shots.example.com/v1", ticket, 1 << 20, 2_000), "https だけ");
        assertFalse(ledger.receive(here, URL, "a.b\r\nX-Other: 1", 1 << 20, 2_000), "ヘッダを壊す字は通さない");
        assertTrue(ledger.pass(here, 2_000).isEmpty());
    }

    @Test
    void theSameNumberIsUsedUntilTheResultIsClear() {
        UploadLedger ledger = new UploadLedger();
        String first = ledger.upload("t", 0);
        assertTrue(first.matches("[0-9a-f]{32}"));
        assertNotEquals(first, ledger.upload("other", 0));
        ledger.settle("t", UploadReply.of(Kind.UNKNOWN, ""), 0, 5);
        assertEquals(first, ledger.upload("t", 10), "分からないまま押し直しても、2 度は流れない");
        assertEquals(Kind.STOP, ledger.settle("t", UploadReply.of(Kind.STOP, "cooldown"), 10, 15).kind());
        assertFalse(ledger.unresolved("t", 15));
        assertNotEquals(first, ledger.upload("t", 15));
    }

    /** 投稿できたか分からない 1 枚は、10 分の間、受け口に断られても、サーバを通す道へは流さない(2 度出うる)。 */
    @Test
    void anUnresolvedPostNeverTakesTheServerRouteForTenMinutes() {
        UploadLedger ledger = new UploadLedger();
        String first = ledger.upload("t", 0);
        assertEquals(Kind.RELAY, ledger.settle("t", UploadReply.of(Kind.RELAY, "connect"), 0, 1).kind(),
                "初めから流れていなければ、戻ってよい");
        first = ledger.upload("t", 1);
        ledger.settle("t", UploadReply.of(Kind.UNKNOWN, "io"), 1, 50);
        long end = 1 + UploadLedger.UNRESOLVED_MILLIS;
        assertTrue(ledger.unresolved("t", end - 1));
        assertEquals(Kind.UNKNOWN, ledger.settle("t", UploadReply.of(Kind.RELAY, "connect"), 60, 70).kind());
        ledger.settle("t", UploadReply.of(Kind.UNKNOWN, ""), 80, 90);
        assertEquals(first, ledger.upload("t", end - 1), "番号も残す");
        ledger.settle("t", UploadReply.of(Kind.UNKNOWN, ""), end - 1, end - 1);
        assertFalse(ledger.unresolved("t", end), "過ぎた後の押し直しは、新しい 1 枚と同じ");
        assertNotEquals(first, ledger.upload("t", end));
    }

    /** 送っている間に機能を止めて動かし直し、同じ 1 枚を押し直した。前の送りの答えが来るまで、サーバを通す道へは流さない。 */
    @Test
    void aPostStillBeingSentCountsAsUnresolved() {
        UploadLedger ledger = new UploadLedger();
        String first = ledger.upload("t", 0);
        assertTrue(ledger.unresolved("t", 5));
        assertEquals(first, ledger.upload("t", 10), "同じ番号で送る");
        assertEquals(Kind.UNKNOWN, ledger.settle("t", UploadReply.of(Kind.RELAY, "connect"), 10, 20).kind(),
                "2 回目が断られても、1 回目は届いているかもしれない");
        ledger.upload("t", 21);
        assertEquals(Kind.STOP, ledger.settle("t", UploadReply.of(Kind.STOP, "cooldown"), 21, 25).kind());
        assertEquals(first, ledger.upload("t", 30), "1 回目の答えが来るまで、番号を替えない");
        ledger.settle("t", UploadReply.of(Kind.RELAY, "connect"), 30, 35);
        assertEquals(Kind.RELAY, ledger.settle("t", UploadReply.of(Kind.RELAY, "connect"), 0, 40).kind(),
                "どちらも流れていないと分かれば、戻ってよい");
        assertFalse(ledger.unresolved("t", 40));
        ledger.upload("t", 50);
        assertFalse(ledger.unresolved("t", 50 + UploadLedger.UNRESOLVED_MILLIS), "答えが来ないままでも、忘れる");
    }

    @Test
    void afterAPartialPostOnlyTheOtherSideIsLeft() {
        UploadLedger ledger = new UploadLedger();
        ledger.settle("t", new UploadReply(Kind.PARTIAL, "", Set.of(Target.CHAT)), 0, 1);
        assertEquals(Optional.of(Target.SCREENSHOT), ledger.remaining("t", Target.BOTH));
        assertEquals(Optional.of(Target.SCREENSHOT), ledger.remaining("t", Target.SCREENSHOT));
        assertEquals(Optional.empty(), ledger.remaining("t", Target.CHAT));
        assertEquals(Optional.of(Target.BOTH), ledger.remaining("other", Target.BOTH));
    }

    // ---- 応答の読み方。⚠ サーバを通す道へ戻るのは、流れていないと分かるときだけ

    @Test
    void repliesDecideTheNextMove() {
        Map<String, Kind> ours = Map.of(
                "{\"v\":1,\"result\":\"posted\",\"posted\":[\"chat\",\"screenshot\"],\"failed\":[]}", Kind.POSTED,
                "{\"v\":1,\"result\":\"partial\",\"posted\":[\"chat\"],\"failed\":[\"screenshot\"]}", Kind.PARTIAL,
                "{\"v\":1,\"result\":\"refused\",\"reason\":\"cooldown\",\"fallback\":false}", Kind.STOP,
                "{\"v\":1,\"result\":\"refused\",\"reason\":\"brand_new\",\"fallback\":true}", Kind.RELAY,
                "{\"v\":1,\"result\":\"unknown\"}", Kind.UNKNOWN,
                "{\"v\":1,\"result\":\"brand_new\"}", Kind.UNKNOWN);
        // 約束の形の応答は、状態の番号によらない(429 でも、断りの理由が間隔なら戻らない)
        ours.forEach((body, kind) -> assertEquals(kind, read(429, body).kind(), body));
        assertEquals(Set.of(Target.CHAT), read(200, "{\"v\":1,\"result\":\"partial\",\"posted\":[\"chat\"]}").posted());
        for (int status : new int[] {403, 404, 429}) {
            assertEquals(Kind.RELAY, read(status, "<html>").kind(), "受け口に届く前の断り: " + status);
        }
        for (String body : new String[] {"", "<html>", "[]"}) {
            assertEquals(Kind.UNKNOWN, read(200, body).kind(), body);
            assertEquals(Kind.UNKNOWN, read(502, body).kind(), body);
        }
        for (String body : new String[] {"{\"v\":2,\"result\":\"posted\"}", "{\"v\":1}", "{}",
                "{\"v\":1,\"result\":\"posted\",\"posted\":[]}"}) {
            for (int status : new int[] {200, 403, 429, 502}) {
                assertEquals(Kind.UNKNOWN, read(status, body).kind(), "JSON なら、番号によらず分からない: " + body);
            }
        }
    }

    /** 同じ番号の送りには前の応答が返るので、頼んだ行き先と照らす(「チャット」で分からなくなり、行き先を変えて押し直した)。 */
    @Test
    void aRepeatedReplyIsComparedWithWhatWasAskedThisTime() {
        String chat = "{\"v\":1,\"result\":\"posted\",\"posted\":[\"chat\"],\"failed\":[]}";
        assertEquals(Kind.POSTED, read(200, chat, Target.CHAT).kind());
        assertEquals(new UploadReply(Kind.PARTIAL, "", Set.of(Target.CHAT)), read(200, chat, Target.BOTH));
        assertEquals(new UploadReply(Kind.PARTIAL, "", Set.of(Target.CHAT)), read(200, chat, Target.SCREENSHOT));
        String partial = "{\"v\":1,\"result\":\"partial\",\"posted\":[\"chat\"],\"failed\":[\"screenshot\"]}";
        assertEquals(Kind.POSTED, read(200, partial, Target.CHAT).kind());
    }

    private static UploadReply read(int status, String body) {
        return read(status, body, Target.BOTH);
    }

    private static UploadReply read(int status, String body, Target asked) {
        return UploadReply.read(status, body.getBytes(StandardCharsets.UTF_8), asked);
    }

    // ---- 偽の受け口への通し(手元の HTTP。約束の応答をそのまま返す)

    @Test
    void sendsTheImageWithTheAgreedHeaders() throws Exception {
        byte[] image = png(ScreenshotRules.MAX_BYTES);
        CompletableFuture<Map<String, String>> seen = new CompletableFuture<>();
        CompletableFuture<byte[]> body = new CompletableFuture<>();
        UploadReply reply = exchange(image, 30, http -> {
            seen.complete(Map.of(
                    "method", http.getRequestMethod(), "path", http.getRequestURI().getPath(),
                    "ticket", header(http, "X-Screenshot-Ticket"), "upload", header(http, "X-Screenshot-Upload"),
                    "target", header(http, "X-Screenshot-Target"), "type", header(http, "Content-Type"),
                    "length", header(http, "Content-Length"), "agent", header(http, "User-Agent")));
            body.complete(http.getRequestBody().readAllBytes());
            answer(http, 200, "{\"v\":1,\"result\":\"posted\",\"posted\":[\"chat\",\"screenshot\"],\"failed\":[]}");
        });
        assertEquals(Kind.POSTED, reply.kind());
        assertEquals(Map.of("method", "POST", "path", "/v1/screenshots", "ticket", "t.s", "upload", "0".repeat(32),
                "target", "both", "type", "image/png", "length", Integer.toString(image.length),
                "agent", "gomacraft-utility/test"), seen.get(1, TimeUnit.SECONDS));
        assertArrayEquals(image, body.get(1, TimeUnit.SECONDS));
    }

    @Test
    void anAnswerThatNeverComesOrBreaksIsUnknown() throws Exception {
        assertEquals(Kind.UNKNOWN, exchange(png(200_000), 30, HttpExchange::close).kind());
    }

    @Test
    void nothingListeningMeansTheServerRoute() throws Exception {
        int port;
        try (ServerSocket free = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = free.getLocalPort();
        }
        assertEquals(Kind.RELAY, send("http://127.0.0.1:" + port, png(1000), 30).kind());
    }

    /** TLS の握手の途中の失敗は、送った後の切断と同じ型の例外で来るが、画像は出ていない。 */
    @Test
    void aFailureBeforeTheImageLeavesMeansTheServerRoute() throws Exception {
        HttpServer plain = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        plain.start();
        try {
            assertEquals(Kind.RELAY, send("https://127.0.0.1:" + plain.getAddress().getPort(), png(1000), 30).kind());
        } finally {
            plain.stop(0);
        }
    }

    private interface Receiver {
        void handle(HttpExchange http) throws IOException;
    }

    private static UploadReply exchange(byte[] image, int seconds, Receiver receiver) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", receiver::handle);
        server.start();
        try {
            return send("http://127.0.0.1:" + server.getAddress().getPort(), image, seconds);
        } finally {
            server.stop(0);
        }
    }

    private static UploadReply send(String root, byte[] image, int seconds) throws Exception {
        UploadLedger.Pass pass = new UploadLedger.Pass(root + "/v1/screenshots", "t.s");
        return UploadSender.send(pass, "0".repeat(32), Target.BOTH, "夕焼け", image, "test", Runnable::run)
                .get(seconds, TimeUnit.SECONDS);
    }

    private static String header(HttpExchange http, String name) {
        return String.valueOf(http.getRequestHeaders().getFirst(name));
    }

    private static void answer(HttpExchange http, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        http.getResponseHeaders().set("Content-Type", "application/json");
        http.sendResponseHeaders(status, bytes.length);
        http.getResponseBody().write(bytes);
        http.close();
    }

    private static byte[] png(int length) {
        byte[] image = new byte[length];
        System.arraycopy(new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a}, 0, image, 0, 8);
        return image;
    }
}
