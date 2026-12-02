package gomacraft.utility.mixin.vanilla_server_registries;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_registries.ModRegistryFill;
import gomacraft.utility.features.vanilla_server_registries.VanillaServerRegistries;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 設定の段の終わり(受け取った登録をまとめて読む所)の間だけ、相手が NeoForge でない接続なら「手元の Mod の項目を足す」を
 * 立てる(理由は {@code VanillaServerRegistries}。足すのは {@code RegistryDataCollectorRegistriesMixin})。
 *
 * <p>NeoForge でないかは、この段の接続の種類で決める(NeoForge のサーバは設定の段の始めに必ず問い合わせを送り、その時点で
 * 種類が NeoForge になる。プロキシの中でサーバを移るときも、設定の段ごとに作り直される)。シングルプレイ(内蔵サーバ)は見ない。
 *
 * <p>⚠ このメソッドは、受けた thread(netty)で一度入り、main の thread へ送り直されてからもう一度入る。印は thread ごとに
 * 立て、抜けるときに必ず下ろす。⚠ 元の処理({@code original.call})は guard の外で呼ぶ。
 */
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ClientConfigurationRegistriesMixin {
    @Group(name = "gomacraft_utility$vanilla_server_registries$mark_finish", min = 1)
    @WrapMethod(method = "handleConfigurationFinished(Lnet/minecraft/network/protocol/configuration/ClientboundFinishConfigurationPacket;)V",
            require = 0)
    private void gomacraftUtility$markRegistryFill(ClientboundFinishConfigurationPacket packet, Operation<Void> original) {
        ClientConfigurationPacketListenerImpl self = (ClientConfigurationPacketListenerImpl) (Object) this;
        boolean wanted = Features.guard(VanillaServerRegistries.ID,
                () -> self.getConnectionType().isOther() && !self.getConnection().isMemoryConnection(), false);
        ModRegistryFill.setWanted(wanted);
        try {
            original.call(packet);
        } finally {
            ModRegistryFill.setWanted(false);
        }
    }
}
