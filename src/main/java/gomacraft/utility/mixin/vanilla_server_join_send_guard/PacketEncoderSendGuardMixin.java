package gomacraft.utility.mixin.vanilla_server_join_send_guard;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinPayloadFailures;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * NeoForge でないサーバへ送る custom payload を符号にできなかったとき、切断せずに捨てる(#169。範囲と理由は
 * {@code VanillaJoinPayloadFailures})。
 *
 * <p>vanilla の {@code PacketEncoder#encode} は、符号にできなかった packet について ERROR を出してから {@code isSkippable()}
 * を問い、真なら {@code SkipPacketException} を投げる({@code Connection#exceptionCaught} はそれを切断にしない)。その問いに
 * 「捨ててよい」を足すだけで、書きかけの buffer の始末は vanilla と Netty の道のまま。この問いは失敗したときにだけ呼ばれる。
 *
 * <p>元の答え({@code original.call})を必ず先に問い、真ならそのまま返す。足す判定は {@code isOn} で分け、
 * {@code Features.guard} は通さない(判定は自分で例外を受け、捨てない側に倒す)。
 */
@Mixin(PacketEncoder.class)
public abstract class PacketEncoderSendGuardMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_send_guard$skip_failed_encode", min = 1)
    @WrapOperation(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/Packet;isSkippable()Z"), require = 0)
    private boolean gomacraftUtility$skipFailedPayload(Packet<?> packet, Operation<Boolean> original,
            @Local(argsOnly = true) ChannelHandlerContext ctx) {
        return original.call(packet) || VanillaJoinPayloadFailures.skipsFailedEncode(ctx.channel(), packet);
    }
}
