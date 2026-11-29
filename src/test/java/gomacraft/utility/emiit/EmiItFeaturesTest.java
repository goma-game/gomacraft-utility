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

    private static String expect(String stock) {
        return "gomacraft_utility: features emi_it_stock=" + stock;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on"), line(Map.of("integratedterminals", "1.11.1", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)"),
                line(Map.of("integratedterminals", "1.11.1", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: integratedterminals)"), line(Map.of("emi", "1.1.24+1.21.1"), false));
        assertEquals(expect("off(version: integratedterminals 1.12.0 outside [1.11,1.12})"),
                line(Map.of("integratedterminals", "1.12.0", "emi", "1.1.24+1.21.1"), false));
    }
}
