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
 * スクショを受け口へ直に送るための切符(サーバ → クライアント。入ったときと、期限が来る前に何度も)。
 * {@code url} が空なら、サーバが使うのをやめた(クライアントは持っている切符を捨てる)。
 *
 * <p>⚠ 切符はそのままで送れてしまうので、ログに出さない({@link #toString} も中身を出さない)。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した(名前の型だけ 26.x の {@code Identifier} に替えた)。
 */
public record UploadTicketPayload(String url, String ticket) implements CustomPacketPayload {
    public static final Type<UploadTicketPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "screenshot_ticket"));
    public static final StreamCodec<ByteBuf, UploadTicketPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(UploadConfig.MAX_URL), UploadTicketPayload::url,
            ByteBufCodecs.stringUtf8(UploadTicket.MAX_LENGTH), UploadTicketPayload::ticket,
            UploadTicketPayload::new);

    @Override
    public Type<UploadTicketPayload> type() {
        return TYPE;
    }

    @Override
    public String toString() {
        return "UploadTicketPayload";
    }
}
