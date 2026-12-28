package gomacraft.utility.features.chunk_save_pacing;

import gomacraft.utility.Features;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** mixin から呼ぶ中身(機能の説明は {@link ChunkSavePacing}。分けた理由もそこ)。 */
public final class ChunkSaveHooks {
    /** 自己検査では、人が抜けた後の待ちを無くす(時計を待たずに確かめる)。 */
    private static final SavePacing PACING =
            new SavePacing(Boolean.getBoolean(Features.SELFTEST_PROPERTY) ? 0 : SavePacing.QUIET_MILLIS);

    private ChunkSaveHooks() {
    }

    /** 保存してよいかを決める所: 次に保存してよい時刻。 */
    public static long readyAt(long stored, ChunkAccess chunk) {
        return Features.guard(ChunkSavePacing.ID, () -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            BlockChangeMark mark = mark(chunk);
            if (server == null || mark == null) {
                return stored;
            }
            return PACING.readyAt(stored, mark.gomacraftUtility$blockChanged(), server.getPlayerCount(),
                    System.nanoTime() / 1_000_000L);
        }, stored);
    }

    /** 保存した所: 印を消す(機能を止めていても。止めている間の印を、動かし直した後に持ち越さない)。 */
    public static void saved(ChunkAccess chunk) {
        BlockChangeMark mark = mark(chunk);
        if (mark != null) {
            mark.gomacraftUtility$setBlockChanged(false);
        }
    }

    /** {@code saveEverything} の頭と終わり(機能を止めていても。途中で止めたときに印が残らないように)。 */
    public static void forced(boolean value) {
        PACING.forced(value);
    }

    /** 遊べるチャンクだけ(生成の途中のチャンクは null = バニラのまま)。 */
    private static BlockChangeMark mark(ChunkAccess chunk) {
        ChunkAccess real = chunk instanceof ImposterProtoChunk imposter ? imposter.getWrapped() : chunk;
        return real instanceof BlockChangeMark mark ? mark : null;
    }
}
