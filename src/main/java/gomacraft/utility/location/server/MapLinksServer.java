package gomacraft.utility.location.server;

import gomacraft.utility.Features;
import gomacraft.utility.location.LocationFeatures;
import gomacraft.utility.location.MapLinks;
import gomacraft.utility.location.MapLinksPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** サーバの側: 設定({@link MapLinks#FILE_NAME})の地図の場所を、入った人のクライアントへ渡す。 */
public final class MapLinksServer {
    private MapLinksServer() {
    }

    public static void init() throws IOException {
        MapLinks links = MapLinks.parse(Files.readString(
                FMLPaths.CONFIGDIR.get().resolve(MapLinks.FILE_NAME), StandardCharsets.UTF_8));
        MapLinksPayload payload = new MapLinksPayload(links.base(), links.maps());
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> Features.guard(LocationFeatures.MAP_LINKS, () -> {
                    if (event.getEntity() instanceof ServerPlayer player
                            && player.connection.hasChannel(MapLinksPayload.TYPE)) {
                        PacketDistributor.sendToPlayer(player, payload);
                    }
                }));
    }
}
