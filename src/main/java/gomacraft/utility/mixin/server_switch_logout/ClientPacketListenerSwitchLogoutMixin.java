package gomacraft.utility.mixin.server_switch_logout;

import gomacraft.utility.Features;
import gomacraft.utility.features.server_switch_logout.ServerSwitchLogout;
import gomacraft.utility.features.server_switch_logout.client.SwitchLogout;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * プロキシの中でサーバを移るとき、ワールドを外す前にログアウトの event を出す(理由は {@code ServerSwitchLogout})。
 *
 * <p>当てるのは {@code handleConfigurationStart} の中の {@code Minecraft#clearClientLevel} の呼び出しの前。元の処理は
 * netty の thread で入ると main の thread へ送り直して抜ける(この呼び出しまで来ない)ので、ここは main の thread だけが
 * 通る。普通の切断({@code Minecraft#disconnect})も、ワールドを外す前にログアウトの event を出す。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerSwitchLogoutMixin {
    @Group(name = "gomacraft_utility$server_switch_logout$fire_logout", min = 1)
    @Inject(method = "handleConfigurationStart(Lnet/minecraft/network/protocol/game/ClientboundStartConfigurationPacket;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Minecraft;clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V"),
            require = 0)
    private void gomacraftUtility$fireLogout(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        Features.guard(ServerSwitchLogout.ID, SwitchLogout::fire);
    }
}
