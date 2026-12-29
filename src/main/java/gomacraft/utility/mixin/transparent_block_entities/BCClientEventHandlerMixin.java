package gomacraft.utility.mixin.transparent_block_entities;

import com.brandon3055.brandonscore.client.render.BlockEntityRendererTransparent;
import com.mojang.blaze3d.vertex.PoseStack;
import gomacraft.utility.Features;
import gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities;
import gomacraft.utility.features.transparent_block_entities.client.MissedRenders;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Brandon's Core の段の終わりに、描かれなかったものを同じ口で描かせる(理由は {@link TransparentBlockEntities})。 */
@Mixin(targets = "com.brandon3055.brandonscore.client.BCClientEventHandler")
public abstract class BCClientEventHandlerMixin {
    @Shadow
    public abstract <E extends BlockEntity> void renderTransparent(Camera camera,
            BlockEntityRendererTransparent<E> renderer, E block, float partialTick, PoseStack pose,
            MultiBufferSource buffers);

    @Group(name = "gomacraft_utility$transparent_block_entities$drawn", min = 1)
    @Inject(method = "renderTransparent", at = @At("HEAD"), require = 0)
    private void gomacraftUtility$drawn(Camera camera, BlockEntityRendererTransparent<?> renderer, BlockEntity block,
            float partialTick, PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        Features.guard(TransparentBlockEntities.ID, () -> MissedRenders.drawn(block));
    }

    @Group(name = "gomacraft_utility$transparent_block_entities$rest", min = 1)
    @Inject(method = "renderLevelStage", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$rest(RenderLevelStageEvent event, CallbackInfo ci) {
        // Brandon's Core が描くのと同じ段だけ
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            Features.guard(TransparentBlockEntities.ID, () -> MissedRenders.drawRest(event, this::renderTransparent));
        }
    }
}
