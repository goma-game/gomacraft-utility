package gomacraft.utility.features.emi_search_tooltip_cache;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore.Entry;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.searchtree.SuffixArray;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * EMI の検索の作り置きの保存の形(emi_search_tooltip_cache)。合成のデータで、鍵が 1 つでも違えば使わないこと・壊れた保存を
 * 読んでも落ちないこと・作り置きを使っても使わなくても検索の結果が同じことを見る。
 */
class TooltipStoreTest {
    @TempDir
    Path dir;

    private static Map<String, String> sampleKey() {
        Map<String, String> key = new LinkedHashMap<>();
        key.put("format", "1");
        key.put("minecraft", "1.21.1");
        key.put("mods", "3:abc");
        key.put("mod_files", "3:def");
        key.put("language", "ja_jp");
        key.put("translations", "10:123");
        key.put("resource_packs", "vanilla\nmod_resources");
        key.put("resource_pack_files", "2:abc");
        key.put("server", "aa");
        key.put("registries", "5:x");
        key.put("tags", "5:y");
        key.put("recipes", "5:z");
        return key;
    }

    @Test
    void sameKeyHasNoMismatch() {
        assertEquals(List.of(), TooltipStore.mismatches(sampleKey(), sampleKey()));
    }

    /** 鍵のどの部品が変わっても、その名前が違いに出る(部品の一覧を回すので、足した部品も見落とさない)。 */
    @Test
    void everyKeyPartChangeIsAMiss() {
        for (String name : sampleKey().keySet()) {
            Map<String, String> changed = sampleKey();
            changed.put(name, changed.get(name) + "!");
            assertEquals(List.of(name), TooltipStore.mismatches(sampleKey(), changed), name);

            Map<String, String> missing = sampleKey();
            missing.remove(name);
            assertEquals(List.of(name), TooltipStore.mismatches(sampleKey(), missing), "抜け: " + name);
            assertEquals(List.of(name), TooltipStore.mismatches(missing, sampleKey()), "足し: " + name);
        }
    }

    @Test
    void oversizeEntriesDoNotFit() {
        assertTrue(TooltipStore.fits("a#1", null));
        assertTrue(TooltipStore.fits("a#1", new String[] {"x"}));
        assertFalse(TooltipStore.fits("a#1", new String[TooltipStore.MAX_LINES + 1]));
        String big = "あ".repeat(TooltipStore.MAX_STRING_BYTES / 3 + 1);
        assertFalse(TooltipStore.fits("a#1", new String[] {big}));
        assertFalse(TooltipStore.fits(big, null));
    }

    @Test
    void fingerprintIgnoresOrderButNotContent() {
        String a = TooltipStore.fingerprint(Stream.of("a", "b", "c"));
        assertEquals(a, TooltipStore.fingerprint(Stream.of("c", "a", "b")));
        assertFalse(a.equals(TooltipStore.fingerprint(Stream.of("a", "b"))));
        assertFalse(a.equals(TooltipStore.fingerprint(Stream.of("a", "b", "d"))));
        // 区切りをずらしただけの組も違う(長さを入れている)
        assertFalse(TooltipStore.fingerprint(Stream.of("ab", "c")).equals(TooltipStore.fingerprint(Stream.of("a", "bc"))));
    }

