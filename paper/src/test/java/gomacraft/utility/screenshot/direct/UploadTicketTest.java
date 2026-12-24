package gomacraft.utility.screenshot.direct;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 切符の形(受け口との約束)。Paper の持つ Gson でも、forge 版と同じ切符になること。 */
class UploadTicketTest {
    /** ⚠ 期待する値は forge 版の {@code DirectUploadTest}・受け口の側の試験と同じ見本(鍵は公開してよい作り物)。 */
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

    /** サーバの名前は設定だけが決める。⚠ プレイヤーの名前から、別のサーバの切符にすり替えられない。 */
    @Test
    void aPlayerNameCannotChangeTheServer() {
        String name = "a\",\"srv\":\"other\",\"z\":\"";
        JsonObject claims = JsonParser.parseString(new String(Base64.getUrlDecoder().decode(
                ticket("a", "example_a", name, "00000000-0000-4000-8000-000000000001", Optional.empty())
                        .split("\\.")[0]), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("example_a", claims.get("srv").getAsString());
        assertEquals(name, claims.get("name").getAsString());
    }

    private static String ticket(String key, String server, String name, String uuid, Optional<String> skin) {
        return UploadTicket.create(
                new UploadConfig("https://shots.example.com/v1/screenshots", server, "example-key-" + key.repeat(28)),
                name, UUID.fromString(uuid), skin, 1_800_000_000L);
    }
}
