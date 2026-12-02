package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join.VanillaServerJoin;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinOutbound;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.neoforged.neoforge.network.negotiation.NegotiationResult;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * NeoForge でないサーバへ入るときの 3 つの確かめ(要る通信の口・サーバへも送る拡張の enum・Mod の feature flag)を通す
 * (理由は {@code VanillaServerJoin})。
 *
 * <p>当てるのは {@code initializeOtherConnection} のクライアントの側の形だけ(同じ名前のサーバの側の形は、バニラの
 * クライアントを受けるときの確かめで、触らない —— descriptor で分ける)。このメソッドは、相手が NeoForge の問い合わせを
 * 送らずに設定の段を進めたときにだけ呼ばれる(NeoForge のサーバへの接続では呼ばれない)。
 *
 * <p>頭で、断りを通す接続に印を付ける({@code VanillaJoinOutbound#mark})。送る前の絞りは、この印で動く(機能を後で切っても、
 * その接続が切れるまで絞り続ける)。
 *
 * <p>⚠ 元の処理({@code original.call})は guard の中に入れない。機能が有効でない(切った・FAILED)ときは、元の答えを
 * そのまま返す(NeoForge のいつもの断り)。⚠ ログは判定に関わらせない(落ちても 1 行出して通す)。
 */
@Mixin(NetworkRegistry.class)
public abstract class NetworkRegistryVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$mark_connection", min = 1)
    @Inject(method = "initializeOtherConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)V",
            at = @At("HEAD"), require = 0)
    private static void gomacraftUtility$markConnection(ClientConfigurationPacketListener listener, CallbackInfo ci) {
        VanillaJoinOutbound.mark(listener.getConnection(), Features.registry().isOn(VanillaServerJoin.ID));
    }

    @Group(name = "gomacraft_utility$vanilla_server_join$required_payloads", min = 1)
    @WrapOperation(method = "initializeOtherConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/network/negotiation/NegotiationResult;success()Z"), require = 0)
    private static boolean gomacraftUtility$passRequiredPayloads(NegotiationResult result, Operation<Boolean> original) {
        boolean success = original.call(result);
        if (success || !Features.registry().isOn(VanillaServerJoin.ID)) {
            return success;
        }
        VanillaJoinOutbound.logBypass("要る通信の口", result.failureReasons());
        return true;
    }

    @Group(name = "gomacraft_utility$vanilla_server_join$extended_enums", min = 1)
    @WrapOperation(method = "initializeOtherConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/network/configuration/CheckExtensibleEnums;handleVanillaServerConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)Z"),
            require = 0)
    private static boolean gomacraftUtility$passExtendedEnums(ClientConfigurationPacketListener listener,
            Operation<Boolean> original) {
        // ⚠ 元の処理を呼ぶと、当たったときに切断まで済ませてしまうので、有効なときは呼ばない
        if (!Features.registry().isOn(VanillaServerJoin.ID)) {
            return original.call(listener);
        }
        VanillaJoinOutbound.logBypass("サーバへも送る拡張の enum の確かめ");
        return true;
    }

    @Group(name = "gomacraft_utility$vanilla_server_join$feature_flags", min = 1)
    @WrapOperation(method = "initializeOtherConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/neoforge/network/configuration/CheckFeatureFlags;handleVanillaServerConnection(Lnet/minecraft/network/protocol/configuration/ClientConfigurationPacketListener;)Z"),
            require = 0)
    private static boolean gomacraftUtility$passFeatureFlags(ClientConfigurationPacketListener listener,
            Operation<Boolean> original) {
        // ⚠ 上と同じ(元の処理は当たると切断する)。Mod の flag は、相手が名乗らないので切れたまま遊ぶ
        if (!Features.registry().isOn(VanillaServerJoin.ID)) {
            return original.call(listener);
        }
        VanillaJoinOutbound.logBypass("Mod の feature flag の確かめ");
        return true;
    }
}
