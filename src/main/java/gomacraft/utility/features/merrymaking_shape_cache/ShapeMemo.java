package gomacraft.utility.features.merrymaking_shape_cache;

import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;

/** {@code combineShapes} の答えの表(1 つだけ。理由は {@link MerrymakingShapeCache})。 */
public final class ShapeMemo {
    /**
     * 覚える数の上限。組み立ての間に覚える価値のある並び(表ごとに 4 通り)より十分に大きく、組み立ての途中で
     * 当たらない並び(電飾のブロックの形)が来ても、表が際限なく育たないようにする。
     */
    static final int LIMIT = 8192;

    private static final JoinMemo<VoxelShape> MEMO = new JoinMemo<>(LIMIT);

    private ShapeMemo() {
    }

    public static JoinMemo<VoxelShape> memo() {
        return MEMO;
    }

    static void closeOnLoadComplete(IEventBus modBus) {
        // 止めていても必ず捨てるため guard の外に置く(guard で包むと、止めている間は捨てない)
        modBus.addListener(FMLLoadCompleteEvent.class, event -> MEMO.close());
    }
}
