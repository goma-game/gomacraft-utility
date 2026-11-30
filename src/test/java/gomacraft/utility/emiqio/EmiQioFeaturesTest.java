package gomacraft.utility.emiqio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiQioFeaturesTest {
    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiQioFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String withEmi, String english) {
        return "gomacraft_utility: features emi_qio_stock=" + withEmi + " emi_qio_quick_take=" + withEmi
                + " emi_qio_grid_craft=" + withEmi + " emi_qio_craft_history=" + withEmi
                + " qio_english_search=" + english;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        // Mekanism の mod の版は jar の名前(1.21.1-10.7.19.85)ではなく、mods.toml の 10.7.19
        assertEquals(expect("on", "on"), line(Map.of("mekanism", "10.7.19", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)", "off(client only)"),
                line(Map.of("mekanism", "10.7.19", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void englishSearchDoesNotNeedEmi() {
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("mekanism", "10.7.19"), false));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: mekanism)", "off(mod missing: mekanism)"),
                line(Map.of("emi", "1.1.24+1.21.1"), false));
        String outside = "off(version: mekanism 10.8.0 outside [10.7,10.8})";
        assertEquals(expect(outside, outside), line(Map.of("mekanism", "10.8.0", "emi", "1.1.24+1.21.1"), false));
    }
}
