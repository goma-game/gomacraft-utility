package gomacraft.utility.screenshot.net;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.screenshot.direct.UploadConfig;
import gomacraft.utility.screenshot.direct.UploadTicket;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * スクショを受け口へ直に送るための切符と、受け口が受ける 1 枚の上限(バイト)(サーバ → クライアント。入ったときと、期限が来る前に何度も)。
 * {@code url} が空なら、サーバが使うのをやめた(クライアントは持っている切符を捨てる)。
 *
 * <p>⚠ 切符はそのままで送れてしまうので、ログに出さない({@link #toString} も中身を出さない)。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した(名前の型だけ 26.x の {@code Identifier} に替えた)。
 */
public record UploadTicketPayload(String url, String ticket, int maxBytes) implements CustomPacketPayload {
    public static final Type<UploadTicketPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_ticket"));
    private static final StreamCodec<ByteBuf, String> URL = ByteBufCodecs.stringUtf8(UploadConfig.MAX_URL);
    private static final StreamCodec<ByteBuf, String> TICKET = ByteBufCodecs.stringUtf8(UploadTicket.MAX_LENGTH);
    /** 上限の無い形(Paper 版の 0.1.0 が送る)も読む。 */
    public static final StreamCodec<ByteBuf, UploadTicketPayload> CODEC = StreamCodec.of((buffer, payload) -> {
        URL.encode(buffer, payload.url());
        TICKET.encode(buffer, payload.ticket());
        ByteBufCodecs.VAR_INT.encode(buffer, payload.maxBytes());
    }, buffer -> new UploadTicketPayload(URL.decode(buffer), TICKET.decode(buffer),
            buffer.isReadable() ? ByteBufCodecs.VAR_INT.decode(buffer) : UploadConfig.DEFAULT_MAX_BYTES));

    @Override
    public Type<UploadTicketPayload> type() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "UploadTicketPayload";
    }
}
