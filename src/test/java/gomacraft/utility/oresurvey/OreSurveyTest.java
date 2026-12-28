package gomacraft.utility.oresurvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/** 鉱石の実測(#237)の、集計・まとめ・通信の並び。 */
class OreSurveyTest {
    private static final String DIM = "minecraft:overworld";
    private static final String ORE = "minecraft:iron_ore";

    @Test
    void theSameChunkIsCountedOnce() {
        OreTally tally = new OreTally("w");
        tally.add(DIM, 1, Map.of(ORE, Map.of(-1, 4)));
        tally.add(DIM, 1, Map.of(ORE, Map.of(-1, 4)));
        // 鉱石の無いチャンクも平均の分母に入る
        tally.add(DIM, 2, Map.of());
        assertEquals(2, tally.dimensions().get(DIM).chunks());
        assertEquals(Map.of(-1, 4.0), tally.dimensions().get(DIM).ores().get(ORE));
    }

    @Test
    void reachingTheCapKeepsTheAverage() {
        OreTally tally = new OreTally("w");
        for (long i = 0; i < OreTally.MAX_CHUNKS; i++) {
            tally.add(DIM, i, Map.of(ORE, Map.of(2, 3)));
        }
        OreTally.Dimension d = tally.dimensions().get(DIM);
        assertEquals(OreTally.MAX_CHUNKS / 2.0, d.chunks());
        assertEquals(3.0, d.ores().get(ORE).get(2) / d.chunks());
        assertTrue(tally.wants(DIM, 0), "上限に届いたら、数えた場所の記録は捨てる");
    }

    @Test
    void theRecordSurvivesARestart() {
        OreTally tally = new OreTally("w");
        tally.add(DIM, -5, Map.of(ORE, Map.of(-8, 1, 3, 2)));
        OreTally back = OreTally.fromJson(tally.toJson());
        assertFalse(back.dirty());
        assertFalse(back.wants(DIM, -5));
        assertEquals(tally.dimensions().get(DIM).ores(), back.dimensions().get(DIM).ores());
        assertEquals(1, back.dimensions().get(DIM).chunks());
        assertEquals("w", back.world());
        // 写しは、元を続けて数えても変わらない
        OreTally copy = tally.copy();
        tally.add(DIM, 9, Map.of(ORE, Map.of(3, 1)));
        assertEquals(back.toJson(), copy.toJson());
        assertThrows(RuntimeException.class, () -> OreTally.fromJson("{\"format\":99,\"dimensions\":{}}"));
        assertThrows(RuntimeException.class, () -> OreTally.fromJson("[]"));
    }

    @Test
    void aDimensionWithoutOresGivesUpItsPlace() {
        OreTally tally = new OreTally("w");
        for (int i = 0; i < OreTally.MAX_DIMENSIONS; i++) {
            tally.add("example:d" + i, 1, i == 7 ? Map.of() : Map.of(ORE, Map.of(0, 1)));
        }
        assertTrue(tally.wants(DIM, 1));
        tally.add(DIM, 1, Map.of(ORE, Map.of(0, 1)));
        assertEquals(OreTally.MAX_DIMENSIONS, tally.dimensions().size());
        assertFalse(tally.dimensions().containsKey("example:d7"));
        // 外せるものが無ければ、新しいほうを断る
        assertFalse(tally.wants("example:late", 1));
    }

    @Test
    void dimensionsNamedAfterAPlayerAreLeftOut() {
        assertTrue(OreSurveyServer.personal("example:island/01234567-89ab-cdef-0123-456789abcdef"));
        assertTrue(OreSurveyServer.personal("example:p_0123456789abcdef0123456789abcdef"));
        assertFalse(OreSurveyServer.personal("minecraft:the_nether"));
    }

    @Test
    void gapsBetweenHeightsAreFilledWithZero() {
        assertEquals(List.of(1F, 0F, 2F),
                OreSurveyServer.perChunk(new TreeMap<>(Map.of(-1, 4.0, 1, 8.0)), 4));
    }

    @Test
    void stoneAndDeepslateShareOnePage() {
        OreCharts.Ore stone = new OreCharts.Ore(ORE, List.of("minecraft:raw_iron"), 0, List.of(1F, 5F));
        OreCharts.Ore deep = new OreCharts.Ore("minecraft:deepslate_iron_ore", List.of("minecraft:raw_iron"), -2,
                List.of(2F, 3F, 4F));
        OreCharts.Ore other = new OreCharts.Ore("example:odd_ore", List.of(), 1, List.of(1F));
        List<OreCharts.Chart> charts = OreCharts.of(DIM, 100, List.of(stone, deep, other),
                block -> OreCharts.kind(block, block.contains("iron")
                        ? List.of("ores", "ores_in_ground/stone", "ores/iron") : List.of("ores")));
        assertEquals(2, charts.size());
        OreCharts.Chart iron = charts.get(0);
        assertEquals("c:ores/iron", iron.kind());
        assertEquals(-2, iron.firstBin());
        assertEquals(List.of(2F, 3F, 5F, 5F), iron.perChunk());
        assertEquals(15F, iron.total());
        // 同じ数なら下の段
        assertEquals(0, iron.bestBin());
        assertEquals(0F, iron.at(9));
        assertEquals(List.of("minecraft:raw_iron"), iron.drops());
        assertEquals("example:odd_ore", charts.get(1).kind());
    }

    @Test
    void thePayloadReadsBackAsWritten() {
        OreSurveyPayload payload = new OreSurveyPayload(List.of(new OreSurveyPayload.Dim(
                ResourceLocation.parse(DIM), 120, List.of(new OreSurveyPayload.Ore(ResourceLocation.parse(ORE),
                        List.of(ResourceLocation.parse("minecraft:raw_iron")), -8, List.of(0.5F, 0F, 2F))))));
        ByteBuf buf = Unpooled.buffer();
        OreSurveyPayload.CODEC.encode(buf, payload);
        assertEquals(payload, OreSurveyPayload.CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }
}
