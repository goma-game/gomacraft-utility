package gomacraft.utility.mixin.vanilla_server_join;

import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 切断のとき、ブロックの状態の通し番号を手元の並びへ戻す(#161。中身は {@link VanillaBlockStateIds})。この後に入る
 * シングルプレイ・NeoForge のサーバは、手元の並びで話す。
 *
 * <p>終わり(TAIL)で戻す: 元の処理がワールドを外し、NeoForge が登録を手元の固定の対応へ戻した後。ほかの形の
 * {@code disconnect} はこの形へ渡る。⚠ {@code Features.guard} を通さず、機能の有効でも分けない: 組み直しは接続の印で
 * 決めたので、戻しも組み直しの状態だけで決める(機能を切った・FAILED になった後に戻さないと、シングルプレイや次のサーバで
 * 通し番号がずれたまま読む)。戻しは投げない。
 */
@Mixin(Minecraft.class)
public abstract class MinecraftStateIdsMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$state_ids_restore_disconnect", min = 1)
    @Inject(method = "disconnect(Lnet/minecraft/client/gui/screens/Screen;Z)V", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$restoreStateIds(Screen nextScreen, boolean keepResourcePacks, CallbackInfo ci) {
        VanillaBlockStateIds.restore();
    }
}
