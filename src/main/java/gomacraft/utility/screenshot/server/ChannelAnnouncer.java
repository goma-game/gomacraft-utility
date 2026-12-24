package gomacraft.utility.screenshot.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import gomacraft.utility.Features;
import gomacraft.utility.screenshot.ChannelNames;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.net.ScreenshotPayloads;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 投稿先のチャンネルの名前を、Discord の Bot から受けて、入った人へ渡す。
 *
 * <p>名前は Discord の側が正なので、設定には書かない(名前を替えたときに古くならない)。Bot が、サーバの起動・Bot の
 * 起動・名前の変更のたびに知らせる。届いていない間、画面には名前が出ないだけで、投稿はできる。
 */
public final class ChannelAnnouncer {
    /** Bot が打つコマンド。⚠ 名前と中身の形は Bot との約束。 */
    static final String COMMAND = "gomacraft_utility_channels";

    /** 最後に届いた名前(主スレッドだけが触る)。 */
    private static String names;

    private ChannelAnnouncer() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> Features.registry()
                .guardLoaded(ScreenshotFeatures.INBOX, () -> event.getDispatcher().register(command())));
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class,
                event -> Features.guard(ScreenshotFeatures.INBOX, () -> {
                    if (event.getEntity() instanceof ServerPlayer player) {
                        give(player);
                    }
                }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal(COMMAND).requires(source -> source.hasPermission(4))
                .then(Commands.argument("names", StringArgumentType.greedyString()).executes(context -> {
                    String json = StringArgumentType.getString(context, "names");
                    try {
                        ChannelNames.parse(json);
                    } catch (RuntimeException wrong) {
                        context.getSource().sendFailure(Component.literal("names: wrong format"));
                        return 0;
                    }
                    names = json;
                    Features.guard(ScreenshotFeatures.INBOX, () -> context.getSource().getServer().getPlayerList()
                            .getPlayers().forEach(ChannelAnnouncer::give));
                    context.getSource().sendSuccess(() -> Component.literal("ok"), false);
                    return 1;
                }));
    }

    private static void give(ServerPlayer player) {
        if (names != null && player.connection.hasChannel(ScreenshotPayloads.Channels.TYPE)) {
            PacketDistributor.sendToPlayer(player, new ScreenshotPayloads.Channels(names));
        }
    }
}
