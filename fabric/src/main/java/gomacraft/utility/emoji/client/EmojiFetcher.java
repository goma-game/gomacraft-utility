package gomacraft.utility.emoji.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFrames;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.stream.Stream;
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
    /** 手元に残す絵の数の上限(1 枚は数 KB〜数百 KB)。 */
    private static final int MAX_FILES = 1000;
    private static final AtomicBoolean PRUNED = new AtomicBoolean();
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

    /** 使える絵が無い(消された・その形が無い・大きすぎる・読めない)。もう一度取りにいっても同じ。 */
    static final class NoImageException extends IOException {
        NoImageException(String message) {
            super(message);
        }
    }

    private EmojiFetcher() {
    }

    /** 動く絵文字は GIF で読み、使える GIF が無ければ止まった 1 枚にする(通信の失敗では代えない —— 後で取り直す)。 */
    static EmojiFrames load(String id, boolean animated) throws IOException, InterruptedException {
        if (!ID.matcher(id).matches()) {
            throw new NoImageException("bad id");
        }
        if (animated) {
            try {
                return load(id + ".gif", "gif");
            } catch (NoImageException e) {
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
        EmojiFrames frames;
        try {
            frames = EmojiFrames.decode(data, format);
        } catch (IOException e) {
            throw new NoImageException(e.toString());
        }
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
        if (PRUNED.compareAndSet(false, true)) {
            prune(file.getParent());
        }
        Path part = Files.createTempFile(file.getParent(), "emoji", ".part");
        try {
            Files.write(part, data);
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /** 控えが上限を越えていたら、古い物から半分まで消す(起動ごとに 1 度だけ見る)。 */
    private static void prune(Path dir) throws IOException {
        List<Path> files;
        try (Stream<Path> listed = Files.list(dir)) {
            files = new ArrayList<>(listed.filter(Files::isRegularFile).toList());
        }
        if (files.size() <= MAX_FILES) {
            return;
        }
        files.sort(Comparator.comparingLong(file -> file.toFile().lastModified()));
        for (Path file : files.subList(0, files.size() - MAX_FILES / 2)) {
            Files.deleteIfExists(file);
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
        // ⚠ 長さの知らせ(Content-Length)を当てにせず、受けた量で見る。上限を越えたら、残りは捨てながら読む
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        CompletableFuture<HttpResponse<Void>> sending = CLIENT.sendAsync(request,
                HttpResponse.BodyHandlers.ofByteArrayConsumer(part -> part.ifPresent(bytes -> {
                    if (body.size() <= MAX_BYTES) {
                        body.writeBytes(bytes);
                    }
                })));
        HttpResponse<Void> response;
        try {
            response = sending.get(DEADLINE_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (TimeoutException e) {
            throw body.size() > MAX_BYTES ? new NoImageException("too large") : new IOException("timeout");
        } finally {
            sending.cancel(true);
        }
        int status = response.statusCode();
        // 415: その形(GIF)では出せない絵文字
        if (status == 404 || status == 410 || status == 415) {
            throw new NoImageException("status " + status);
        }
        if (status != 200) {
            throw new IOException("status " + status);
        }
        if (body.size() > MAX_BYTES) {
            throw new NoImageException("too large");
        }
        return body.toByteArray();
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
