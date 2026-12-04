package gomacraft.utility.mixin.vanilla_server_join_map_read;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_join_map_read.VanillaMapPacketCodec;
import gomacraft.utility.features.vanilla_server_join_map_read.VanillaServerJoinMapRead;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 地図の通信の codec({@code STREAM_CODEC})の代入を包み、NeoForge でない接続では素の形で読み書きする codec に
 * 置き換える(範囲と理由は {@code VanillaMapPacketCodec})。
 *
 * <p>当てるのは {@code <clinit>} の {@code STREAM_CODEC} への {@code PUTSTATIC}。代入する値は、ほかの Mod が
 * {@code StreamCodec#composite} の戻りを包んだ後のもの(包む順を争わない)。
 *
 * <p>包むかは {@code isLoaded} で決める({@code isOn} でない)。クラスの初期化はセッションに 1 回だけなので、その前に
 * 設定の画面で止めていたときに包まないと、動かし直しても起動し直すまで効かない。止めている間は、振り分けが読み書きの
 * たびに機能の有効を問うて代入された codec を使う({@code VanillaMapPacketCodec#usesVanilla})。包むのが落ちたら
 * この機能だけが FAILED になり、代入する値はそのまま。代入({@code original.call})は guard の外で呼ぶ。
 */
@Mixin(ClientboundMapItemDataPacket.class)
public abstract class MapItemDataPacketCodecMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_map_read$wrap_codec", min = 1)
    @WrapOperation(method = "<clinit>",
            at = @At(value = "FIELD",
                    target = "Lnet/minecraft/network/protocol/game/ClientboundMapItemDataPacket;STREAM_CODEC:Lnet/minecraft/network/codec/StreamCodec;",
                    opcode = Opcodes.PUTSTATIC),
            require = 0)
    private static void gomacraftUtility$wrapCodec(StreamCodec<RegistryFriendlyByteBuf, ClientboundMapItemDataPacket> codec,
            Operation<Void> original) {
        original.call(Features.registry().guardLoaded(VanillaServerJoinMapRead.ID, () -> VanillaMapPacketCodec.wrap(codec), codec));
    }
}
