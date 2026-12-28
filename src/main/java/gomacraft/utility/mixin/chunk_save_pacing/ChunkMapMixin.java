package gomacraft.utility.mixin.chunk_save_pacing;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.features.chunk_save_pacing.ChunkSaveHooks;
import gomacraft.utility.features.chunk_save_pacing.ChunkSavePacing;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** チャンクごとの「次に保存してよい時刻」の読みに、延ばす分を足す(理由は {@link ChunkSavePacing})。 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {
    @Group(name = "gomacraft_utility$chunk_save_pacing$ready_at", min = 1)
    @ModifyExpressionValue(
            method = "saveChunkIfNeeded",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2LongMap;getOrDefault(JJ)J"),
            require = 0)
    private long gomacraftUtility$readyAt(long stored, ChunkHolder holder) {
        return ChunkSaveHooks.readyAt(stored, holder.getLatestChunk());
    }

    /** 時刻を覚える所は、保存したときだけ通る。 */
    @Group(name = "gomacraft_utility$chunk_save_pacing$saved", min = 1)
    @Inject(
            method = "saveChunkIfNeeded",
            at = @At(value = "INVOKE", target = "Lit/unimi/dsi/fastutil/longs/Long2LongMap;put(JJ)J"),
            require = 0)
    private void gomacraftUtility$saved(ChunkHolder holder, CallbackInfoReturnable<Boolean> cir) {
        ChunkSaveHooks.saved(holder.getLatestChunk());
    }
}
