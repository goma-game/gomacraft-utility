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

    private static String expect(String state) {
        return "gomacraft_utility: features emi_qio_stock=" + state + " emi_qio_quick_take=" + state
                + " emi_qio_grid_craft=" + state + " emi_qio_craft_history=" + state;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        // Mekanism の mod の版は jar の名前(1.21.1-10.7.19.85)ではなく、mods.toml の 10.7.19
        assertEquals(expect("on"), line(Map.of("mekanism", "10.7.19", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)"), line(Map.of("mekanism", "10.7.19", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: emi)"), line(Map.of("mekanism", "10.7.19"), false));
        assertEquals(expect("off(mod missing: mekanism)"), line(Map.of("emi", "1.1.24+1.21.1"), false));
        assertEquals(expect("off(version: mekanism 10.8.0 outside [10.7,10.8})"),
                line(Map.of("mekanism", "10.8.0", "emi", "1.1.24+1.21.1"), false));
    }
}
