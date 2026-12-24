package gomacraft.utility.screenshot.server;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gomacraft.utility.screenshot.ScreenshotRules;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpoolTest {
    @TempDir
    Path game;

    @Test
    void writesTheImageAndThenTheMeta() throws IOException {
        Path dir = Spool.dir(game);
        byte[] image = InboxStateTest.png(100);
        UUID id = UUID.fromString("0123abcd-0000-0000-0000-000000000000");
        String stem = Spool.write(dir, image, ScreenshotRules.Format.PNG, ScreenshotRules.Target.BOTH, "こめんと \"1\"",
                "player_one", id, Instant.parse("2026-11-22T01:02:03Z"), 1);
        assertEquals("20261122T010203Z-0123abcd-00000001", stem);
        assertArrayEquals(image, Files.readAllBytes(dir.resolve(stem + ".png")));
        JsonObject meta = JsonParser.parseString(
                Files.readString(dir.resolve(stem + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
        assertEquals("player_one", meta.get("player").getAsString());
        assertEquals(id.toString(), meta.get("uuid").getAsString());
        assertEquals("png", meta.get("format").getAsString());
        assertEquals("both", meta.get("target").getAsString());
        assertEquals("こめんと \"1\"", meta.get("comment").getAsString());
        assertEquals("2026-11-22T01:02:03Z", meta.get("taken_at").getAsString());
        try (Stream<Path> files = Files.list(dir)) {
            List<String> names = files.map(p -> p.getFileName().toString()).sorted().toList();
            assertEquals(List.of(stem + ".json", stem + ".png"), names);
        }
    }

    @Test
    void isFullAtTheFileLimit() throws IOException {
        Path dir = Spool.dir(game);
        assertFalse(Spool.full(dir, 1));
        for (int i = 0; i < ScreenshotRules.SPOOL_MAX_FILES; i++) {
            assertFalse(Spool.full(dir, 1));
            Spool.write(dir, InboxStateTest.png(10), ScreenshotRules.Format.PNG, ScreenshotRules.Target.CHAT, "",
                    "p", UUID.randomUUID(), Instant.now(), i);
        }
        assertTrue(Spool.full(dir, 1));
    }

    @Test
    void admissionBeforeTheWritesDoesNotAllowBothToUseTheLastSlot() throws Exception {
        Path dir = Spool.dir(game);
        byte[] image = InboxStateTest.png(10);
        UUID player = UUID.randomUUID();
        Instant now = Instant.EPOCH;
        for (int i = 0; i < ScreenshotRules.SPOOL_MAX_FILES - 1; i++) {
            Spool.write(dir, image, ScreenshotRules.Format.PNG, ScreenshotRules.Target.CHAT, "", "p", player, now, i);
        }
        assertFalse(Spool.full(dir, 1));
        CountDownLatch start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> tryWrite(dir, image, player, now, 100, start));
            var second = workers.submit(() -> tryWrite(dir, image, player, now, 101, start));
            start.countDown();
            assertTrue(first.get(5, TimeUnit.SECONDS) ^ second.get(5, TimeUnit.SECONDS),
                    "空きが 1 件のときは片方だけを保存");
        }
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(ScreenshotRules.SPOOL_MAX_FILES,
                    files.filter(file -> file.getFileName().toString().endsWith(".png")).count());
        }
    }

    private static boolean tryWrite(Path dir, byte[] image, UUID player, Instant now, int random, CountDownLatch start)
            throws Exception {
        start.await();
        try {
            Spool.write(dir, image, ScreenshotRules.Format.PNG, ScreenshotRules.Target.CHAT, "", "p", player, now, random);
            return true;
        } catch (Spool.FullException full) {
            return false;
        }
    }

    @Test
    void aMetaWriteFailureRemovesTheJustWrittenImage() throws IOException {
        Path dir = Spool.dir(game);
        Files.createDirectories(dir);
        byte[] image = InboxStateTest.png(100);
        UUID id = UUID.fromString("0123abcd-0000-0000-0000-000000000000");
        Instant now = Instant.parse("2026-11-22T01:02:03Z");
        String stem = ScreenshotRules.stem(now, id, 1);
        // メタの一時ファイルと同じ名前のディレクトリで、画像の設置後の書き込みを失敗させる。
        Files.createDirectory(dir.resolve("." + stem + ".json.tmp"));
        assertThrows(IOException.class, () -> Spool.write(
                dir, image, ScreenshotRules.Format.PNG, ScreenshotRules.Target.BOTH, "", "p", id, now, 1));
        assertFalse(Files.exists(dir.resolve(stem + ".png")), "メタが失敗したときは画像を残さない");
        assertFalse(Files.exists(dir.resolve(stem + ".json")));
        assertFalse(Files.exists(dir.resolve("." + stem + ".png.tmp")));
    }
}
