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

    /**
     * @param emi    EMI が要る画面の機能(在庫数・取り出し・クラフト履歴)の状態
     * @param query  問い合わせの口の状態
     * @param search 格子の検索(EMI に依らない画面の機能)の状態
     */
    private static String expect(String emi, String query, String search) {
        return "gomacraft_utility: features emi_rs_stock=" + emi + " rs_stock_query=" + query
                + " emi_rs_quick_craft=" + emi + " emi_rs_grid_craft=" + emi + " emi_rs_craft_history=" + emi + " rs_english_search=" + search;
    }

    @Test
    void onForTheVersionsThePackRuns() {
        assertEquals(expect("on", "on", "on"),
                line(Map.of("refinedstorage", "2.0.9", "emi", "1.1.24+1.21.1"), false));
    }

    @Test
    void screenFeaturesAreOffOnTheDedicatedServerButTheQueryAnswers() {
        assertEquals(expect("off(client only)", "on", "off(client only)"),
                line(Map.of("refinedstorage", "2.0.9", "emi", "1.1.24+1.21.1"), true));
        // サーバの答えは EMI が無くても動き、AE2 も要らない
        assertEquals(expect("off(mod missing: emi)", "on", "off(client only)"),
                line(Map.of("refinedstorage", "2.0.9"), true));
        // 格子の検索は EMI が無くても動く
        assertEquals(expect("off(mod missing: emi)", "on", "on"), line(Map.of("refinedstorage", "2.0.9"), false));
    }

    @Test
    void offForOtherSeriesAndMissingMods() {
        String missing = "off(mod missing: refinedstorage)";
        assertEquals(expect(missing, missing, missing), line(Map.of("emi", "1.1.24+1.21.1"), false));
        String version = "off(version: refinedstorage 2.1.0 outside [2.0,2.1})";
        assertEquals(expect(version, version, version),
                line(Map.of("refinedstorage", "2.1.0", "emi", "1.1.24+1.21.1"), false));
    }
}
