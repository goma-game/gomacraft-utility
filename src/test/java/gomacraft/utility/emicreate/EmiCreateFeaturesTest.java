package gomacraft.utility.emicreate;

import static org.junit.jupiter.api.Assertions.assertEquals;

import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmiCreateFeaturesTest {
    private static String line(Map<String, String> mods, boolean dedicatedServer) {
        return FeatureRegistry.evaluate(EmiCreateFeatures.all(), id -> Optional.ofNullable(mods.get(id)),
                FeatureConfig.parse(""), s -> { }, dedicatedServer).line();
    }

    private static String expect(String withEmi, String english) {
        return "gomacraft_utility: features emi_create_stock=" + withEmi + " emi_create_order=" + withEmi
                + " create_english_search=" + english;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        // Create の mod の版は jar の名前(create-1.21.1-6.0.10)ではなく、mods.toml の 6.0.10
        assertEquals(expect("on", "on"), line(Map.of("create", "6.0.10", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void offOnTheDedicatedServer() {
        assertEquals(expect("off(client only)", "off(client only)"),
                line(Map.of("create", "6.0.10", "emi", "1.1.24+1.21.1"), true));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        // 英語名の検索は Create の検索欄だけを使うので、EMI が無くても入
        assertEquals(expect("off(mod missing: emi)", "on"), line(Map.of("create", "6.0.10"), false));
        assertEquals(expect("off(mod missing: create)", "off(mod missing: create)"),
                line(Map.of("emi", "1.1.24+1.21.1"), false));
        assertEquals(expect("off(version: create 6.1.0 outside [6.0,6.1})", "off(version: create 6.1.0 outside [6.0,6.1})"),
                line(Map.of("create", "6.1.0", "emi", "1.1.24+1.21.1"), false));
    }
}
