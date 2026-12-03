package gomacraft.utility.selftest;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.VanillaBlockStateOrder;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.core.IdMapper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.Mth;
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
 *   <li>合成の基準(性質を 1 つ欠かせる・手元に無い値を混ぜる)で、既定値への寄せ・末尾・重なりの無さ・名指し。</li>
 *   <li>組み直し → 戻しの後に、全部の数の ID が元の写しと一致すること(写しの欄で回す。本物の通し番号はこのサーバでは
 *       組み直さない)。</li>
 *   <li>組み直している間の global palette の幅が、素の状態の数で決まること。</li>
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

        addedPropertyAndMissingValue(helper, order);
        applyThenRestoreGivesTheLocalIds(helper, order);
        globalPaletteWidthFollowsTheVanillaCount(helper, order);
        helper.succeed();
    }

    /**
     * 合成の基準: 音符ブロックの性質を 1 つ欠かせる(Mod が足した性質に当たる)・水の大釜に手元に無い値を混ぜる(合わない所)。
     * 足された性質は既定値に寄せ、その分の状態は末尾へ置き、どの状態も 1 回ずつ並び、合わない所は名指しして重ねる。
     */
    private static void addedPropertyAndMissingValue(GameTestHelper helper, VanillaBlockStateOrder.Order real) {
        List<VanillaBlockStateOrder.Def> defs = new ArrayList<>();
        for (VanillaBlockStateOrder.Def def : VanillaBlockStateOrder.definitions()) {
            if (def.block().equals("note_block")) {
                int powered = def.names().indexOf("powered");
                List<String> names = new ArrayList<>(def.names());
                List<List<String>> values = new ArrayList<>(def.values());
                names.remove(powered);
                values.remove(powered);
                defs.add(new VanillaBlockStateOrder.Def(def.block(), names, values));
            } else if (def.block().equals("water_cauldron")) {
                defs.add(new VanillaBlockStateOrder.Def(def.block(), def.names(), List.of(List.of("1", "2", "9"))));
            } else {
                defs.add(def);
            }
        }
        VanillaBlockStateOrder.Order order = VanillaBlockStateOrder.build(defs, BuiltInRegistries.BLOCK);
        int noteStart = real.byVanillaId().indexOf(Blocks.NOTE_BLOCK.defaultBlockState()
                .setValue(NoteBlock.INSTRUMENT, NoteBlockInstrument.HARP).setValue(NoteBlock.NOTE, 0)
                .setValue(NoteBlock.POWERED, true));
        helper.assertTrue(order.byVanillaId().size() == real.byVanillaId().size() - 1150 + 575,
                "性質を欠いた基準の状態の数が違う: " + order.byVanillaId().size());
        for (int id = noteStart; id < noteStart + 575; id++) {
            BlockState state = order.byVanillaId().get(id);
            helper.assertTrue(state.is(Blocks.NOTE_BLOCK) && !state.getValue(NoteBlock.POWERED),
                    "欠いた性質が既定値に寄っていない: " + id + " " + state);
        }
        helper.assertTrue(order.mismatches().equals(List.of("water_cauldron[level=9](手元に値が無い)")),
                "合わない所の名指しが違う: " + order.mismatches());
        helper.assertTrue(order.aliased() == 1, "重なった数の ID の数が 1 でない: " + order.aliased());
        Set<BlockState> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.addAll(order.all());
        helper.assertTrue(seen.size() == Block.BLOCK_STATE_REGISTRY.size()
                        && order.all().size() == Block.BLOCK_STATE_REGISTRY.size() + order.aliased(),
                "組み直しの並びに、手元の状態が 1 回ずつ並んでいない: 異なり " + seen.size() + "、長さ " + order.all().size());
        int tail = order.all().indexOf(Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.POWERED, true));
        helper.assertTrue(tail >= order.byVanillaId().size(), "足された性質の状態が末尾に無い: " + tail);
    }

    /** 組み直し → 戻しの後に、全部の数の ID(両向き)が組み直す前の写しと一致する({@code fill} を写しの欄で回す)。 */
    private static void applyThenRestoreGivesTheLocalIds(GameTestHelper helper, VanillaBlockStateOrder.Order order) {
        int size = Block.BLOCK_STATE_REGISTRY.size();
        List<Object> byId = new ArrayList<>();
        Reference2IntMap<Object> toId = new Reference2IntOpenHashMap<>();
        toId.defaultReturnValue(-1);
        VanillaBlockStateOrder.fill(byId, toId, VanillaBlockStateOrder.localOrder(BuiltInRegistries.BLOCK));
        VanillaBlockStateOrder.fill(byId, toId, order.all());
        helper.assertTrue(byId.get(5946) == Blocks.ORANGE_STAINED_GLASS.defaultBlockState()
                        && toId.getInt(Blocks.ORANGE_STAINED_GLASS.defaultBlockState()) == 5946,
                "組み直した写しで、素の数の ID 5946 が引けない");
        int next = VanillaBlockStateOrder.fill(byId, toId, VanillaBlockStateOrder.localOrder(BuiltInRegistries.BLOCK));
        helper.assertTrue(next == size && byId.size() == size, "戻した写しの大きさが違う: " + next + " / " + size);
        for (int id = 0; id < size; id++) {
            BlockState local = Block.stateById(id);
            if (byId.get(id) != local || toId.getInt(local) != id) {
                helper.fail("戻した写しの数の ID " + id + " が手元と違う: " + byId.get(id) + " / " + local);
                return;
            }
        }
    }

    /** 組み直している間、区画の状態の global palette の幅は素の状態の数で決まる(素の 1.21.1 は 15 ビット)。 */
    private static void globalPaletteWidthFollowsTheVanillaCount(GameTestHelper helper, VanillaBlockStateOrder.Order order) {
        int vanilla = order.byVanillaId().size();
        int local = Block.BLOCK_STATE_REGISTRY.size();
        int during = VanillaBlockStateOrder.globalPaletteSize(Block.BLOCK_STATE_REGISTRY, local + 40000, vanilla);
        helper.assertTrue(during == vanilla && Mth.ceillog2(during) == 15,
                "組み直している間の幅が素の数で決まらない: " + during);
        helper.assertTrue(VanillaBlockStateOrder.globalPaletteSize(Block.BLOCK_STATE_REGISTRY, local, 0) == local,
                "組み直していない間に幅が変わる");
        helper.assertTrue(VanillaBlockStateOrder.globalPaletteSize(new IdMapper<BlockState>(), 7, vanilla) == 7,
                "状態の通し番号でない対応の幅が変わる");
    }

    private static void expect(GameTestHelper helper, List<BlockState> byId, int id, BlockState expected) {
        helper.assertTrue(byId.get(id) == expected, "素の数の ID " + id + " が " + expected + " でない: " + byId.get(id));
    }
}
