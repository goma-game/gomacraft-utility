package gomacraft.utility.mixin.merrymaking_shape_cache;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mamailes.merrymaking.util.MMHShapes;
import gomacraft.utility.Features;
import gomacraft.utility.features.merrymaking_shape_cache.JoinMemo;
import gomacraft.utility.features.merrymaking_shape_cache.MerrymakingShapeCache;
import gomacraft.utility.features.merrymaking_shape_cache.ShapeMemo;
import java.util.Collection;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * {@code MMHShapes.combineShapes} の答えを、部品の並び(同じ instance が同じ順)ごとに使い回す(理由は
 * {@link MerrymakingShapeCache})。答えを作るのはいつも元の処理。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない(guard が例外を飲み、Merrymaking の例外まで隠す)。
 * 機能が有効でないとき・表を閉じた後は、元の処理だけを呼ぶ。
 */
@Mixin(MMHShapes.class)
public abstract class MMHShapesCombineMixin {
    @Group(name = "gomacraft_utility$merrymaking_shape_cache$combine_shapes", min = 1)
    @WrapMethod(method = "combineShapes(Ljava/util/Collection;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            require = 0)
    private static VoxelShape gomacraftUtility$reuseCombined(Collection<VoxelShape> shapes,
            Operation<VoxelShape> original) {
        if (!Features.registry().isOn(MerrymakingShapeCache.ID)) {
            return original.call(shapes);
        }
        JoinMemo<VoxelShape> memo = ShapeMemo.memo();
        JoinMemo.Key key = Features.guard(MerrymakingShapeCache.ID, () -> memo.keyOf(shapes), null);
        if (key == null) {
            return original.call(shapes);
        }
        VoxelShape known = Features.guard(MerrymakingShapeCache.ID, () -> memo.get(key), null);
        if (known != null) {
            return known;
        }
        VoxelShape made = original.call(shapes);
        Features.guard(MerrymakingShapeCache.ID, () -> memo.put(key, made));
        return made;
    }
}
