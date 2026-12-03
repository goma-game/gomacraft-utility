package gomacraft.utility.mixin.vanilla_server_join_read_guard;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinPayloadFailures;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバから来た custom payload を読めなかったとき、切断せずにその 1 通を捨てる(#169。範囲と理由は
 * {@code VanillaJoinPayloadFailures})。
 *
 * <p>当てるのは {@code CustomPacketPayload#codec} が作る codec(NeoForge の手直しで向きと段を持つ無名のクラス)の
 * {@code decode} で、口の名前を読んだ後にその口の codec で中身を読む呼び出し。読み手が投げたときだけ、サーバから来た
 * 向き({@code val$packetFlow})で、buffer が遊びの段の NeoForge でない接続のものなら、残りを読み飛ばして捨てた payload を
 * 返す。ほかは同じ例外をそのまま投げ直す(vanilla が口の名前を添えて包み、切断する)。
 *
 * <p>⚠ 無名のクラスの名前と、捕まえた変数の field の名前は NeoForge の版で変わりうる。当て損ねてもこの機能だけが
 * FAILED になる(機能を分けた理由)。元の処理({@code original.call})は guard の外で呼び、例外は上の条件のときだけ受ける。
 */
@Mixin(targets = "net.minecraft.network.protocol.common.custom.CustomPacketPayload$1")
public abstract class CustomPayloadCodecReadGuardMixin {
    @Shadow
    @Final
    PacketFlow val$packetFlow;

    @Group(name = "gomacraft_utility$vanilla_server_join_read_guard$discard_failed_decode", min = 1)
    @WrapOperation(method = "decode(Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/codec/StreamCodec;decode(Ljava/lang/Object;)Ljava/lang/Object;"),
            require = 0)
    private Object gomacraftUtility$discardFailedPayload(StreamCodec<Object, Object> codec, Object buffer,
            Operation<Object> original, @Local ResourceLocation id) {
        try {
            return original.call(codec, buffer);
        } catch (RuntimeException e) {
            if (buffer instanceof FriendlyByteBuf buf
                    && VanillaJoinPayloadFailures.toleratesFailedDecode(val$packetFlow, buf)) {
                return VanillaJoinPayloadFailures.discardFailedDecode(buf, id, e);
            }
            throw e;
        }
    }
}
