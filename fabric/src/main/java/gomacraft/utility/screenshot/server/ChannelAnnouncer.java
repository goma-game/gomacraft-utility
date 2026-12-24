package gomacraft.utility.screenshot.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import gomacraft.utility.Features;
import gomacraft.utility.screenshot.ChannelNames;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.net.ScreenshotPayloads;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * 投稿先のチャンネルの名前を、Discord の Bot から受けて、入った人へ渡す。
 *
 * <p>名前は Discord の側が正なので、設定には書かない(名前を替えたときに古くならない)。Bot が、サーバの起動・Bot の
 * 起動・名前の変更のたびに知らせる。届いていない間、画面には名前が出ないだけで、投稿はできる。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した。違うのは event と通信の口・権限の問い方だけ。
 */
public final class ChannelAnnouncer {
    /** Bot が打つコマンド。⚠ 名前と中身の形は Bot との約束。 */
    static final String COMMAND = "gomacraft_utility_channels";

    /** 最後に届いた名前(主スレッドだけが触る)。 */
    private static String names;

    private ChannelAnnouncer() {
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> Features.registry()
                .guardLoaded(ScreenshotFeatures.INBOX, () -> dispatcher.register(command())));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                Features.guard(ScreenshotFeatures.INBOX, () -> give(handler.getPlayer())));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal(COMMAND).requires(Commands.hasPermission(Commands.LEVEL_OWNERS))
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
        if (names != null && ServerPlayNetworking.canSend(player, ScreenshotPayloads.Channels.TYPE)) {
            ServerPlayNetworking.send(player, new ScreenshotPayloads.Channels(names));
        }
    }
}
