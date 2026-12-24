package gomacraft.utility.screenshot.direct;

import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import gomacraft.utility.screenshot.direct.UploadReply.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLHandshakeException;

/** 1 枚を受け口へ HTTPS で送る(ゲームの通信とは別の糸で)。Minecraft に依らない。 */
public final class UploadSender {
    private static final Duration CONNECT = Duration.ofSeconds(5);
    /** 送り始めから応答までの上限。 */
    private static final Duration TOTAL = Duration.ofSeconds(120);
    /** 応答はこれより長く読まない(約束の応答は 1 行の JSON)。 */
    private static final int MAX_REPLY = 4096;

    /** 使うときに初めて作る(直に送らない人の起動を重くしない)。転送には従わない。 */
    private static final class Http {
        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(CONNECT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private UploadSender() {
    }

    /**
     * 送って、応答を読む。返る未来は失敗で終わらない(失敗も {@link UploadReply} にする)。
     *
     * @param upload  送りの番号(32 桁の 16 進)
     * @param version この Mod の版({@code User-Agent} に載せる)
     * @param worker  待つ間ふさいでよい実行の口
     */
    public static CompletableFuture<UploadReply> send(UploadLedger.Pass pass, String upload, Target target, byte[] image,
            String version, Executor worker) {
        return CompletableFuture.supplyAsync(() -> exchange(pass, upload, target, image, version), worker)
                // 応答の本文が途中で止まったときも、画面の側を待たせ続けない
                .completeOnTimeout(UploadReply.of(Kind.UNKNOWN, "timeout"), TOTAL.toSeconds() + 5, TimeUnit.SECONDS)
                .exceptionally(error -> UploadReply.of(Kind.UNKNOWN, "error"));
    }

    private static UploadReply exchange(UploadLedger.Pass pass, String upload, Target target, byte[] image,
            String version) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(pass.url()))
                    .timeout(TOTAL)
                    .header("X-Screenshot-Ticket", pass.ticket())
                    .header("X-Screenshot-Upload", upload)
                    .header("X-Screenshot-Target", target.key())
                    .header("Content-Type", ScreenshotRules.sniff(image).orElseThrow() == ScreenshotRules.Format.PNG
                            ? "image/png" : "image/jpeg")
                    .header("User-Agent", "gomacraft-utility/" + version)
                    // 配列から送るので、長さ(Content-Length)が付く
                    .POST(HttpRequest.BodyPublishers.ofByteArray(image))
                    .build();
        } catch (RuntimeException e) {
            return UploadReply.of(Kind.RELAY, "request");
        }
        try {
            HttpResponse<InputStream> response =
                    Http.CLIENT.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                return UploadReply.read(response.statusCode(), body.readNBytes(MAX_REPLY));
            }
        } catch (ConnectException | HttpConnectTimeoutException | SSLHandshakeException e) {
            // つながらなかった: 画像は 1 バイトも出ていない
            return UploadReply.of(Kind.RELAY, "connect");
        } catch (IOException e) {
            return UploadReply.of(Kind.UNKNOWN, "io");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return UploadReply.of(Kind.UNKNOWN, "interrupted");
        }
    }
}
