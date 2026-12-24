package gomacraft.utility.emoji;

import gomacraft.utility.GomacraftUtility;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 絵文字の一覧(サーバ → クライアント。入ったときに 1 回)。中身は {@link EmojiTable} の文 1 つで、サーバは解釈せずに渡し、
 * 形はクライアントが確かめる。
 *
 * <p>⚠ Paper のサーバのプラグインも同じ並びを自分で作って送る。並び・口の名前・上限を変えるなら同時に直す(ずれると、入った
 * クライアントが切断される)。
 */
public record EmojiListPayload(String json) implements CustomPacketPayload {
    public static final Type<EmojiListPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "emoji_list"));
    public static final StreamCodec<ByteBuf, EmojiListPayload> CODEC =
            ByteBufCodecs.stringUtf8(EmojiTable.MAX_TEXT).map(EmojiListPayload::new, EmojiListPayload::json);

    @Override
    public Type<EmojiListPayload> type() {
        return TYPE;
    }
}
