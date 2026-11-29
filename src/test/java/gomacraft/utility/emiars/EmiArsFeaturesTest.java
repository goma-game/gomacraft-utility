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

    private static String expect(String stock) {
        return "gomacraft_utility: features emi_ars_stock=" + stock;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on"), line(Map.of("ars_nouveau", "5.13.5", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)"),
                line(Map.of("ars_nouveau", "5.13.5", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: ars_nouveau)"), line(Map.of("emi", "1.1.24+1.21.1"), false));
        assertEquals(expect("off(version: ars_nouveau 5.14.0 outside [5.13.5,5.14})"),
                line(Map.of("ars_nouveau", "5.14.0", "emi", "1.1.24+1.21.1"), false));
    }
}
