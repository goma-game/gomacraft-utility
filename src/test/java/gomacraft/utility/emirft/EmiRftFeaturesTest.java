package gomacraft.utility.emirft;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiRftFeaturesTest {
    private static final String EMI = "1.1.24+1.21.1";
    private static final String RFT = "1.21-6.0.5";

    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiRftFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String emiFeatures, String query, String englishSearch) {
        return "gomacraft_utility: features emi_rft_stock=" + emiFeatures + " emi_rft_stock_query=" + query
                + " emi_rft_quick_take=" + emiFeatures + " emi_rft_grid_craft=" + emiFeatures
                + " emi_rft_craft_history=" + emiFeatures + " rft_english_search=" + englishSearch;
    }

    @Test
    void onForTheVersionThePackRuns() {
        assertEquals(expect("on", "on", "on"), line(Map.of("rftoolsstorage", RFT, "emi", EMI), false));
    }

    @Test
    void onlyTheQueryRunsOnTheDedicatedServer() {
        // 在庫数の問いに答えるのはサーバ。ほかは画面の機能
        assertEquals(expect("off(client only)", "on", "off(client only)"),
                line(Map.of("rftoolsstorage", RFT, "emi", EMI), true));
    }

    @Test
    void englishSearchAndQueryDoNotNeedEmi() {
        assertEquals(expect("off(mod missing: emi)", "on", "on"), line(Map.of("rftoolsstorage", RFT), false));
    }

    @Test
    void offWithoutRftoolsStorage() {
        assertEquals(expect("off(mod missing: rftoolsstorage)", "off(mod missing: rftoolsstorage)",
                "off(mod missing: rftoolsstorage)"), line(Map.of("emi", EMI), false));
    }
}
