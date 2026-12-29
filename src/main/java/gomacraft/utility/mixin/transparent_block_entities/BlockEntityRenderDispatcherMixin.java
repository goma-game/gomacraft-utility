package gomacraft.utility.mixin.transparent_block_entities;

import com.brandon3055.brandonscore.client.render.BlockEntityRendererTransparent;
import com.mojang.blaze3d.vertex.PoseStack;
import gomacraft.utility.Features;
import gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities;
import gomacraft.utility.features.transparent_block_entities.client.MissedRenders;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** ブロックの描画の振り分けで、半透明の部分を持つものを控える(理由は {@link TransparentBlockEntities})。 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherMixin {
    @Group(name = "gomacraft_utility$transparent_block_entities$passed", min = 1)
    @Inject(method = "setupAndRender", at = @At("HEAD"), require = 0)
    private static void gomacraftUtility$passed(BlockEntityRenderer<?> renderer, BlockEntity block, float partialTick,
            PoseStack pose, MultiBufferSource buffers, CallbackInfo ci) {
        // どのブロックでも通るので、型だけを先に見る
        if (renderer instanceof BlockEntityRendererTransparent<?> transparent) {
            Features.guard(TransparentBlockEntities.ID, () -> MissedRenders.passed(block, transparent));
        }
    }
}
