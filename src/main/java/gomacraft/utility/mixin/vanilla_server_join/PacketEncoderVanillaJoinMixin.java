package gomacraft.utility.mixin.vanilla_server_join;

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
 * NeoForge でないサーバへ送る custom payload を符号にできなかったとき、切断せずにその 1 通を捨てる(#169。範囲と理由は
 * {@code VanillaJoinPayloadFailures})。
 *
 * <p>vanilla の {@code PacketEncoder#encode} は、符号にできなかった packet について ERROR を出してから {@code isSkippable()}
 * を問い、真なら {@code SkipPacketException} を投げる({@code Connection#exceptionCaught} はそれを切断にしない)。その問いに
 * 「捨ててよい」を足すだけで、書きかけの buffer の始末は vanilla と Netty の道のまま。この問いは失敗したときにだけ呼ばれる。
 *
 * <p>⚠ 機能の有効({@code isOn})ではなく接続の印で動き、{@code Features.guard} を通さない(送る側の絞り
 * {@code ClientCommonPacketListenerVanillaJoinMixin} と同じ理由)。元の答え({@code original.call})は必ず先に問い、
 * 真ならそのまま返す。
 */
@Mixin(PacketEncoder.class)
public abstract class PacketEncoderVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$skip_failed_encode", min = 1)
    @WrapOperation(method = "encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/Packet;isSkippable()Z"), require = 0)
    private boolean gomacraftUtility$skipFailedPayload(Packet<?> packet, Operation<Boolean> original,
            @Local(argsOnly = true) ChannelHandlerContext ctx) {
        return original.call(packet) || VanillaJoinPayloadFailures.skipsFailedEncode(ctx.channel(), packet);
    }
}
