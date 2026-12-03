package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinPayloadFailures;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバから来た custom payload を読めなかったとき、切断せずにその 1 通を捨てる(#169。範囲と理由は
 * {@code VanillaJoinPayloadFailures})。
 *
 * <p>当てるのは {@code CustomPacketPayload#codec} が作る codec(無名のクラス)の {@code decode} で、口の名前を読んだ後に
 * その口の codec で中身を読む呼び出し。読み手が投げたときだけ、buffer が遊びの段の NeoForge でない接続のもの
 * ({@code RegistryFriendlyByteBuf} の接続の種類)なら、残りを読み飛ばして捨てた payload を返す。ほかは同じ例外を
 * そのまま投げ直す(vanilla が口の名前を添えて包み、切断する)。
 *
 * <p>⚠ 機能の有効({@code isOn})と {@code Features.guard} では分けない(送る側の絞りと同じ理由)。元の処理
 * ({@code original.call})は guard の外で呼び、例外は上の条件のときだけ受ける。
 */
@Mixin(targets = "net.minecraft.network.protocol.common.custom.CustomPacketPayload$1")
public abstract class CustomPayloadCodecVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$discard_failed_decode", min = 1)
    @WrapOperation(method = "decode(Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/codec/StreamCodec;decode(Ljava/lang/Object;)Ljava/lang/Object;"),
            require = 0)
    private Object gomacraftUtility$discardFailedPayload(StreamCodec<Object, Object> codec, Object buffer,
            Operation<Object> original, @Local ResourceLocation id) {
        try {
            return original.call(codec, buffer);
        } catch (RuntimeException e) {
            if (buffer instanceof FriendlyByteBuf buf && VanillaJoinPayloadFailures.toleratesFailedDecode(buf)) {
                return VanillaJoinPayloadFailures.discardFailedDecode(buf, id, e);
            }
            throw e;
        }
    }
}
