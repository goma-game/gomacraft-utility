package gomacraft.utility.features.emi_search_tooltip_cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore.Entry;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.ChatFormatting;
import net.minecraft.client.searchtree.SuffixArray;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 作り置きを使っても使わなくても、EMI の検索の結果が同じこと(emi_search_tooltip_cache)。合成の品で、文の取り出し・保存・
 * 読み直し・戻しを通した後の検索と、通さない検索を比べる。
 *
 * <p>残す理由: 作り置きを通した文が黙ってずれると、何も赤くならずに、配るクライアント全部の検索が当たらなくなる
 * (鍵の違い・壊れた保存・修飾キーの区間は、手元で 1 回確かめた)。
 */
class TooltipStoreTest {
    @TempDir
    Path dir;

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

    /** 組み立ての版の EMI の {@code EmiSearch.bake} と同じ入れ方で 3 つの木を作り、検索語ごとに当たる品を返す。 */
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
        Map<String, String> key = Map.of("format", Integer.toString(TooltipStore.FORMAT));
        Path file = dir.resolve("tooltips.bin");
        TooltipStore.write(file, key, entries);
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

    /**
     * 鍵の mod_files は、同じ Mod の組なら起動をまたいで同じで、Mod を 1 つ替えると変わる。jar の中の jar を開いた
     * ファイルシステムの根(Sodium の形)は、開くたびに更新の時刻が変わるので、時刻を鍵に入れない。
     */
    @Test
    void modFilesKeyIsStableAcrossLaunchesAndChangesWithAMod() throws Exception {
        Path a = jar("a.jar", "one");
        Path b = jar("b.jar", "two");
        String first = modFiles(List.of("a.jar", "b.jar"), List.of(a, b), b);
        Thread.sleep(20);
        String second = modFiles(List.of("a.jar", "b.jar"), List.of(a, b), b);
        assertEquals(first, second, "同じ組で鍵が変わった(jar の中の jar の根の時刻を入れている)");
        Path c = jar("c.jar", "three-longer");
        assertTrue(!first.equals(modFiles(List.of("a.jar", "c.jar"), List.of(a, c), b)), "Mod を替えても鍵が変わらない");
    }

    private Path jar(String name, String body) throws IOException {
        Path path = dir.resolve(name);
        try (var out = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(path))) {
            out.putNextEntry(new java.util.zip.ZipEntry("x.txt"));
            out.write(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return path;
    }

    /** 外の jar と、{@code nested} を zip のファイルシステムで開いた根(起動のたびに開き直す)を並べた鍵。 */
    private static String modFiles(List<String> names, List<Path> files, Path nested) throws IOException {
        try (var fs = java.nio.file.FileSystems.newFileSystem(nested)) {
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < files.size(); i++) {
                lines.add(TooltipStore.describeModFile(names.get(i), files.get(i)));
            }
            lines.add(TooltipStore.describeModFile("nested-mod.jar", fs.getPath("/")));
            return TooltipStore.fingerprint(lines.stream());
        }
    }
}
