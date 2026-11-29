package gomacraft.utility.emirs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiRsFeaturesTest {
    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiRsFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String stock, String query) {
        return "gomacraft_utility: features emi_rs_stock=" + stock + " rs_stock_query=" + query;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on", "on"), line(Map.of("refinedstorage", "2.0.9", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void screenFeatureIsOffOnTheDedicatedServerButTheQueryAnswers() {
        assertEquals(expect("off(client only)", "on"),
                line(Map.of("refinedstorage", "2.0.9", "emi", "1.1.24+1.21.1"), true));
        // サーバの答えは EMI が無くても動き、AE2 も要らない
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("refinedstorage", "2.0.9"), true));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        assertEquals(expect("off(mod missing: refinedstorage)", "off(mod missing: refinedstorage)"),
                line(Map.of("emi", "1.1.24+1.21.1"), false));
        assertEquals(expect("off(version: refinedstorage 2.1.0 outside [2.0,2.1})",
                "off(version: refinedstorage 2.1.0 outside [2.0,2.1})"),
                line(Map.of("refinedstorage", "2.1.0", "emi", "1.1.24+1.21.1"), false));
    }
}