    @Test
    void roundTrip() throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        entries.put("minecraft:iron_ingot#1", Entry.of(new String[] {"Iron Ingot", "鉄インゴット", ""}));
        entries.put("minecraft:air#1", Entry.of(null));
        entries.put("mekanism:basic_energy_cube#1|{\"mekanism:energy\":1}", Entry.of(new String[0]));
        entries.put("silentgear:sword#1", Entry.unstableEntry());
        Path file = dir.resolve("c").resolve("tooltips.bin");
        TooltipStore.write(file, sampleKey(), entries);
        TooltipStore.Snapshot snapshot = TooltipStore.read(file);
        assertEquals(sampleKey(), snapshot.key());
        assertEquals(entries, snapshot.entries());
        assertTrue(snapshot.entries().get("silentgear:sword#1").unstable());
        assertNull(snapshot.entries().get("minecraft:air#1").lines());
        assertFalse(Files.exists(file.resolveSibling("tooltips.bin.tmp")));
        assertNull(TooltipStore.read(dir.resolve("none.bin")));
    }

    /** 壊れた保存(切れた・混ざった・形の版が違う・長さが上限を越える)は IOException にする(大きな配列を取らずに)。 */
    @Test
    void corruptFilesThrowIOException() throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (int i = 0; i < 200; i++) {
            entries.put("mod:item_" + i + "#1", Entry.of(new String[] {"line " + i, "行 " + i}));
        }
        ByteArrayOutputStream good = new ByteArrayOutputStream();
        TooltipStore.encode(good, sampleKey(), entries);
        byte[] bytes = good.toByteArray();

        for (int cut = 0; cut < bytes.length; cut += Math.max(1, bytes.length / 97)) {
            byte[] truncated = Arrays.copyOf(bytes, cut);
            assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(truncated)), "cut " + cut);
        }
        // 1 バイトを変えた保存は、読めないか、元と同じ中身になる(違う中身を黙って返さない —— gzip の CRC まで読む)
        TooltipStore.Snapshot original = TooltipStore.decode(new ByteArrayInputStream(bytes));
        for (int at = 0; at < bytes.length; at++) {
            byte[] flipped = bytes.clone();
            flipped[at] ^= 0x10;
            try {
                TooltipStore.Snapshot read = TooltipStore.decode(new ByteArrayInputStream(flipped));
                assertEquals(original.key(), read.key(), "flip " + at);
                assertEquals(original.entries(), read.entries(), "flip " + at);
            } catch (IOException expected) {
                // 読めない: 捨てて作り直す側
            }
        }
        Random random = new Random(75);
        for (int i = 0; i < 50; i++) {
            byte[] noise = new byte[random.nextInt(4096)];
            random.nextBytes(noise);
            assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(noise)));
        }
        assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(gzip(out -> {
            out.writeInt(TooltipStore.MAGIC);
            out.writeInt(TooltipStore.FORMAT + 1);
        }))));
        assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(gzip(out -> {
            out.writeInt(0x12345678);
        }))));
        // 長さの欄が上限を越える(読む前に止める)
        assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(gzip(out -> {
            out.writeInt(TooltipStore.MAGIC);
            out.writeInt(TooltipStore.FORMAT);
            out.writeInt(0);
            out.writeInt(Integer.MAX_VALUE);
        }))));
        assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(gzip(out -> {
            out.writeInt(TooltipStore.MAGIC);
            out.writeInt(TooltipStore.FORMAT);
            out.writeInt(1);
            out.writeInt(Integer.MAX_VALUE);
        }))));
        // 終わりの印が無い
        assertThrows(IOException.class, () -> TooltipStore.decode(new ByteArrayInputStream(gzip(out -> {
            out.writeInt(TooltipStore.MAGIC);
            out.writeInt(TooltipStore.FORMAT);
            out.writeInt(0);
            out.writeInt(0);
        }))));
    }

    @FunctionalInterface
    interface Body {
        void write(DataOutputStream out) throws IOException;
    }

    private static byte[] gzip(Body body) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            body.write(out);
        }
        return bytes.toByteArray();
    }

    // ---- 検索の結果が同じこと ----

    /** 合成の品(名前・Mod 名・ツールチップの文。EMI の品の代わり)。 */
    record Item(String key, String name, String path, String modName, String modId, List<Component> tooltip) {
    }

    private static List<Item> items() {
        List<Item> out = new ArrayList<>();
        out.add(new Item("minecraft:iron_ingot#1", "鉄インゴット", "iron_ingot", "Minecraft", "minecraft", List.of(
                Component.literal("鉄インゴット"), Component.literal("Iron Ingot").withStyle(ChatFormatting.GRAY))));
        out.add(new Item("mekanism:basic_energy_cube#1", "基本エネルギーキューブ", "basic_energy_cube", "Mekanism", "mekanism",
                List.of(Component.literal("基本エネルギーキューブ"),
                        Component.literal("Energy: ").append(Component.literal("4 MFE").withStyle(ChatFormatting.GREEN)),
                        Component.literal("Basic Energy Cube"))));
        out.add(new Item("ae2:fluix_crystal#1", "フルーシュクリスタル", "fluix_crystal", "Applied Energistics 2", "ae2",
                Arrays.asList(Component.literal("フルーシュクリスタル"), null, Component.literal("Fluix Crystal"),
                        Component.literal("ＡＥ２ の素材"))));
        out.add(new Item("minecraft:air#1", "空気", "air", "Minecraft", "minecraft", null));
        out.add(new Item("minecraft:stick#1", "棒", "stick", "Minecraft", "minecraft", List.of()));
        out.add(new Item("astralsorcery:aquamarine#1", "アクアマリン", "aquamarine", "Astral Sorcery", "astralsorcery",
                List.of(Component.literal("アクアマリン"), Component.literal("Aquamarine"),
                        Component.literal("İSTANBUL Straße"))));
        return out;
    }

    /** EMI 1.1.24 の {@code EmiSearch.bake} と同じ入れ方で 3 つの木を作り、検索語ごとに当たる品を返す。 */
    private static Map<String, Set<String>> search(List<Item> items, Map<String, List<Component>> tooltips,
            List<String> queries) {
        SuffixArray<Item> names = new SuffixArray<>();
        SuffixArray<Item> tips = new SuffixArray<>();
        SuffixArray<Item> mods = new SuffixArray<>();
        for (Item item : items) {
            names.add(item, item.name().toLowerCase());
            List<Component> tooltip = tooltips.get(item.key());
            if (tooltip != null) {
                for (int i = 1; i < tooltip.size(); i++) {
                    Component text = tooltip.get(i);
                    if (text != null) {
                        tips.add(item, text.getString().toLowerCase());
                    }
                }
            }
            mods.add(item, item.modName().toLowerCase());
            mods.add(item, item.modId().toLowerCase());
            names.add(item, item.path().toLowerCase());
        }
        names.generate();
        tips.generate();
        mods.generate();
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (String q : queries) {
            Set<String> hit = new TreeSet<>();
            String lower = q.toLowerCase();
            names.search(lower).forEach(i -> hit.add("name:" + i.key()));
            tips.search(lower).forEach(i -> hit.add("tooltip:" + i.key()));
            mods.search(lower).forEach(i -> hit.add("mod:" + i.key()));
            out.put(q, hit);
        }
        return out;
    }

    @Test
    void searchResultsAreTheSameWithAndWithoutTheCache() throws IOException {
        List<Item> items = items();
        List<String> queries = List.of("iron", "Iron Ingot", "鉄", "インゴット", "energy", "4 mfe", "basic",
                "mekanism", "Applied", "ae2", "ＡＥ２", "fluix", "aquamarine", "アクア", "astral", "straße", "i̇stanbul",
                "istanbul", "minecraft", "stick", "棒", "空気", "zzz");

        Map<String, List<Component>> fresh = new LinkedHashMap<>();
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (Item item : items) {
            fresh.put(item.key(), item.tooltip());
            entries.put(item.key(), Entry.of(TooltipLines.capture(item.tooltip())));
        }
        Path file = dir.resolve("tooltips.bin");
        TooltipStore.write(file, sampleKey(), entries);
        TooltipStore.Snapshot snapshot = TooltipStore.read(file);
        Map<String, List<Component>> served = new LinkedHashMap<>();
        for (Item item : items) {
            served.put(item.key(), TooltipLines.serve(snapshot.entries().get(item.key()).lines()));
        }

        Map<String, Set<String>> without = search(items, fresh, queries);
        Map<String, Set<String>> with = search(items, served, queries);
        assertEquals(without, with);
        // 試験が空振りしていないこと(英語名・日本語名・Mod 名の検索が、それぞれ当たっている)
        assertTrue(without.get("Iron Ingot").contains("tooltip:minecraft:iron_ingot#1"));
        assertTrue(without.get("鉄").contains("name:minecraft:iron_ingot#1"));
        assertTrue(without.get("mekanism").contains("mod:mekanism:basic_energy_cube#1"));
        assertTrue(without.get("4 mfe").contains("tooltip:mekanism:basic_energy_cube#1"));
        assertTrue(without.get("zzz").isEmpty());
    }

    @Test
    void captureKeepsOnlyWhatBakeUses() {
        assertNull(TooltipLines.capture(null));
        assertNull(TooltipLines.serve(null));
        assertArrayEquals(new String[0], TooltipLines.capture(List.of()));
        assertArrayEquals(new String[0], TooltipLines.capture(List.of(Component.literal("名前だけ"))));
        assertArrayEquals(new String[] {"a", "b c"}, TooltipLines.capture(Arrays.asList(
                Component.literal("名前"), Component.literal("a"), null,
                Component.literal("b ").append(Component.literal("c")))));
        List<Component> served = TooltipLines.serve(new String[] {"a", "b c"});
        assertEquals(3, served.size());
        assertArrayEquals(new String[] {"a", "b c"}, TooltipLines.capture(served));
    }
}
