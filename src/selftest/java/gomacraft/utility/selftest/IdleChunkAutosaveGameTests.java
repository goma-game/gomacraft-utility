package gomacraft.utility.selftest;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.idle_chunk_autosave.IdleChunkAutosave;
import gomacraft.utility.features.idle_chunk_autosave.IdleSaveHooks;
import gomacraft.utility.features.idle_chunk_autosave.OwedChunks;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 機能 {@code idle_chunk_autosave} の自己検査(配る jar には入らない)。本物の {@code ChunkMap} の tick ごとの保存と、
 * サーバの保存を呼び、見送る・見送らないの両方を確かめる(時計は待たず、「次に保存してよい時刻」を過去にする)。
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class IdleChunkAutosaveGameTests {
    private IdleChunkAutosaveGameTests() {
    }

    private record Probe(ChunkMap map, LevelChunk chunk, Long2LongMap cooldowns, Method tickSaves) {
        static Probe of(ServerLevel level, BlockPos pos) throws ReflectiveOperationException {
            ChunkMap map = level.getChunkSource().chunkMap;
            Method tickSaves = ChunkMap.class.getDeclaredMethod("processUnloads", BooleanSupplier.class);
            tickSaves.setAccessible(true);
            Field cooldowns = ChunkMap.class.getDeclaredField("chunkSaveCooldowns");
            cooldowns.setAccessible(true);
            return new Probe(map, level.getChunkAt(pos), (Long2LongMap) cooldowns.get(map), tickSaves);
        }

        /** 保存を待っていて、バニラの 10 秒は過ぎていることにする。 */
        void dirty() {
            chunk.setUnsaved(true);
            cooldowns.put(chunk.getPos().toLong(), System.currentTimeMillis() - 1_000L);
        }

        /** tick ごとの保存を回し、このチャンクが書かれたか(1 回に書ける数に上限があるので、何回か回す)。 */
        boolean savedByTicks() throws ReflectiveOperationException {
            for (int i = 0; i < 20 && chunk.isUnsaved(); i++) {
                tickSaves.invoke(map, (BooleanSupplier) () -> true);
            }
            return !chunk.isUnsaved();
        }
    }

    // 光の計算などで保存を待たされる tick があるので、全部が通る tick まで繰り返す
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void idleTicksLeaveChunksToTheAutosave(GameTestHelper helper) {
        helper.succeedWhen(() -> {
            try {
                check(helper);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static void check(GameTestHelper helper) throws ReflectiveOperationException {
        helper.assertTrue(Features.registry().isOn(IdleChunkAutosave.ID),
                "idle_chunk_autosave は on のはず: " + Features.registry().status(IdleChunkAutosave.ID));
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        helper.assertTrue(IdleSaveHooks.idle(server), "誰も居ないまま tick が 1 回終われば、見送る状態になる");
        BlockPos pos = helper.absolutePos(new BlockPos(0, 1, 0));
        Probe probe = Probe.of(level, pos);

        // 最後の人が抜けたときに待っていたチャンクは、1 回だけ書く
        probe.dirty();
        ((OwedChunks) probe.map()).gomacraftUtility$markOwed();
        helper.assertTrue(probe.savedByTicks(), "控えたチャンクは、tick ごとの保存で書く");
        probe.dirty();
        helper.assertTrue(!probe.savedByTicks(), "書いた後は見送る");

        // ブロックの変化も見送る
        BlockState before = level.getBlockState(pos);
        level.setBlock(pos, before.is(Blocks.STONE) ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
        probe.dirty();
        boolean savedAfterBlock = probe.savedByTicks();
        level.setBlock(pos, before, 2);
        helper.assertTrue(!savedAfterBlock, "ブロックが変わっても見送る");

        // tick ごとでない保存は、バニラのまま
        probe.dirty();
        server.saveEverything(true, false, false);
        helper.assertTrue(!probe.chunk().isUnsaved(), "自動の保存は書く");
        helper.assertTrue(IdleSaveHooks.lastSave() == server.getTickCount(), "ワールドの保存が走った tick を覚える");
        probe.dirty();
        server.saveEverything(true, false, true);
        helper.assertTrue(!probe.chunk().isUnsaved(), "save-all は書く");
        probe.chunk().setUnsaved(true);
        server.saveEverything(true, true, true);
        helper.assertTrue(!probe.chunk().isUnsaved(), "save-all flush は書く");

        // 遊んでいる間に機能を切ったら、その場でバニラに戻る。動かし直しても、控えを取り直すまでは見送らない
        helper.assertTrue(Features.registry().setActive(IdleChunkAutosave.ID, false), "機能を切れるはず");
        probe.dirty();
        boolean savedWhileOff = probe.savedByTicks();
        Features.registry().setActive(IdleChunkAutosave.ID, true);
        helper.assertTrue(savedWhileOff, "機能を切ったら、tick ごとの保存で書く");
        helper.assertTrue(!IdleSaveHooks.idle(server), "動かし直した直後は、まだ見送らない");
    }
}
