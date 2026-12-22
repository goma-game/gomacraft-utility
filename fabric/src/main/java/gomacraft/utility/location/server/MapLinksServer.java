package gomacraft.utility.location.server;

import gomacraft.utility.Features;
import gomacraft.utility.location.LocationFeatures;
import gomacraft.utility.location.MapLinks;
import gomacraft.utility.location.MapLinksPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * サーバの側: 設定({@link MapLinks#FILE_NAME})の地図の場所を、入った人のクライアントへ渡す。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスの対。入ったときの event と通信は Fabric API の口(相手の受け口は、接続の
 * 設定の段で交わし終えている)。
 */
public final class MapLinksServer {
    private MapLinksServer() {
    }

    public static void init() throws IOException {
        MapLinks links = MapLinks.parse(Files.readString(
                FabricLoader.getInstance().getConfigDir().resolve(MapLinks.FILE_NAME), StandardCharsets.UTF_8));
        MapLinksPayload payload = new MapLinksPayload(links.base(), links.maps());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                Features.guard(LocationFeatures.MAP_LINKS, () -> {
                    if (ServerPlayNetworking.canSend(handler, MapLinksPayload.TYPE)) {
                        sender.sendPacket(payload);
                    }
                }));
    }
}
