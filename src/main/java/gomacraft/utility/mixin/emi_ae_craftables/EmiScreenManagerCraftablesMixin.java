package gomacraft.utility.mixin.emi_ae_craftables;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.client.NetworkCraftables;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * EMI が「作れるもの」のために作る手持ちを、AE2 のクラフト端末を開いている間と、今つながるワイヤレスの端末を持っている
 * 間だけ、ネットワークの在庫を足したものに差し替える(理由と間引きは {@link NetworkCraftables})。
 *
 * <p>当てるのは {@code updateCraftables} の中の {@code EmiPlayerInventory.of} の呼び出しだけ(ほかの呼び手 ——
 * レシピの画面の詰めるボタンなど —— は元のまま)。⚠ 元の処理({@code original.call})を guard の中に入れない。
 */
@Mixin(EmiScreenManager.class)
public abstract class EmiScreenManagerCraftablesMixin {
    @Group(name = "gomacraft_utility$emi_ae_craftables$inventory", min = 1)
    @WrapOperation(method = "updateCraftables",
            at = @At(value = "INVOKE",
                    target = "Ldev/emi/emi/api/recipe/EmiPlayerInventory;of(Lnet/minecraft/world/entity/player/Player;)Ldev/emi/emi/api/recipe/EmiPlayerInventory;"),
            require = 0)
    private static EmiPlayerInventory gomacraftUtility$networkInventory(Player player,
            Operation<EmiPlayerInventory> original) {
        EmiPlayerInventory base = original.call(player);
        if (!Features.registry().isOn(EmiAeFeatures.CRAFTABLES)) {
            return base;
        }
        return Features.guard(EmiAeFeatures.CRAFTABLES, () -> NetworkCraftables.inventory(base), base);
    }
}
