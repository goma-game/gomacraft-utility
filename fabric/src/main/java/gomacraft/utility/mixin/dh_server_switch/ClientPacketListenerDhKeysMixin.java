package gomacraft.utility.mixin.dh_server_switch;

import gomacraft.utility.Features;
import gomacraft.utility.features.dh_server_switch.DhServerSwitch;
import gomacraft.utility.features.dh_server_switch.client.BeforeNewLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * サーバに入った(プロキシの中で移ったときも通る)とき、新しい世界が見える直前に、Distant Horizons に前のサーバの名札を
 * 忘れさせる(理由は {@code DhLevelKeys})。
 *
 * <p>当てるのは {@code handleLogin} の中の {@code Minecraft#setLevel} の呼び出しの前。⚠ 移り始め(設定の段に戻った所)では
 * 早い: DH は名札の知らせを main の thread の後の順番で覚えるので、着いてすぐ移ると、忘れさせた後に入れ直された。ここなら
 * 同じ thread の中なので、間に何も入らない。
 *
 * <p>fabric 版: {@code setLevel} の引数だけが forge 版と違う(Minecraft の版の差)。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerDhKeysMixin {
    @Group(name = "gomacraft_utility$dh_server_switch$forget_keys", min = 1)
    @Inject(method = "handleLogin(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;setLevel(Lnet/minecraft/client/multiplayer/ClientLevel;)V"),
            require = 0)
    private void gomacraftUtility$forgetDhKeys(ClientboundLoginPacket packet, CallbackInfo ci) {
        Features.guard(DhServerSwitch.ID, BeforeNewLevel::run);
    }
}
