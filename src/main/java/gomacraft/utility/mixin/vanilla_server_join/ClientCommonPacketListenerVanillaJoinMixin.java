package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinOutbound;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge の断りを通した接続で、相手の知らない物を送らない(理由は {@code VanillaServerJoin}、決め方は
 * {@code VanillaJoinOutbound})。
 *
 * <p>⚠ 機能の有効({@code isOn})ではなく、接続の印で動く。断りを通して入った後に機能を切った・FAILED になったときも、
 * その接続が切れるまでは絞り続ける(止めると、Mod の通信が NeoForge の例外で呼び手ごと落ちる)。だから
 * {@code Features.guard} を通さない(FAILED で止まるため)。絞りは自分で例外を受け、投げない。
 *
 * <p>⚠ 元の処理({@code original.call})は絞りの外で呼ぶ(元の送信の例外を隠さない)。
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerVanillaJoinMixin {
    @Shadow
    @Final
    protected Connection connection;

    @Group(name = "gomacraft_utility$vanilla_server_join$outbound", min = 1)
    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;)V", require = 0)
    private void gomacraftUtility$filterUnknownToServer(Packet<?> packet, Operation<Void> original) {
        if (!VanillaJoinOutbound.isMarked(connection)) {
            original.call(packet);
            return;
        }
        Packet<?> out = VanillaJoinOutbound.filter((ClientCommonPacketListenerImpl) (Object) this, connection, packet);
        if (out != null) {
            original.call(out);
        }
    }
}
