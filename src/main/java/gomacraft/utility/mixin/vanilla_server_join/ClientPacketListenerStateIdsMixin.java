package gomacraft.utility.mixin.vanilla_server_join;

import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 設定の段をやり直すとき(プロキシの中でサーバを移るとき)、ブロックの状態の通し番号を手元の並びへ戻す(#161。中身は
 * {@link VanillaBlockStateIds})。移った先が NeoForge でないサーバなら、その設定の段の終わりにもう一度組み直す。
 *
 * <p>終わり(TAIL)で戻す: 元の処理がワールドを外した後(チャンクを持つ物が無くなった後)。元の処理は netty の thread で
 * 入ると main の thread へ送り直して抜ける(例外で抜けるので TAIL に来ない)ため、ここは main の thread だけが通る。
 * ⚠ {@code Features.guard} を通さず、機能の有効でも分けない: 組み直しは接続の印で決めたので、戻しも組み直しの状態だけで
 * 決める(機能を切った・FAILED になった後に戻さないと、次のサーバで通し番号がずれたまま読む)。戻しは投げない。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerStateIdsMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$state_ids_restore_reconfig", min = 1)
    @Inject(method = "handleConfigurationStart(Lnet/minecraft/network/protocol/game/ClientboundStartConfigurationPacket;)V",
            at = @At("TAIL"), require = 0)
    private void gomacraftUtility$restoreStateIds(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        VanillaBlockStateIds.restore();
    }
}
