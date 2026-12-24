package gomacraft.utility.emoji.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFrames;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/**
 * 絵文字の絵を 1 枚読む(手元に在れば手元から、無ければ Discord の CDN から)。主スレッドの外で呼ぶ。
 *
 * <p>⚠ 取りにいく先は、数字だけの ID から組んだ固定の置き場だけ。転送(redirect)は追わない。
 *
 * <p>取った絵はゲームのフォルダの {@link #DIR} に ID の名前で残す(同じ ID の中身は変わらないので、取り直さない)。
 */
final class EmojiFetcher {
    private static final String DIR = "gomacraft_utility/emoji";
    /** 頼む辺の長さ(画面で使うのは、GUI の倍率が大きいときでもこのくらいまで)。 */
    private static final int SOURCE_SIZE = 64;
    private static final int MAX_BYTES = 1024 * 1024;
    private static final long DEADLINE_SECONDS = 15;
    /** 取りにいく間隔(全部のスレッドで合わせて)。 */
    private static final long INTERVAL_MS = 50;
    private static final Pattern ID = Pattern.compile("[0-9]{1,20}");

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    private static final Object PACE = new Object();
    private static long nextRequest;

    /** 消された絵文字(もう一度取りにいっても無い)。 */
    static final class GoneException extends IOException {
        GoneException(String message) {
            super(message);
        }
    }

    private EmojiFetcher() {
    }

    /** 動く絵文字は GIF で読み、だめなら(GIF の無い絵文字・大きすぎる)止まった 1 枚にする。 */
    static EmojiFrames load(String id, boolean animated) throws IOException, InterruptedException {
        if (!ID.matcher(id).matches()) {
            throw new GoneException("bad id");
        }
        if (animated) {
            try {
                return load(id + ".gif", "gif");
            } catch (IOException e) {
                // 下で 1 枚の絵を読む
            }
        }
        return load(id + ".png", "png");
    }

    private static EmojiFrames load(String name, String format) throws IOException, InterruptedException {
        Path file = FabricLoader.getInstance().getGameDir().resolve(DIR).resolve(name);
        if (Files.isRegularFile(file) && Files.size(file) <= MAX_BYTES) {
            try {
                return EmojiFrames.decode(Files.readAllBytes(file), format);
            } catch (IOException broken) {
                // 途中で切れた控えなど: 取り直して上書きする
            }
        }
        byte[] data = download(name, format);
        EmojiFrames frames = EmojiFrames.decode(data, format);
        try {
            save(file, data);
        } catch (IOException e) {
            // 残せなくても絵は出す(次に起動したときに取り直すだけ)
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .debug("gomacraft_utility: 絵文字の控えを残せない: {}", e.toString());
        }
        return frames;
    }

    private static void save(Path file, byte[] data) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = Files.createTempFile(file.getParent(), "emoji", ".part");
        try {
            Files.write(part, data);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static byte[] download(String name, String format) throws IOException, InterruptedException {
        pace();
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://cdn.discordapp.com/emojis/" + name + "?size=" + SOURCE_SIZE))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "gomacraft-utility (Minecraft mod)")
                .header("Accept", "image/" + format)
                .GET()
                .build();
        CompletableFuture<HttpResponse<byte[]>> sending = CLIENT.sendAsync(request,
                HttpResponse.BodyHandlers.limiting(HttpResponse.BodyHandlers.ofByteArray(), MAX_BYTES));
        HttpResponse<byte[]> response;
        try {
            response = sending.get(DEADLINE_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (TimeoutException e) {
            throw new IOException("timeout");
        } finally {
            sending.cancel(true);
        }
        int status = response.statusCode();
        if (status == 404 || status == 410) {
            throw new GoneException("status " + status);
        }
        if (status != 200) {
            throw new IOException("status " + status);
        }
        return response.body();
    }

    private static void pace() throws InterruptedException {
        long wait;
        synchronized (PACE) {
            long now = System.nanoTime() / 1_000_000;
            wait = Math.max(0, nextRequest - now);
            nextRequest = now + wait + INTERVAL_MS;
        }
        Thread.sleep(wait);
    }
}
