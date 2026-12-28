package gomacraft.utility.screenshot.server;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Result;
import gomacraft.utility.screenshot.net.ScreenshotPayloads;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 送られた切れ端を集め、揃った 1 枚を確かめて置き場へ書き、決まった 1 行をログに出す。
 *
 * <p>⚠ ログの行(`gomacraft_utility: screenshot queued`)には何の値も載せない。Discord の Bot はこの行を見て
 * 置き場を取りに来るだけなので、ほかの行に同じ文字列が出ても害は無い(取りに行って空なだけ)。
 */
public final class ServerInbox {
    /** Bot が見る行(値は載せない)。⚠ 形は Discord の Bot との約束。 */
    public static final String QUEUED_LINE = "gomacraft_utility: screenshot queued";

    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final InboxState STATE = new InboxState();

    private ServerInbox() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class, event -> {
            if (event.getServer().getTickCount() % 20 == 0) {
                Features.guard(ScreenshotFeatures.INBOX, () -> {
                    for (InboxState.Dropped d : STATE.prune(Util.getMillis())) {
                        ServerPlayer player = event.getServer().getPlayerList().getPlayer(d.player());
                        if (player != null) {
                            reply(player, d.upload(), Result.BROKEN);
                        }
                    }
                });
            }
        });
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class,
                event -> Features.guard(ScreenshotFeatures.INBOX, () -> STATE.forget(event.getEntity().getUUID())));
    }

    static Path spool() {
        return Spool.dir(FMLPaths.GAMEDIR.get());
    }

    /** 切れ端を受ける(主スレッド)。 */
    public static void handle(ScreenshotPayloads.Chunk chunk, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) {
            return;
        }
        FeatureRegistry registry = Features.registry();
        if (!registry.isOn(ScreenshotFeatures.INBOX)) {
            if (chunk.index() == 0 || STATE.abortUpload(player.getUUID(), chunk.upload())) {
                reply(player, chunk.upload(), Result.OFF);
            }
            return;
        }
        Features.guard(ScreenshotFeatures.INBOX, () -> accept(player, chunk));
    }

    /** コメントを受ける(主スレッド。続く最初の切れ端に付ける)。 */
    public static void handleComment(ScreenshotPayloads.Comment comment, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player) {
            Features.guard(ScreenshotFeatures.INBOX,
                    () -> STATE.comment(player.getUUID(), comment.upload(), comment.text()));
        }
    }

    private static void accept(ServerPlayer player, ScreenshotPayloads.Chunk chunk) {
        long now = Util.getMillis();
        boolean spoolFull = false;
        // 間隔などで断る送りのためには置き場を読まない(断るのは下の STATE.accept)
        if (chunk.index() == 0 && STATE.refusal(player.getUUID(), now) == null) {
            try {
                spoolFull = Spool.full(spool(), chunk.total());
            } catch (Exception e) {
                LOGGER.warn("gomacraft_utility: スクショの置き場を読めない: {}", FeatureRegistry.describe(e));
                reply(player, chunk.upload(), Result.ERROR);
                return;
            }
        }
        InboxState.Step step = STATE.accept(player.getUUID(), chunk.upload(), chunk.total(), chunk.index(),
                chunk.target(), chunk.data(), now, spoolFull);
        if (step.result() != null) {
            reply(player, chunk.upload(), step.result());
        }
        if (step.done() != null) {
            store(player, chunk.upload(), step);
        }
    }

    /** 揃った 1 枚を、主スレッドの外で確かめて書く。結果は主スレッドへ戻して返す。 */
    private static void store(ServerPlayer player, int upload, InboxState.Step step) {
        byte[] image = step.done();
        MinecraftServer server = player.server;
        // 名前と誰かは接続から決める(payload の中の値は使わない)
        String name = player.getGameProfile().getName();
        UUID id = player.getUUID();
        // 送ってきた接続。プレイヤーの実体は復活でも替わるので、接続の受け手で見分ける
        ServerGamePacketListenerImpl origin = player.connection;
        Util.ioPool().execute(() -> {
            Result result;
            Optional<Result> bad = ScreenshotRules.check(image);
            if (bad.isPresent()) {
                result = bad.get();
            } else {
                try {
                    ScreenshotRules.Format format = ScreenshotRules.sniff(image).orElseThrow();
                    Spool.write(spool(), image, format, step.target(), step.comment(), name, id, Instant.now(),
                            RANDOM.nextInt());
                    result = Result.ACCEPTED;
                } catch (Spool.FullException e) {
                    result = Result.SPOOL_FULL;
                } catch (Exception e) {
                    LOGGER.warn("gomacraft_utility: スクショを書けない: {}", FeatureRegistry.describe(e));
                    result = Result.ERROR;
                }
            }
            Result outcome = result;
            server.execute(() -> {
                STATE.written();
                if (outcome == Result.ACCEPTED) {
                    LOGGER.info(QUEUED_LINE);
                }
                ServerPlayer still = server.getPlayerList().getPlayer(id);
                // 書いている間に入り直した人の新しい接続へは、前の接続の結果を返さない
                if (still != null && still.connection == origin) {
                    reply(still, upload, outcome);
                }
            });
        });
    }

    private static void reply(ServerPlayer player, int upload, Result result) {
        if (player.connection.hasChannel(ScreenshotPayloads.Outcome.TYPE)) {
            PacketDistributor.sendToPlayer(player, ScreenshotPayloads.Outcome.of(upload, result));
        }
    }
}
