package gomacraft.utility.screenshot.server;

import com.mojang.authlib.properties.Property;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.direct.UploadConfig;
import gomacraft.utility.screenshot.direct.UploadTicket;
import gomacraft.utility.screenshot.net.UploadTicketPayload;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 入った人へ、スクショを受け口へ直に送るための切符を渡し、期限が来る前に渡し直す。画像はサーバを通らない。
 *
 * <p>設定({@link UploadConfig#FILE_NAME})は渡し直しのたびに読み直す。場所を空にすれば、サーバを止めなくても、次の
 * 渡し直しで全員がサーバを通す道へ戻る。起動の後に読めなくなったときも、使わない側へ倒す。
 */
public final class UploadTickets {
    /** 渡し直しの間(ミリ秒)。⚠ 切符の寿命(10 分)の半分。 */
    private static final long RENEW_MILLIS = 300_000;
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    /** 今の設定と、次に渡し直す時刻(主スレッドだけが触る)。 */
    private static UploadConfig config = UploadConfig.OFF;
    private static long renewAt;

    private UploadTickets() {
    }

    /** 起動のときに読めない設定は例外にする(入にしたのに、黙って使わない形で動かない)。 */
    public static void init() throws IOException {
        config = read();
        renewAt = Util.getMillis() + RENEW_MILLIS;
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> Features.guard(ScreenshotFeatures.UPLOAD, () -> {
                    if (event.getEntity() instanceof ServerPlayer player && config.enabled()) {
                        give(player);
                    }
                }));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (event.getServer().getTickCount() % 20 == 0) {
                Features.guard(ScreenshotFeatures.UPLOAD, () -> renew(event.getServer()));
            }
        });
    }

    private static UploadConfig read() throws IOException {
        return UploadConfig.parse(Files.readString(
                FMLPaths.CONFIGDIR.get().resolve(UploadConfig.FILE_NAME), StandardCharsets.UTF_8));
    }

    private static void renew(MinecraftServer server) {
        long now = Util.getMillis();
        if (now < renewAt) {
            return;
        }
        renewAt = now + RENEW_MILLIS;
        boolean before = config.enabled();
        try {
            config = read();
        } catch (IOException | IllegalArgumentException e) {
            // ⚠ 例外の種類だけを出す(読めない行の中身や鍵をログに残さない)
            LOGGER.warn("gomacraft_utility: スクショの受け口の設定を読めないので、サーバを通す道へ戻す: {}",
                    e.getClass().getSimpleName());
            config = UploadConfig.OFF;
        }
        if (before || config.enabled()) {
            server.getPlayerList().getPlayers().forEach(UploadTickets::give);
        }
    }

    /** 今の設定の切符を渡す。使わない設定なら、取りやめを渡す。 */
    private static void give(ServerPlayer player) {
        if (!player.connection.hasChannel(UploadTicketPayload.TYPE)) {
            return;
        }
        if (!config.enabled()) {
            PacketDistributor.sendToPlayer(player, new UploadTicketPayload("", "", 0));
            return;
        }
        // 名前と誰かは接続から決める(クライアントの値は使わない)
        Optional<String> skin = player.getGameProfile().getProperties().get("textures").stream()
                .map(Property::value).findFirst().flatMap(UploadTicket::skinId);
        String ticket;
        try {
            ticket = UploadTicket.create(config, player.getGameProfile().getName(), player.getUUID(), skin,
                    Instant.now().getEpochSecond());
        } catch (IllegalArgumentException unusableName) {
            // その人だけ、サーバを通す道のまま
            return;
        }
        PacketDistributor.sendToPlayer(player, new UploadTicketPayload(config.url(), ticket, config.maxBytes()));
    }
}
