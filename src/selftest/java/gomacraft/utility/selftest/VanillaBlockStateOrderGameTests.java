package gomacraft.utility.selftest;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.VanillaBlockStateOrder;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 機能 {@code vanilla_server_join} の、素のブロックの状態の並びの引き当て({@link VanillaBlockStateOrder})の自己検査
 * (配る jar には入らない)。これが黙って壊れると、NeoForge でないサーバの地形が全部別のブロックに見える。
 *
 * <p>同梱の基準の定義から引き当て、次を見る。
 * <ul>
 *   <li>代表のブロックで、素の数の ID(素の版の data generator の報告の値)から正しい状態が引けること。</li>
 *   <li>このサーバ(素のブロックの状態を変える Mod を積まない)では、引き当てた素の並びが、手元の通し番号の先頭と全部
 *       一致すること(並びの規則・定義の書き出しの誤りを、全部の状態で拾う)。</li>
 * </ul>
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VanillaBlockStateOrderGameTests {
    private VanillaBlockStateOrderGameTests() {
    }

    @GameTest(template = "empty")
    public static void vanillaIdsResolveToTheSameStates(GameTestHelper helper) {
        VanillaBlockStateOrder.Order order =
                VanillaBlockStateOrder.build(VanillaBlockStateOrder.definitions(), BuiltInRegistries.BLOCK);
        List<BlockState> byId = order.byVanillaId();
        helper.assertTrue(byId.size() == 26684, "素の状態の数が 26684 でない: " + byId.size());
        helper.assertTrue(order.mismatches().isEmpty(), "基準と手元が合わない: " + order.mismatches());

        // 素の数の ID(報告の値)→ 状態
        expect(helper, byId, 5946, Blocks.ORANGE_STAINED_GLASS.defaultBlockState());
        expect(helper, byId, 2354, Blocks.OBSIDIAN.defaultBlockState());
        expect(helper, byId, 5864, Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X));
        expect(helper, byId, 5865, Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.Z));
        expect(helper, byId, 539, Blocks.NOTE_BLOCK.defaultBlockState()
                .setValue(NoteBlock.INSTRUMENT, NoteBlockInstrument.HARP).setValue(NoteBlock.NOTE, 0)
                .setValue(NoteBlock.POWERED, false));
        expect(helper, byId, 802, Blocks.NOTE_BLOCK.defaultBlockState()
                .setValue(NoteBlock.INSTRUMENT, NoteBlockInstrument.FLUTE).setValue(NoteBlock.NOTE, 7)
                .setValue(NoteBlock.POWERED, true));
        expect(helper, byId, 7399, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 1));
        expect(helper, byId, 7401, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3));

        // このサーバでは、手元の通し番号の先頭が素の並びと同じ
        for (int id = 0; id < byId.size(); id++) {
            BlockState local = Block.stateById(id);
            if (local != byId.get(id)) {
                helper.fail("素の数の ID " + id + " が手元と違う: 引き当て " + byId.get(id) + "、手元 " + local);
                return;
            }
        }
        helper.assertTrue(order.all().size() == Block.BLOCK_STATE_REGISTRY.size(),
                "組み直しの並びの数が手元の状態の数と違う: " + order.all().size() + " / " + Block.BLOCK_STATE_REGISTRY.size());
        helper.succeed();
    }

    private static void expect(GameTestHelper helper, List<BlockState> byId, int id, BlockState expected) {
        helper.assertTrue(byId.get(id) == expected, "素の数の ID " + id + " が " + expected + " でない: " + byId.get(id));
    }
}
