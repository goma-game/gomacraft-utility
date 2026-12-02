package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join.VanillaServerJoin;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinOutbound;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバとの接続で、相手の知らない物を送らずに捨てる(理由は {@code VanillaServerJoin}、決め方は
 * {@code VanillaJoinOutbound})。
 *
 * <p>⚠ 元の処理({@code original.call})は guard の中に入れない(guard が例外を飲み、元の送信の例外まで隠す)。
 * 捨てるかの判定だけを guard で包み、判定が例外を投げたら(機能は FAILED になり)捨てずに元のとおり送る。
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ClientCommonPacketListenerVanillaJoinMixin {
    @Shadow
    @Final
    protected Connection connection;

    @Group(name = "gomacraft_utility$vanilla_server_join$outbound", min = 1)
    @WrapMethod(method = "send(Lnet/minecraft/network/protocol/Packet;)V", require = 0)
    private void gomacraftUtility$dropUnknownToServer(Packet<?> packet, Operation<Void> original) {
        if (Features.registry().isOn(VanillaServerJoin.ID)) {
            ClientCommonPacketListenerImpl self = (ClientCommonPacketListenerImpl) (Object) this;
            boolean drop = Features.guard(VanillaServerJoin.ID,
                    () -> VanillaJoinOutbound.shouldDrop(self, connection, packet), false);
            if (drop) {
                return;
            }
        }
        original.call(packet);
    }
}
