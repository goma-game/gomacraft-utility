package gomacraft.utility.screenshot.server;

import com.google.gson.JsonObject;
import gomacraft.utility.screenshot.ScreenshotRules;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.UUID;

/**
 * サーバの置き場(ゲームのフォルダの {@code gomacraft_utility/screenshots/})。1 枚は画像と、メタの {@code .json} の
 * 2 つ。⚠ {@code .json} を最後に置く —— 在れば揃っている印(取り出す側はこれを見て拾う)。
 *
 * <p>⚠ 形は 配布側の取り出しの helper との約束。
 */
public final class Spool {
    private Spool() {
    }

    public static Path dir(Path gameDir) {
        return gameDir.resolve("gomacraft_utility").resolve("screenshots");
    }

    /**
     * もう 1 枚({@code imageBytes})が上限に入らないか(数と大きさ。途中の一時ファイルも数える)。置き場が無ければ空。
     *
     * <p>⚠ 受け始めに渡す大きさは送る側の申告なので、断るためだけに使う。書いてよいかは {@link #write} が実際の
     * 大きさで見る。
     */
    public static boolean full(Path dir, long imageBytes) throws IOException {
        return !hasRoom(dir, Math.max(1, imageBytes));
    }

    private static boolean hasRoom(Path dir, long imageBytes) throws IOException {
        if (imageBytes > ScreenshotRules.SPOOL_MAX_BYTES) {
            return false;
        }
        int files = 0;
        long bytes = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                if (p.getFileName().toString().endsWith(".json")) {
                    continue;
                }
                BasicFileAttributes attr;
                try {
                    attr = Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                } catch (NoSuchFileException removed) {
                    // 取り出し側が掃除したファイルはもう空き枠を使わない。
                    continue;
                }
                if (attr.isRegularFile()) {
                    files++;
                    bytes += attr.size();
                    if (files >= ScreenshotRules.SPOOL_MAX_FILES
                            || bytes > ScreenshotRules.SPOOL_MAX_BYTES - imageBytes) {
                        return false;
                    }
                }
            }
        } catch (NoSuchFileException absent) {
            return true;
        }
        return true;
    }

    /** 受付後にほかの投稿が先に書かれ、新しい 1 枚が上限に収まらなくなった。 */
    public static final class FullException extends IOException {
        FullException() {
            super("Screenshot spool is full");
        }
    }

    /**
     * 1 枚を書く(一時ファイル → rename、画像 → メタの順)。置いた名前(拡張子の前)を返す。
     * 同じサーバープロセスの書き込みが重なるので、保存直前の上限判定からメタの設置まではまとめて行う。
     */
    public static synchronized String write(Path dir, byte[] image, ScreenshotRules.Format format,
            ScreenshotRules.Target target, String comment, String playerName, UUID playerId, Instant now, int random)
            throws IOException {
        Files.createDirectories(dir);
        if (!hasRoom(dir, image.length)) {
            throw new FullException();
        }
        String stem = ScreenshotRules.stem(now, playerId, random);
        String imageName = stem + "." + format.extension;
        String metaName = stem + ".json";
        Path imagePath = dir.resolve(imageName);
        if (Files.exists(imagePath, LinkOption.NOFOLLOW_LINKS)
                || Files.exists(dir.resolve(metaName), LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Screenshot spool name is already in use");
        }
        JsonObject meta = new JsonObject();
        meta.addProperty("player", playerName);
        meta.addProperty("uuid", playerId.toString());
        meta.addProperty("taken_at", now.toString());
        meta.addProperty("format", format.extension);
        // 行き先の種類だけ(チャンネルの ID は Bot が宣言から引く)
        meta.addProperty("target", target.key());
        if (!comment.isEmpty()) {
            meta.addProperty("comment", comment);
        }
        place(dir, imageName, image);
        try {
            place(dir, metaName, meta.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            try {
                Files.deleteIfExists(imagePath);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
        return stem;
    }

    private static void place(Path dir, String name, byte[] content) throws IOException {
        Path tmp = dir.resolve("." + name + ".tmp");
        try {
            Files.write(tmp, content);
            Path target = dir.resolve(name);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // 元例外の送出を妨げない
            }
        }
    }
}
