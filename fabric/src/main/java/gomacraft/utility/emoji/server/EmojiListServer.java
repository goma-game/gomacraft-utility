package gomacraft.utility.emoji.server;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.EmojiListPayload;
import gomacraft.utility.emoji.EmojiTable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.LoggerFactory;

/** サーバの側: 設定({@link EmojiTable#FILE_NAME})の絵文字の一覧を、入った人のクライアントへそのまま渡す。 */
public final class EmojiListServer {
    private EmojiListServer() {
    }

    public static void init() throws IOException {
        String json = Files.readString(
                FabricLoader.getInstance().getConfigDir().resolve(EmojiTable.FILE_NAME), StandardCharsets.UTF_8);
        EmojiTable table = EmojiTable.parse(json);
        if (table.dropped() > 0) {
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: 絵文字の一覧に、使えない項目が {} 個ある", table.dropped());
        }
        if (table.isEmpty()) {
            return;
        }
        EmojiListPayload payload = new EmojiListPayload(json);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                Features.guard(EmojiFeatures.LIST, () -> {
                    if (ServerPlayNetworking.canSend(handler, EmojiListPayload.TYPE)) {
                        sender.sendPacket(payload);
                    }
                }));
    }
}
