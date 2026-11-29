package gomacraft.utility.mixin.emi_rs_quick_craft;

import com.refinedmods.refinedstorage.common.util.ClientPlatformUtil;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.client.RsQuickCraft;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Refined Storage の自動クラフトの依頼の返事を、Refined Storage の画面へ渡す前に見る(#89)。この Mod が画面を飛ばして
 * 頼んだ依頼が始められなかったときに、自動クラフトの画面を開くため。⚠ 見るだけ(Refined Storage の処理は変えない)。
 */
@Mixin(ClientPlatformUtil.class)
public abstract class ClientPlatformUtilMixin {
    @Group(name = "gomacraft_utility$emi_rs_quick_craft$autocrafting_response", min = 1)
    @Inject(method = "autocraftingResponseReceived", at = @At("HEAD"), require = 0)
    private static void gomacraftUtility$onAutocraftingResponse(UUID id, boolean success, CallbackInfo ci) {
        Features.guard(EmiRsFeatures.QUICK_CRAFT, () -> RsQuickCraft.onResponse(id, success));
    }
}
