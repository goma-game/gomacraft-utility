package gomacraft.utility.emiars;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiArsFeaturesTest {
    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiArsFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String withEmi, String english) {
        return "gomacraft_utility: features emi_ars_stock=" + withEmi + " emi_ars_quick_take=" + withEmi
                + " emi_ars_grid_craft=" + withEmi + " emi_ars_craft_history=" + withEmi + " ars_english_search=" + english;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on", "on"), line(Map.of("ars_nouveau", "5.13.5", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)", "off(client only)"),
                line(Map.of("ars_nouveau", "5.13.5", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void englishSearchDoesNotNeedEmi() {
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("ars_nouveau", "5.13.5"), false));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: ars_nouveau)", "off(mod missing: ars_nouveau)"),
                line(Map.of("emi", "1.1.24+1.21.1"), false));
        String outside = "off(version: ars_nouveau 5.14.0 outside [5.13.5,5.14})";
        assertEquals(expect(outside, outside),
                line(Map.of("ars_nouveau", "5.14.0", "emi", "1.1.24+1.21.1"), false));
    }
}
