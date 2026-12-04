package gomacraft.utility.mixin.server_switch_channels;

import gomacraft.utility.Features;
import gomacraft.utility.features.server_switch_channels.ServerSwitchChannels;
import gomacraft.utility.features.server_switch_channels.client.SwitchChannels;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * プロキシの中でサーバを移るとき、新しいサーバの通信を読み始める前に、前のサーバが名乗った口の記録を消す(理由は
 * {@code ServerSwitchChannels})。
 *
 * <p>当てるのは {@code handleConfigurationStart} の中の {@code Connection#setupInboundProtocol} の呼び出しの前。
 * 移る知らせ({@code ClientboundStartConfigurationPacket})は通信の段の終わりの印で、netty の thread はこの呼び出しで
 * 新しい段が組まれるまで次の通信を読まない。だから、ここで消せば新しいサーバの名乗りを消すことは無い。元の処理は netty の
 * thread で入ると main の thread へ送り直して抜けるので、ここは main の thread だけが通る。
 *
 * <p>同じメソッドのログアウトの event({@code server_switch_logout}、{@code clearClientLevel} の前)より後に動く
 * (ログアウトの event の中の Mod は、まだ前のサーバの記録を見る —— 普通の切断と同じ)。
 */
@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerSwitchChannelsMixin {
    @Group(name = "gomacraft_utility$server_switch_channels$clear_channels", min = 1)
    @Inject(method = "handleConfigurationStart(Lnet/minecraft/network/protocol/game/ClientboundStartConfigurationPacket;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/network/Connection;setupInboundProtocol(Lnet/minecraft/network/ProtocolInfo;Lnet/minecraft/network/PacketListener;)V"),
            require = 0)
    private void gomacraftUtility$clearChannels(ClientboundStartConfigurationPacket packet, CallbackInfo ci) {
        ClientPacketListener self = (ClientPacketListener) (Object) this;
        Features.guard(ServerSwitchChannels.ID, () -> SwitchChannels.clear(self.getConnection()));
    }
}
