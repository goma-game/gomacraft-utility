package gomacraft.utility.features.transparent_block_entities.client;

import com.brandon3055.brandonscore.client.render.BlockEntityRendererTransparent;
import com.mojang.blaze3d.vertex.PoseStack;
import gomacraft.utility.Features;
import gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * 1 回の描画の間に振り分けを通り、まだ半透明の部分が描かれていないものの控え(理由は {@link TransparentBlockEntities})。
 *
 * <p>遠すぎるものは、振り分けがここへ来る前に落としている。
 */
public final class MissedRenders {
    /** 並びを保つ(重なった半透明のものを、毎回同じ順に描く)。BlockEntity の equals は同一性。 */
    private static final Map<BlockEntity, BlockEntityRendererTransparent<BlockEntity>> WAITING = new LinkedHashMap<>();

    private MissedRenders() {
    }

    public static void init() {
        Features.registry().onActiveChange(TransparentBlockEntities.ID, active -> WAITING.clear());
    }

    /** 描き手は、そのブロックの種類に登録されたものなので、型は合っている。 */
    @SuppressWarnings("unchecked")
    public static void passed(BlockEntity block, BlockEntityRendererTransparent<?> renderer) {
        WAITING.put(block, (BlockEntityRendererTransparent<BlockEntity>) renderer);
    }

    /** Brandon's Core が自分で描いた。 */
    public static void drawn(BlockEntity block) {
        WAITING.remove(block);
    }

    /**
     * Brandon's Core の段の終わりに、残ったものを描く。
     *
     * <p>描き手の例外はここで受けずに投げる(呼ぶ側の guard がこの機能を止める)。Brandon's Core の口を通すと、中で受けて
     * 毎フレーム書き出し続ける。
     */
    public static void drawRest(RenderLevelStageEvent event) {
        if (WAITING.isEmpty()) {
            return;
        }
        var rest = new LinkedHashMap<>(WAITING);
        WAITING.clear();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }
        var buffers = minecraft.renderBuffers().bufferSource();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        rest.forEach((block, renderer) -> {
            BlockPos pos = block.getBlockPos();
            // 画面の中の見本(置いていないブロック)・消えたもの・前のディメンションのものは、ワールドのその場所に居ない。
            // 影の描画だけを通ったものは、画面の外に居る
            if (level.getBlockEntity(pos) == block
                    && event.getFrustum().isVisible(renderer.getRenderBoundingBox(block))) {
                renderer.renderTransparent(block, partialTick, at(event.getPoseStack(), pos, eye), buffers,
                        LevelRenderer.getLightColor(level, pos), OverlayTexture.NO_OVERLAY);
            }
        });
    }

    /** そのブロックの角を原点にした、別の PoseStack(描き手が途中で例外を出しても、元の積み重ねを崩さない)。 */
    private static PoseStack at(PoseStack base, BlockPos pos, Vec3 eye) {
        PoseStack own = new PoseStack();
        own.last().pose().set(base.last().pose());
        own.last().normal().set(base.last().normal());
        own.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
        return own;
    }
}
