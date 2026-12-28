package gomacraft.utility.selftest;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.sophisticated_slot_index.SophisticatedSlotIndex;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 機能 {@code sophisticated_slot_index} の自己検査(配る jar には入らない)。当て先のクラスは起動時の 1 行の前に
 * 読み込まれるので、本物の Sophisticated Core に当たらなければ、ここで on になっていない。
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SophisticatedSlotIndexGameTests {
    private SophisticatedSlotIndexGameTests() {
    }

    @GameTest(template = "empty")
    public static void appliesToTheRealController(GameTestHelper helper) {
        helper.assertTrue(Features.registry().isOn(SophisticatedSlotIndex.ID),
                "sophisticated_slot_index は on のはず: " + Features.registry().status(SophisticatedSlotIndex.ID));
        helper.succeed();
    }
}
