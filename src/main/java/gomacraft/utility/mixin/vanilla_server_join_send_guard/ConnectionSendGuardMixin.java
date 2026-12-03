package gomacraft.utility.mixin.vanilla_server_join_send_guard;

import gomacraft.utility.features.vanilla_server_join.client.VanillaJoinPayloadFailures;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * この接続で一度符号にできなかった custom payload の口への送信を、channel へ書く前に捨てる(#169。範囲と理由は
 * {@code VanillaJoinPayloadFailures})。
 *
 * <p>当てるのは {@code doSendPacket} の頭。送り手のスレッドから積まれた分も、Mod が {@code Connection#send} を直に呼んだ
 * 分も、ここ(Netty の event loop か、つながってからの吐き出し)を通る。符号にできないと覚えるのも同じ event loop の
 * 上なので、1 通目の失敗の後に積まれた分は、ここで例外なしに捨てられる。⚠ 捨てずに失敗を繰り返すと、vanilla の ERROR
 * (stack 付き)が毎回出るうえ、例外を数えて一定の数で切断する Mod(Connectivity など)が接続を切る
 * ({@code SkipPacketException} も {@code exceptionCaught} に届くので数えられる)。
 *
 * <p>捨てた送信の {@code PacketSendListener} は呼ばない(custom payload に付けることはまず無い)。判定は投げない。
 */
@Mixin(Connection.class)
public abstract class ConnectionSendGuardMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_send_guard$drop_failed_channel", min = 1)
    @Inject(method = "doSendPacket(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Z)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void gomacraftUtility$dropFailedChannel(Packet<?> packet, PacketSendListener listener, boolean flush,
            CallbackInfo ci) {
        if (VanillaJoinPayloadFailures.dropsBeforeEncode(((Connection) (Object) this).channel(), packet)) {
            ci.cancel();
        }
    }
}
