package gomacraft.utility.selftest;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.chunk_save_pacing.ChunkSavePacing;
import gomacraft.utility.features.chunk_save_pacing.SavePacing;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 機能 {@code chunk_save_pacing} の自己検査(配る jar には入らない)。本物の {@code ChunkMap} の保存の判定を、
 * 「次に保存してよい時刻」を書き換えながら呼び、延ばす・延ばさないの両方を確かめる(時計は待たない)。
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChunkSavePacingGameTests {
    private ChunkSavePacingGameTests() {
    }

    /** 1 つのチャンクの保存の判定。 */
    private record Probe(ChunkMap map, ChunkHolder holder, LevelChunk chunk, Long2LongMap cooldowns, Method save) {
        static Probe of(ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
            ChunkMap map = level.getChunkSource().chunkMap;
            LevelChunk chunk = level.getChunkAt(pos);
            Method visible = ChunkMap.class.getDeclaredMethod("getVisibleChunkIfPresent", long.class);
            visible.setAccessible(true);
            Method save = ChunkMap.class.getDeclaredMethod("saveChunkIfNeeded", ChunkHolder.class);
            save.setAccessible(true);
            Field cooldowns = ChunkMap.class.getDeclaredField("chunkSaveCooldowns");
            cooldowns.setAccessible(true);
            ChunkHolder holder = (ChunkHolder) visible.invoke(map, chunk.getPos().toLong());
            return new Probe(map, holder, chunk, (Long2LongMap) cooldowns.get(map), save);
        }

        /** バニラの 10 秒が、この分だけ前に過ぎていることにする。 */
        void readySince(long millis) {
            cooldowns.put(chunk.getPos().toLong(), System.currentTimeMillis() - millis);
        }

        /** 中身だけ変わったチャンクとして、保存の判定を 1 回通す。 */
        boolean trySave(long readySince) throws ReflectiveOperationException {
            chunk.setUnsaved(true);
            readySince(readySince);
            return (boolean) save.invoke(map, holder);
        }
    }

    // 光の計算などで保存を待たされる tick があるので、全部が通る tick まで繰り返す
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void unattendedContentOnlySavesAreSpacedOut(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            try {
                check(helper);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void check(GameTestHelper helper) throws ReflectiveOperationException {
        helper.assertTrue(Features.registry().isOn(ChunkSavePacing.ID),
                "chunk_save_pacing は on のはず: " + Features.registry().status(ChunkSavePacing.ID));
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        helper.assertTrue(server.getPlayerCount() == 0, "誰も居ないはず");
        BlockPos pos = helper.absolutePos(new BlockPos(0, 1, 0));
        Probe probe = Probe.of(level, pos);
        long past = 1_000L;
        long longPast = SavePacing.EXTRA_MILLIS + past;

        helper.assertTrue(probe.trySave(longPast), "300 秒を過ぎたら保存する");
        helper.assertTrue(!probe.trySave(past), "中身だけなら、10 秒を過ぎても保存しない");
        helper.assertTrue(probe.chunk().isUnsaved(), "保存していないチャンクの印は残る");

        BlockState before = level.getBlockState(pos);
        level.setBlock(pos, before.is(Blocks.STONE) ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
        boolean savedAfterBlock = probe.trySave(past);
        level.setBlock(pos, before, 2);
        helper.assertTrue(savedAfterBlock, "ブロックが変わったら、10 秒で保存する");
        helper.assertTrue(probe.trySave(past), "戻した分も、ブロックの変化");
        helper.assertTrue(!probe.trySave(past), "保存したら印は消え、また延ばす");

        // 自動の保存(forced でない)は間隔に従い、コマンドの保存と flush は従わない
        server.saveEverything(true, false, false);
        helper.assertTrue(probe.chunk().isUnsaved(), "自動の保存は、延ばした間隔に従う");
        probe.readySince(past);
        server.saveEverything(true, false, true);
        helper.assertTrue(!probe.chunk().isUnsaved(), "save-all は、延ばしたチャンクも保存する");
        helper.assertTrue(!probe.trySave(past), "save-all の後は、また延ばす");
        server.saveEverything(true, true, true);
        helper.assertTrue(!probe.chunk().isUnsaved(), "save-all flush は、間隔を見ない");

        // 遊んでいる間に機能を切ったら、その場でバニラの 10 秒に戻る
        helper.assertTrue(Features.registry().setActive(ChunkSavePacing.ID, false), "機能を切れるはず");
        boolean savedWhileOff = probe.trySave(past);
        Features.registry().setActive(ChunkSavePacing.ID, true);
        helper.assertTrue(savedWhileOff, "機能を切ったら、10 秒で保存する");
    }
}
