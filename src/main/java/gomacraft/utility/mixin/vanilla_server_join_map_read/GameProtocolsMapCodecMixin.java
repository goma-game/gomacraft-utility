package gomacraft.utility.mixin.vanilla_server_join_map_read;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join_map_read.VanillaMapPacketCodec;
import gomacraft.utility.features.vanilla_server_join_map_read.VanillaServerJoinMapRead;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 遊びの段の通信の一覧へ地図の通信を登録する所で、{@code ClientboundMapItemDataPacket.STREAM_CODEC} の読みの値を、
 * NeoForge でない接続では素の形で読み書きする codec に包む(範囲と理由は {@code VanillaMapPacketCodec})。
 *
 * <p>当てるのは {@code GameProtocols} の初期化の中の、サーバから来る通信の一覧を組む lambda({@code lambda$static$1})の
 * {@code GETSTATIC}。読みの値を替えるだけで、{@code static final} の field には書かない。
 * ⚠ {@code STREAM_CODEC} の代入({@code PUTSTATIC})を {@code @WrapOperation} で包む形は、MixinExtras が代入を別の
 * メソッドへ移し、{@code <clinit>} の外から final の field へ書くことになって、JVM が {@code IllegalAccessError} を
 * 投げて起動ごと落ちる(0.7.16 で起きた。{@code MixinContractTest} がこの形を断る)。
 *
 * <p>読む時点で地図の通信のクラスは初期化済みなので、受け取るのはほかの Mod が包んだ後の値。ほかの Mod が自分の通信の
 * ために {@code STREAM_CODEC} を直に読む所はそのまま(素のサーバはその Mod の通信を送らない)。
 *
 * <p>包むかは {@code isLoaded} で決める({@code isOn} でない)。一覧の組み立てはセッションに 1 回だけなので、その前に
 * 設定の画面で止めていたときに包まないと、動かし直しても起動し直すまで効かない。止めている間は、振り分けが読み書きの
 * たびに機能の有効を問うて、登録される codec を使う({@code VanillaMapPacketCodec#usesVanilla})。包むのが落ちたら
 * この機能だけが FAILED になり、登録される値はそのまま。
 */
@Mixin(GameProtocols.class)
public abstract class GameProtocolsMapCodecMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_map_read$wrap_codec", min = 1)
    @ModifyExpressionValue(method = "lambda$static$1",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundMapItemDataPacket;STREAM_CODEC:Lnet/minecraft/network/codec/StreamCodec;",
                    opcode = Opcodes.GETSTATIC),
            require = 0)
    private static StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> gomacraftUtility$wrapCodec(
            StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> codec) {
        return Features.registry().guardLoaded(VanillaServerJoinMapRead.ID, () -> VanillaMapPacketCodec.wrap(codec), codec);
    }
}
