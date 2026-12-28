package gomacraft.utility.mixin.chunk_save_pacing;

import gomacraft.utility.features.chunk_save_pacing.ChunkSavePacing;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 頼まれた保存({@code forced} = {@code save-all} のコマンドなど)の間は、間隔を延ばさない。
 *
 * <p>なぜ: flush を付けない {@code save-all} も {@code saveChunkIfNeeded} を通り、間隔を見る。サーバを止め置く前や
 * 控えを取る前にこれを打つ道具があるので、延ばしたままだと、最大 300 秒前の中身がディスクに残る。
 *
 * <p>途中で例外が出て終わりの側を通らなくても、残るのは「延ばさない」側で、次の保存の頭で直る。
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
    @Group(name = "gomacraft_utility$chunk_save_pacing$save_everything_head", min = 1)
    @Inject(method = "saveEverything", at = @At("HEAD"), require = 0)
    private void gomacraftUtility$beforeSaveEverything(boolean suppressLog, boolean flush, boolean forced,
            CallbackInfoReturnable<Boolean> cir) {
        ChunkSavePacing.forced(forced);
    }

    @Group(name = "gomacraft_utility$chunk_save_pacing$save_everything_return", min = 1)
    @Inject(method = "saveEverything", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$afterSaveEverything(boolean suppressLog, boolean flush, boolean forced,
            CallbackInfoReturnable<Boolean> cir) {
        ChunkSavePacing.forced(false);
    }
}
