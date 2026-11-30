package gomacraft.utility.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.Features;
import gomacraft.utility.feature.Feature;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 設定の画面の並び({@link SettingsLayout})。タブは 4 つ(ストレージと EMI・検索・共有と表示・開発者 —— #115)で、
 * 画面に出す機能と宣言した項目のどれも、置き忘れの「その他」のタブに落ちないこと(落ちると、どこに在るかが分からない)。
 */
class SettingsLayoutTest {
    private static List<SettingsLayout.Tab> built() throws Exception {
        List<String> shown = new ArrayList<>();
        for (Feature f : Features.catalog(false)) {
            if (f.shownInClientSettings()) {
                shown.add(f.id());
            }
        }
        return SettingsLayout.build(shown, SettingsLangTest.declaredSettings());
    }

    @Test
    void everythingIsPlacedInTheFourTabs() throws Exception {
        List<SettingsLayout.Tab> tabs = built();
        List<String> leftovers = new ArrayList<>();
        for (SettingsLayout.Tab tab : tabs) {
            if (tab.id().equals(SettingsLayout.OTHER)) {
                SettingsLayout.walk(tab.nodes(), 0, (node, depth) -> leftovers.add(node.labelKey()));
            }
        }
        assertTrue(leftovers.isEmpty(), "並びに置き忘れた機能・項目(SettingsLayout へ置く): " + leftovers);
        assertEquals(List.of(SettingsLayout.STORAGE_EMI, SettingsLayout.SEARCH, SettingsLayout.SHARE,
                SettingsLayout.DEV), tabs.stream().map(SettingsLayout.Tab::id).toList());
    }

    @Test
    void storageTabIsGroupedByMod() throws Exception {
        SettingsLayout.Tab storage = SettingsLayout.declared().get(0);
        assertEquals(SettingsLayout.STORAGE_EMI, storage.id());
        List<String> heads = new ArrayList<>();
        for (SettingsLayout.Node node : storage.nodes()) {
            heads.add(node instanceof SettingsLayout.GroupNode g ? g.id() : "(見出しでない) " + node.labelKey());
        }
        assertEquals(List.of("ae2", "rs", "it", "ars", "qio", "occultism", "create", "rftools"), heads);
    }
}
