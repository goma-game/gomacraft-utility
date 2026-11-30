package gomacraft.utility.emiit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiItFeaturesTest {
    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiItFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    /** EMI が要る 4 つ(在庫・取り出し・格子に並べる・履歴)と、EMI に依らない英語名の検索。 */
    private static String expect(String withEmi, String search) {
        return "gomacraft_utility: features emi_it_stock=" + withEmi + " emi_it_quick_craft=" + withEmi
                + " emi_it_grid_craft=" + withEmi + " emi_it_craft_history=" + withEmi + " it_english_search=" + search;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on", "on"),
                line(Map.of("integratedterminals", "1.11.1", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)", "off(client only)"),
                line(Map.of("integratedterminals", "1.11.1", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void searchDoesNotNeedEmi() {
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("integratedterminals", "1.11.1"), false));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: integratedterminals)", "off(mod missing: integratedterminals)"),
                line(Map.of("emi", "1.1.24+1.21.1"), false));
        String version = "off(version: integratedterminals 1.12.0 outside [1.11,1.12})";
        assertEquals(expect(version, version),
                line(Map.of("integratedterminals", "1.12.0", "emi", "1.1.24+1.21.1"), false));
    }
}
