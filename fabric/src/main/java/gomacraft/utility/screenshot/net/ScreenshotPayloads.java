package gomacraft.utility.screenshot.net;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.screenshot.ChannelNames;
import gomacraft.utility.screenshot.ScreenshotComment;
import gomacraft.utility.screenshot.ScreenshotRules;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * スクショの送り(クライアント → サーバの切れ端)と、その結果(サーバ → クライアント)。
 *
 * <p>⚠ 切れ端の大きさは読む側の codec が {@link ScreenshotRules#CHUNK_BYTES} で縛る(それより大きい切れ端は
 * 解く前に拒まれる)。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した(名前の型だけ 26.x の {@code Identifier} に替えた)。channel の名前と
 * 中身の形は forge 版と同じ。
 */
public final class ScreenshotPayloads {
    private ScreenshotPayloads() {
    }

    /**
     * 1 個の切れ端。{@code upload} は送りの番号(送る側が決める)、{@code total} は 1 枚の全体の大きさ
     * (どの切れ端でも同じ値)、{@code index} は 0 から順の番号、{@code target} は行き先の種類
     * ({@link ScreenshotRules.Target} の番号。どの切れ端でも同じ値 —— チャンネルの ID は送らない)。
     */
    public record Chunk(int upload, int total, int index, int target, byte[] data) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_chunk"));
        public static final StreamCodec<ByteBuf, Chunk> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Chunk::upload,
                ByteBufCodecs.VAR_INT, Chunk::total,
                ByteBufCodecs.VAR_INT, Chunk::index,
                ByteBufCodecs.VAR_INT, Chunk::target,
                ByteBufCodecs.byteArray(ScreenshotRules.CHUNK_BYTES), Chunk::data,
                Chunk::new);

        @Override
        public Type<Chunk> type() {
            return TYPE;
        }
    }

    /**
     * 1 枚に付けるコメント。最初の切れ端の直前に、同じ送りの番号で 1 回だけ送る(コメントが無ければ送らない)。
     * ⚠ 切れ端の形を変えずに足した口なので、この口を名乗らない相手は、コメントを受けられない前の版。
     */
    public record Comment(int upload, String text) implements CustomPacketPayload {
        public static final Type<Comment> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_comment"));
        public static final StreamCodec<ByteBuf, Comment> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Comment::upload,
                ByteBufCodecs.stringUtf8(ScreenshotComment.MAX_LENGTH), Comment::text,
                Comment::new);

        @Override
        public Type<Comment> type() {
            return TYPE;
        }

        /** ⚠ 本人の文をログに出さない。 */
        @Override
        public String toString() {
            return "Comment";
        }
    }

    /**
     * 投稿先のチャンネルの名前(サーバ → クライアント。画面に出すだけ)。中身は {@link ChannelNames} の JSON の文
     * (サーバは読み替えない)。
     */
    public record Channels(String json) implements CustomPacketPayload {
        public static final Type<Channels> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_channels"));
        public static final StreamCodec<ByteBuf, Channels> CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(ChannelNames.MAX_JSON), Channels::json, Channels::new);

        @Override
        public Type<Channels> type() {
            return TYPE;
        }
    }

    /** 送りの結果({@link ScreenshotRules.Result} の番号)。 */
    public record Outcome(int upload, int result) implements CustomPacketPayload {
        public static final Type<Outcome> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_result"));
        public static final StreamCodec<ByteBuf, Outcome> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Outcome::upload,
                ByteBufCodecs.VAR_INT, Outcome::result,
                Outcome::new);

        public static Outcome of(int upload, ScreenshotRules.Result result) {
            return new Outcome(upload, result.ordinal());
        }

        @Override
        public Type<Outcome> type() {
            return TYPE;
        }
    }
}
