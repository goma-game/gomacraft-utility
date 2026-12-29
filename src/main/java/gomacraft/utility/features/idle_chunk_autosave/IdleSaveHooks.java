package gomacraft.utility.features.idle_chunk_autosave;

import gomacraft.utility.Features;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** event と mixin から呼ぶ中身(機能の説明は {@link IdleChunkAutosave})。サーバの糸からだけ呼ぶ。 */
public final class IdleSaveHooks {
    private static final IdleState STATE = new IdleState();

    private IdleSaveHooks() {
    }

    static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(IdleChunkAutosave.ID, () -> tick(event.getServer())));
        NeoForge.EVENT_BUS.addListener(LevelEvent.Save.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Features.guard(IdleChunkAutosave.ID, () -> STATE.saved(level.getServer().getTickCount()));
            }
        });
        Features.registry().onActiveChange(IdleChunkAutosave.ID, active -> STATE.reset());
    }

    private static void tick(MinecraftServer server) {
        STATE.tick(server.getPlayerCount(), savingOff(server), () -> {
            for (ServerLevel level : server.getAllLevels()) {
                ((OwedChunks) level.getChunkSource().chunkMap).gomacraftUtility$markOwed();
            }
        });
    }

    /** どれかの次元が、保存を止められているか({@code save-off})。 */
    private static boolean savingOff(MinecraftServer server) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.noSave()) {
                return true;
            }
        }
        return false;
    }

    /** 最後にワールドの保存が走った tick(自己検査が読む)。 */
    public static int lastSave() {
        return STATE.lastSave();
    }

    /**
     * mixin から: tick ごとの保存を見送ってよいか。読み込み中のチャンクの数だけ毎 tick 呼ばれるので、guard のための
     * 入れ物を作らず、{@code isOn} で分ける(中身は値の比べだけで、例外を投げない)。
     */
    public static boolean idle(MinecraftServer server) {
        return Features.registry().isOn(IdleChunkAutosave.ID)
                && STATE.idle(server.getPlayerCount(), server.getTickCount());
    }
}
