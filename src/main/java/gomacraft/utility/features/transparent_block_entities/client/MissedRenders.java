package gomacraft.utility.features.transparent_block_entities.client;

import com.brandon3055.brandonscore.client.render.BlockEntityRendererTransparent;
import com.mojang.blaze3d.vertex.PoseStack;
import gomacraft.utility.Features;
import gomacraft.utility.features.transparent_block_entities.TransparentBlockEntities;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** 1 回の描画の間に振り分けを通ったものと、もう描かれたものの控え(理由は {@link TransparentBlockEntities})。 */
public final class MissedRenders {
    /** Brandon's Core の、半透明の部分を 1 つ描く口。 */
    @FunctionalInterface
    public interface Draw {
        void draw(Camera camera, BlockEntityRendererTransparent<BlockEntity> renderer, BlockEntity block,
                float partialTick, PoseStack pose, MultiBufferSource buffers);
    }

    /** 並びを保つ(重なった半透明のものを、毎回同じ順に描く)。BlockEntity の equals は同一性。 */
    private static final Set<BlockEntity> SEEN = new LinkedHashSet<>();
    private static final Set<BlockEntity> DRAWN = Collections.newSetFromMap(new IdentityHashMap<>());

    private MissedRenders() {
    }

    public static void init() {
        Features.registry().onActiveChange(TransparentBlockEntities.ID, active -> clear());
    }

    public static void seen(BlockEntity block) {
        SEEN.add(block);
    }

    public static void drawn(BlockEntity block) {
        DRAWN.add(block);
    }

    /** Brandon's Core の段の終わりに呼ぶ。描かれなかったものを描き、控えを空にする。 */
    public static void drawRest(RenderLevelStageEvent event, Draw draw) {
        if (SEEN.isEmpty()) {
            DRAWN.clear();
            return;
        }
        List<BlockEntity> rest = SEEN.stream().filter(block -> !DRAWN.contains(block)).toList();
        clear();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (rest.isEmpty() || level == null) {
            return;
        }
        var dispatcher = minecraft.getBlockEntityRenderDispatcher();
        MultiBufferSource buffers = minecraft.renderBuffers().bufferSource();
        float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        for (BlockEntity block : rest) {
            BlockPos pos = block.getBlockPos();
            // 画面の中の見本(置いていないブロック)・消えたもの・前のディメンションのものは、ワールドのその場所に居ない
            if (level.getBlockEntity(pos) != block
                    || !(dispatcher.getRenderer(block) instanceof BlockEntityRendererTransparent<?> renderer)
                    || !ClientHooks.isBlockEntityRendererVisible(dispatcher, block, event.getFrustum())) {
                continue;
            }
            pose.pushPose();
            try {
                pose.translate(pos.getX() - eye.x, pos.getY() - eye.y, pos.getZ() - eye.z);
                draw.draw(event.getCamera(), cast(renderer), block, partialTick, pose, buffers);
            } finally {
                pose.popPose();
            }
        }
        clear();
    }

    /** 描き手は、そのブロックの種類に登録されたもの。型は合っている。 */
    @SuppressWarnings("unchecked")
    private static BlockEntityRendererTransparent<BlockEntity> cast(BlockEntityRendererTransparent<?> renderer) {
        return (BlockEntityRendererTransparent<BlockEntity>) renderer;
    }

    private static void clear() {
        SEEN.clear();
        DRAWN.clear();
    }
}
