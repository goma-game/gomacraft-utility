package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join.ModRegistryFill;
import gomacraft.utility.features.vanilla_server_join.ModRegistryTags;
import gomacraft.utility.features.vanilla_server_join.VanillaServerJoin;
import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinOutbound;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 設定の段の終わり(受け取った登録をまとめて読む所)の間だけ、相手が NeoForge でない接続なら「手元の Mod の項目を足す」を
 * 立てる(理由は {@code VanillaServerJoin}、足し方は {@link ModRegistryFill}。足すのは
 * {@code RegistryDataCollectorRegistriesMixin})。
 *
 * <p>NeoForge でないかは、この段の接続の種類で決める(NeoForge のサーバは設定の段の始めに必ず問い合わせを送り、その時点で
 * 種類が NeoForge になる。プロキシの中でサーバを移るときも、設定の段ごとに作り直される)。シングルプレイ(内蔵サーバ)は見ない。
 * あわせて、NeoForge の断りを通した印({@code VanillaJoinOutbound#isMarked})の在る接続に限る(足すのは、送り先の絞りが
 * 掛かる接続だけ)。⚠ 相手の名乗り(brand)が設定の段の終わりより遅く届くプロキシでは、印がまだ無いので足さない。
 *
 * <p>⚠ 補いは、失敗しても入る処理を止めない: {@code Features.guard} を通さず(FAILED にすると、入る機能ごと止まる)、
 * 判定の例外は自分で受けて「足さない」に倒す。⚠ このメソッドは、受けた thread(netty)で一度入り、main の thread へ
 * 送り直されてからもう一度入る。印は thread ごとに立て、抜けるときに必ず下ろす。⚠ 元の処理({@code original.call})は
 * 印の外の判定に関わらせず、そのまま呼ぶ。
 *
 * <p>あわせて、NeoForge でない接続なら、main の thread で入ったときに、ブロックの状態の通し番号を素の並びで組み直す
 * ({@link VanillaBlockStateIds}、#161)。受け取った登録とタグを読む前(元の処理の前)に組み直す。組み直しは投げない。
 */
@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class ClientConfigurationRegistriesMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$registries_mark", min = 1)
    @WrapMethod(method = "handleConfigurationFinished(Lnet/minecraft/network/protocol/configuration/ClientboundFinishConfigurationPacket;)V",
            require = 0)
    private void gomacraftUtility$markRegistryFill(ClientboundFinishConfigurationPacket packet, Operation<Void> original) {
        ClientConfigurationPacketListenerImpl self = (ClientConfigurationPacketListenerImpl) (Object) this;
        if (Minecraft.getInstance().isSameThread() && stateIdsWanted(self)) {
            VanillaBlockStateIds.apply();
        }
        ModRegistryFill.setWanted(wanted(self));
        try {
            original.call(packet);
            // サーバがタグを 1 つも送らず、タグを当てる所を通らなかったときは、ここで付ける(付け済みなら何もしない。投げない)。
            // ⚠ この道では TagsUpdatedEvent を出さない(タグの更新そのものが無かった。タグを見るのは後の組み立てで、間に合う)
            ModRegistryTags.applyPending();
        } finally {
            ModRegistryFill.setWanted(false);
            ModRegistryTags.clearPending();
        }
    }

    private static boolean stateIdsWanted(ClientConfigurationPacketListenerImpl self) {
        try {
            return VanillaBlockStateIds.wanted(self);
        } catch (RuntimeException e) {
            // 判定できなければ組み直さない(手元の並びのまま入る)。理由はログに残す
            org.slf4j.LoggerFactory.getLogger(gomacraft.utility.GomacraftUtility.MOD_ID)
                    .error("gomacraft_utility: vanilla_server_join: 状態の通し番号を組み直すかを判定できなかった", e);
            return false;
        }
    }

    private static boolean wanted(ClientConfigurationPacketListenerImpl self) {
        try {
            // 足すのは、送り先の絞りが掛かる接続(NeoForge の断りを通して印を付けた接続)だけ。足した Mod の項目を持つ物は、
            // その絞りが相手へ送らない
            return Features.registry().isOn(VanillaServerJoin.ID) && self.getConnectionType().isOther()
                    && !self.getConnection().isMemoryConnection() && VanillaJoinOutbound.isMarked(self.getConnection());
        } catch (RuntimeException e) {
            ModRegistryFill.logGaveUp(e);
            return false;
        }
    }
}
