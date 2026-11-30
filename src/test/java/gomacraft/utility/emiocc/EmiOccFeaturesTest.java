package gomacraft.utility.emiocc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiOccFeaturesTest {
    private static final String EMI = "1.1.24+1.21.1";

    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiOccFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String emiFeatures, String englishSearch) {
        return expect(emiFeatures, englishSearch, englishSearch);
    }

    /** {@code query} は閉じた間の問い合わせ(サーバでも動き、EMI に依らない)。 */
    private static String expect(String emiFeatures, String englishSearch, String query) {
        return "gomacraft_utility: features emi_occ_stock=" + emiFeatures + " occ_stock_query=" + query
                + " emi_occ_quick_take=" + emiFeatures
                + " emi_occ_grid_craft=" + emiFeatures + " emi_occ_craft_history=" + emiFeatures
                + " occ_english_search=" + englishSearch;
    }

    @Test
    void onForTheVersionThePackRuns() {
        assertEquals(expect("on", "on"), line(Map.of("occultism", "1.227.0", "emi", EMI), false));
    }

    @Test
    void onForLaterReleasesOfTheSameMajor() {
        // Occultism は版ごとに真ん中の数を上げるので、真ん中の数では切らない(EmiOccFeatures#OCCULTISM)
        assertEquals(expect("on", "on"), line(Map.of("occultism", "1.240.3", "emi", EMI), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        // 閉じた間の問い合わせはサーバが答えるので、専用サーバでも on
        assertEquals(expect("off(client only)", "off(client only)", "on"),
                line(Map.of("occultism", "1.227.0", "emi", EMI), true));
    }

    @Test
    void englishSearchDoesNotNeedEmi() {
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("occultism", "1.227.0"), false));
    }

    @Test
    void offForOlderOrNextMajorAndMissingMod() {
        assertTrue(line(Map.of("occultism", "1.226.0", "emi", EMI), false).contains("occultism 1.226.0 outside"));
        assertTrue(line(Map.of("occultism", "2.0.0", "emi", EMI), false).contains("occultism 2.0.0 outside"));
        assertEquals(expect("off(mod missing: occultism)", "off(mod missing: occultism)"),
                line(Map.of("emi", EMI), false));
    }
}
