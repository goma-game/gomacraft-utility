package gomacraft.utility.screenshot.direct;

import gomacraft.utility.screenshot.ScreenshotComment;
import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import gomacraft.utility.screenshot.direct.UploadReply.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

/** 1 枚を受け口へ HTTPS で送る(ゲームの通信とは別の糸で)。Minecraft に依らない。 */
public final class UploadSender {
    private static final Duration CONNECT = Duration.ofSeconds(5);
    /** 送り始めから応答までの上限(秒)。大きい画像では、{@link #SLOWEST} で送り終える長さまで延ばす。 */
    private static final long TOTAL = 120;
    /** ⚠ 受け口は送りの番号を 10 分しか覚えていないので、これより長くは待たない(秒)。 */
    private static final long TOTAL_MAX = 300;
    /** 待つ、いちばん遅い速さ(1 秒のバイト数)。 */
    private static final long SLOWEST = 70_000;
    /** 応答はこれより長く読まない(約束の応答は 1 行の JSON)。 */
    private static final int MAX_REPLY = 4096;

    /** 使うときに初めて作る(直に送らない人の起動を重くしない)。転送には従わない。 */
    private static final class Http {
        static final HttpClient CLIENT = HttpClient.newBuilder()
                .connectTimeout(CONNECT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /**
     * 画像を送る本文。{@link #started} で、送り始めたかが分かる。
     *
     * <p>⚠ 失敗したときに画像が出ていたかは、例外の種類では決めない(TLS の握手の途中の失敗も、送った後の切断も、同じ
     * {@code SSLException} で来る)。{@code HttpClient} が本文を取りに来るのは、つないで握手を終え、頭を送った後なので、
     * 取りに来ていなければ、画像は 1 バイトも出ていない。
     */
    private static final class Body implements HttpRequest.BodyPublisher {
        private final HttpRequest.BodyPublisher image;
        volatile boolean started;

        Body(byte[] image) {
            this.image = HttpRequest.BodyPublishers.ofByteArray(image);
        }

        @Override
        public long contentLength() {
            return image.contentLength();
        }

        @Override
        public void subscribe(Flow.Subscriber<? super ByteBuffer> subscriber) {
            started = true;
            image.subscribe(subscriber);
        }
    }

    private UploadSender() {
    }

    /** この大きさの 1 枚の応答を待つ長さ(秒)。 */
    public static long timeoutSeconds(long bytes) {
        return Math.min(TOTAL_MAX, Math.max(TOTAL, bytes / SLOWEST));
    }

    /**
     * 送って、応答を読む。返る未来は失敗で終わらない(失敗も {@link UploadReply} にする)。
     *
     * @param upload  送りの番号(32 桁の 16 進)
     * @param comment 付けるコメント(空ならヘッダごと付けない)
     * @param version この Mod の版({@code User-Agent} に載せる)
     * @param worker  待つ間ふさいでよい実行の口
     */
    public static CompletableFuture<UploadReply> send(UploadLedger.Pass pass, String upload, Target target, String comment,
            byte[] image, String version, Executor worker) {
        return CompletableFuture.supplyAsync(() -> exchange(pass, upload, target, comment, image, version), worker)
                // 応答の本文が途中で止まったときも、画面の側を待たせ続けない
                .completeOnTimeout(UploadReply.of(Kind.UNKNOWN, "timeout"), timeoutSeconds(image.length) + 5,
                        TimeUnit.SECONDS)
                .exceptionally(error -> UploadReply.of(Kind.UNKNOWN, "error"));
    }

    private static UploadReply exchange(UploadLedger.Pass pass, String upload, Target target, String comment,
            byte[] image, String version) {
        Body body = new Body(image);
        try {
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(pass.url()))
                    .timeout(Duration.ofSeconds(timeoutSeconds(image.length)))
                    .header("X-Screenshot-Ticket", pass.ticket())
                    .header("X-Screenshot-Upload", upload)
                    .header("X-Screenshot-Target", target.key())
                    .header("Content-Type", ScreenshotRules.sniff(image).orElseThrow() == ScreenshotRules.Format.PNG
                            ? "image/png" : "image/jpeg")
                    .header("User-Agent", "gomacraft-utility/" + version)
                    // 長さが決まっている本文なので、Content-Length が付く
                    .POST(body);
            if (!comment.isEmpty()) {
                request.header("X-Screenshot-Comment", ScreenshotComment.header(comment));
            }
            HttpResponse<InputStream> response =
                    Http.CLIENT.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream reply = response.body()) {
                return UploadReply.read(response.statusCode(), reply.readNBytes(MAX_REPLY), target);
            }
        } catch (IOException | RuntimeException e) {
            return body.started ? UploadReply.of(Kind.UNKNOWN, "io") : UploadReply.of(Kind.RELAY, "connect");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return body.started ? UploadReply.of(Kind.UNKNOWN, "interrupted") : UploadReply.of(Kind.RELAY, "interrupted");
        }
    }
}
