package gomacraft.utility.mixin.idle_chunk_autosave;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.features.idle_chunk_autosave.IdleChunkAutosave;
import gomacraft.utility.features.idle_chunk_autosave.IdleSaveHooks;
import gomacraft.utility.features.idle_chunk_autosave.OwedChunks;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/** tick ごとの保存だけを、誰も居ない間は見送る(理由は {@link IdleChunkAutosave})。 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin implements OwedChunks {
    @Shadow
    private volatile Long2ObjectLinkedOpenHashMap<ChunkHolder> visibleChunkMap;

    @Shadow
    @Final
    private ServerLevel level;

    @Unique
    private final LongOpenHashSet gomacraftUtility$owed = new LongOpenHashSet();

    @Override
    public void gomacraftUtility$markOwed() {
        gomacraftUtility$owed.clear();
        for (ChunkHolder holder : visibleChunkMap.values()) {
            ChunkAccess chunk = holder.getLatestChunk();
            if (chunk != null && chunk.isUnsaved()) {
                gomacraftUtility$owed.add(holder.getPos().toLong());
            }
        }
    }

    /** 見送ったチャンクは「保存しなかった」と答える(1 tick に書ける数を使わない)。印は残り、次の自動の保存が書く。 */
    @Group(name = "gomacraft_utility$idle_chunk_autosave$tick_save", min = 1)
    @WrapOperation(
            method = "processUnloads",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ChunkMap;saveChunkIfNeeded("
                            + "Lnet/minecraft/server/level/ChunkHolder;)Z"),
            require = 0)
    private boolean gomacraftUtility$leaveToAutosave(ChunkMap map, ChunkHolder holder, Operation<Boolean> original) {
        if (!IdleSaveHooks.idle(level.getServer())) {
            return original.call(map, holder);
        }
        long pos = holder.getPos().toLong();
        if (!gomacraftUtility$owed.contains(pos)) {
            return false;
        }
        boolean saved = original.call(map, holder);
        if (saved) {
            gomacraftUtility$owed.remove(pos);
        }
        return saved;
    }
}
