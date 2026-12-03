package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import net.minecraft.core.IdMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 状態の通し番号を素の並びで組み直している間、区画の状態の global palette の幅を、素の状態の数で決める(#161。数の決め方は
 * {@code VanillaBlockStateOrder#globalPaletteSize})。
 *
 * <p>なぜ要るか: 区画の状態が多い(256 種を超える)と、サーバは global palette で送り、その幅は
 * {@code Mth.ceillog2(登録の大きさ)} で決まる。組み直しても手元の通し番号の大きさは手元の全状態の数のままなので
 * (Mod の状態を末尾に残す)、素の数(サーバの幅)と幅がずれ、読み手はその区画の中身を読み捨てて空気に化ける。
 *
 * <p>当て先は {@code PalettedContainer.Strategy.SECTION_STATES}(無名の子のクラスの 1 つ目。2 つ目は biome)。biome は、
 * NeoForge でない接続ではサーバの送った biome だけで登録を作る(Mod の biome を足さない)ので、幅はサーバと合う。
 *
 * <p>⚠ {@code Features.guard} を通さず、機能の有効でも分けない: 組み直しは接続の印で決めたので、幅も組み直しの状態だけで
 * 決める(機能を切った・FAILED になった後も、組み直している間は素の幅でないと地形を読み捨てる)。数を返すだけで投げない。
 */
@Mixin(targets = "net.minecraft.world.level.chunk.PalettedContainer$Strategy$1")
public abstract class PalettedContainerStatesVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$state_palette_bits", min = 1)
    @WrapOperation(method = "getConfiguration(Lnet/minecraft/core/IdMap;I)Lnet/minecraft/world/level/chunk/PalettedContainer$Configuration;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/IdMap;size()I"), require = 0)
    private int gomacraftUtility$vanillaGlobalSize(IdMap<?> map, Operation<Integer> original) {
        return VanillaBlockStateIds.globalPaletteSize(map, original.call(map));
    }
}
