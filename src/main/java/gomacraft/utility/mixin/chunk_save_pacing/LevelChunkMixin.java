package gomacraft.utility.mixin.chunk_save_pacing;

import gomacraft.utility.features.chunk_save_pacing.BlockChangeMark;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ブロックが変わったら印を付ける。{@code setBlockState} は、変わらなかったとき(同じ状態を置いたとき)は null を返す。
 *
 * <p>変わったのに null を返す道が 1 つある: 前のブロックの後始末が、同じ場所を別のブロックに替えたとき。その替えも
 * {@code setBlockState} を通るので、そちらで印が付く。
 */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin implements BlockChangeMark {
    @Unique
    private boolean gomacraftUtility$changed;

    @Override
    public boolean gomacraftUtility$blockChanged() {
        return gomacraftUtility$changed;
    }

    @Override
    public void gomacraftUtility$setBlockChanged(boolean value) {
        gomacraftUtility$changed = value;
    }

    @Group(name = "gomacraft_utility$chunk_save_pacing$block_changed", min = 1)
    @Inject(method = "setBlockState", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$markBlockChanged(BlockPos pos, BlockState state, boolean isMoving,
            CallbackInfoReturnable<BlockState> cir) {
        if (cir.getReturnValue() != null) {
            gomacraftUtility$changed = true;
        }
    }
}
