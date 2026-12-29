package gomacraft.utility.selftest;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.oresurvey.OreSurvey;
import gomacraft.utility.oresurvey.OreSurveyServer;
import gomacraft.utility.oresurvey.OreTally;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedStoneOreBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 機能 {@code ore_survey} の自己検査(配る jar には入らない): 本物のチャンクの鉱石を、正しい高さの段に数える。 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OreSurveyGameTests {
    private OreSurveyGameTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void oresAreCountedAtTheirHeight(GameTestHelper helper) {
        helper.assertTrue(Features.registry().isOn(OreSurvey.ID),
                "ore_survey は on のはず: " + Features.registry().status(OreSurvey.ID));
        BlockPos at = helper.absolutePos(BlockPos.ZERO);
        var level = helper.getLevel();
        var chunk = level.getChunkAt(at);
        // 0 より下の高さ(負の段)でも合うこと。元のブロックは試験の後に戻す
        BlockPos low = new BlockPos(at.getX(), -9, at.getZ());
        BlockPos lit = low.above();
        var before = level.getBlockState(low);
        var beforeLit = level.getBlockState(lit);
        Map<String, Map<Integer, Integer>> empty = OreSurveyServer.count(chunk);
        level.setBlockAndUpdate(low, Blocks.DEEPSLATE_REDSTONE_ORE.defaultBlockState());
        level.setBlockAndUpdate(lit, Blocks.DEEPSLATE_REDSTONE_ORE.defaultBlockState()
                .setValue(RedStoneOreBlock.LIT, true));
        Map<String, Map<Integer, Integer>> counted = OreSurveyServer.count(chunk);
        level.setBlockAndUpdate(low, before);
        level.setBlockAndUpdate(lit, beforeLit);

        String id = "minecraft:deepslate_redstone_ore";
        helper.assertTrue(!empty.containsKey(id), "置く前から在る: " + empty);
        // -9 と -8 は別の段。光っている鉱石も同じブロックとして数える
        Map<Integer, Integer> expected = Map.of(Math.floorDiv(-9, OreTally.BIN), 1, Math.floorDiv(-8, OreTally.BIN), 1);
        helper.assertTrue(expected.equals(counted.get(id)), "数が違う: " + counted);
        helper.succeed();
    }
}
