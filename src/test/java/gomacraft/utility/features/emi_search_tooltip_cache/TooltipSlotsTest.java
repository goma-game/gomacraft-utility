package gomacraft.utility.features.emi_search_tooltip_cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore.Entry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 保存が鍵ごとに分かれ、サーバを移っても互いを上書きしないこと。数の上限を越えたら、いちばん長く使っていないものから
 * 消えること(emi_search_tooltip_cache、#148)。
 *
 * <p>残す理由: 保存が黙って 1 つに戻ると、何も赤くならずに、サーバを行き来するたびに作り置きが外れる(#148 の症状)。
 */
class TooltipSlotsTest {
    @TempDir
    Path dir;

    private static Map<String, String> key(String server, String recipes) {
        Map<String, String> key = new LinkedHashMap<>();
        key.put("format", Integer.toString(TooltipStore.FORMAT));
        key.put("server", server);
        key.put("recipes", recipes);
        return key;
    }

    private static Map<String, Entry> entries(String line) {
        return Map.of("minecraft:stick#1", Entry.of(new String[] {line}));
    }

    private static void setTime(Path file, long millis) throws Exception {
        Files.setLastModifiedTime(file, FileTime.fromMillis(millis));
    }

    /** サーバ A → B → A と移っても、A の保存が残って読める(B の保存が上書きしない)。 */
    @Test
    void keysDoNotOverwriteEachOther() throws Exception {
        Map<String, String> a = key("proxy", "1:aaa");
        Map<String, String> b = key("proxy", "1:bbb");
        Path fileA = TooltipStore.slotFile(dir, a);
        Path fileB = TooltipStore.slotFile(dir, b);
        assertNotEquals(fileA, fileB);
        TooltipStore.write(fileA, a, entries("from A"));
        TooltipStore.write(fileB, b, entries("from B"));
        TooltipStore.prune(dir, TooltipStore.MAX_SLOTS, fileB);

        TooltipStore.Snapshot back = TooltipStore.read(TooltipStore.slotFile(dir, a));
        assertTrue(back != null, "A の保存が消えた");
        assertTrue(TooltipStore.mismatches(back.key(), a).isEmpty());
        assertEquals("from A", back.entries().get("minecraft:stick#1").lines()[0]);
        assertEquals(b, TooltipStore.readKey(fileB));
    }

    /** 鍵の名前の並びが違っても同じ保存を指し、ファイルの名前に使えない文字を含まない。 */
    @Test
    void slotNameIsOrderIndependentAndSafe() {
        Map<String, String> reversed = new LinkedHashMap<>();
        reversed.put("recipes", "1:aaa");
        reversed.put("server", "proxy");
        reversed.put("format", Integer.toString(TooltipStore.FORMAT));
        Path file = TooltipStore.slotFile(dir, key("proxy", "1:aaa"));
        assertEquals(file, TooltipStore.slotFile(dir, reversed));
        assertTrue(file.getFileName().toString().matches("tooltips-[0-9a-f]{32}\\.bin"), file.toString());
    }

    /** 上限を越えたら、使った時刻のいちばん古いものから印ごと消え、いま書いた保存は時刻に依らず残る。 */
    @Test
    void pruneDropsLeastRecentlyUsed() throws Exception {
        int n = TooltipStore.MAX_SLOTS + 2;
        Path[] files = new Path[n];
        for (int i = 0; i < n; i++) {
            Map<String, String> k = key("server" + i, "1:" + i);
            files[i] = TooltipStore.slotFile(dir, k);
            TooltipStore.write(files[i], k, entries("x"));
            Files.writeString(TooltipStore.uncheckedMark(files[i]), "");
            setTime(files[i], 1_000_000L * (i + 1));
        }
        // 0 番は早く作ったが、さっき使った(読んで使うと時刻を今にする)
        TooltipStore.touch(files[0]);
        // 1 番はいちばん古い時刻だが、いま書いた保存として守る
        setTime(files[1], 1L);

        List<Path> removed = TooltipStore.prune(dir, TooltipStore.MAX_SLOTS, files[1]);

        assertEquals(List.of(files[3], files[2]), removed);
        for (Path p : removed) {
            assertFalse(Files.exists(p));
            assertFalse(Files.exists(TooltipStore.uncheckedMark(p)));
        }
        assertEquals(TooltipStore.MAX_SLOTS, TooltipStore.slots(dir).size());
        assertTrue(Files.exists(files[0]));
        assertTrue(Files.exists(files[1]));
    }

    /**
     * 対の保存が無い古い印・一時のファイル(書きかけで落ちた)は消え、新しいもの(書いている途中)・保存の在るもの・
     * いま書いている保存のものは残る。
     */
    @Test
    void pruneDropsOldOrphans() throws Exception {
        long old = System.currentTimeMillis() - TooltipStore.ORPHAN_AGE_MILLIS - 60_000L;
        Path gone = TooltipStore.slotFile(dir, key("gone", "1:a"));
        Path oldTmp = TooltipStore.tmpFile(gone);
        Path oldMark = TooltipStore.uncheckedMark(gone);
        Path writing = TooltipStore.tmpFile(TooltipStore.slotFile(dir, key("writing", "1:b")));
        Path kept = TooltipStore.slotFile(dir, key("kept", "1:c"));
        TooltipStore.write(kept, key("kept", "1:c"), entries("x"));
        Path keptMark = TooltipStore.uncheckedMark(kept);
        Path protect = TooltipStore.slotFile(dir, key("protect", "1:d"));
        Path protectTmp = TooltipStore.tmpFile(protect);
        for (Path p : List.of(oldTmp, oldMark, writing, keptMark, protectTmp)) {
            Files.writeString(p, "");
            setTime(p, old);
        }
        setTime(writing, System.currentTimeMillis());

        List<Path> removed = TooltipStore.prune(dir, TooltipStore.MAX_SLOTS, protect);

        assertEquals(java.util.Set.of(oldTmp, oldMark), java.util.Set.copyOf(removed));
        assertTrue(Files.exists(writing));
        assertTrue(Files.exists(keptMark));
        assertTrue(Files.exists(protectTmp));
    }

    /**
     * NeoForge でないサーバの保存は別の置き場に 1 つだけ置き、Mod のサーバの保存の数え(と消す順)に入らない。
     * 互いの prune が相手の保存を消さない。
     *
     * <p>残す理由: 数えが混ざると、待ち合わせの場所へ入るたびに Mod のサーバの保存が押し出され、何も赤くならずに
     * Mod のサーバへ戻るたびの作り直しが戻る。
     */
    @Test
    void otherServersHaveSeparateSlot() throws Exception {
        Path other = TooltipStore.otherDir(dir);
        Path[] mods = new Path[TooltipStore.MAX_SLOTS];
        for (int i = 0; i < mods.length; i++) {
            Map<String, String> k = key("mod" + i, "1:m");
            mods[i] = TooltipStore.slotFile(dir, k);
            TooltipStore.write(mods[i], k, entries("m"));
            setTime(mods[i], 1_000_000L * (i + 1));
        }
        Map<String, String> k1 = key("lobby1", "1:l");
        Map<String, String> k2 = key("lobby2", "1:l");
        Path l1 = TooltipStore.slotFile(other, k1);
        Path l2 = TooltipStore.slotFile(other, k2);
        TooltipStore.write(l1, k1, entries("l1"));
        setTime(l1, 1L);
        TooltipStore.write(l2, k2, entries("l2"));

        // Mod 側の数えに、別の置き場の保存は入らない
        assertEquals(TooltipStore.MAX_SLOTS, TooltipStore.slots(dir).size());
        assertTrue(TooltipStore.prune(dir, TooltipStore.MAX_SLOTS, mods[0]).isEmpty());
        // 別の置き場は 1 つだけ残り、Mod 側の保存には触らない
        assertEquals(List.of(l1), TooltipStore.prune(other, TooltipStore.MAX_OTHER_SLOTS, l2));
        assertEquals(List.of(l2), TooltipStore.slots(other));
        assertEquals(TooltipStore.MAX_SLOTS, TooltipStore.slots(dir).size());
    }

    /** 鍵の値を取れなかった鍵は保存しない側に倒れる。前の形の 1 つだけの保存は印ごと消え、鍵ごとの保存は残る。 */
    @Test
    void unavailableKeysAndLegacyFile() throws Exception {
        assertTrue(TooltipStore.available(key("proxy", "1:aaa")));
        assertFalse(TooltipStore.available(key("proxy", TooltipStore.UNAVAILABLE + 123)));

        Path legacy = dir.resolve("tooltips.bin");
        TooltipStore.write(legacy, key("proxy", "1:old"), entries("old"));
        Files.writeString(TooltipStore.uncheckedMark(legacy), "");
        Path slot = TooltipStore.slotFile(dir, key("proxy", "1:aaa"));
        TooltipStore.write(slot, key("proxy", "1:aaa"), entries("new"));

        assertTrue(TooltipStore.removeLegacy(dir));
        assertFalse(Files.exists(legacy));
        assertFalse(Files.exists(TooltipStore.uncheckedMark(legacy)));
        assertTrue(Files.exists(slot));
        assertEquals(List.of(slot), TooltipStore.slots(dir));
        assertFalse(TooltipStore.removeLegacy(dir));
    }
}
