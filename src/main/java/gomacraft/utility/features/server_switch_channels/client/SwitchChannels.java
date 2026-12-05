package gomacraft.utility.features.server_switch_channels.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.server_switch_channels.ServerSwitchChannels;
import io.netty.channel.Channel;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** プロキシの中で移るときに、前のサーバが名乗った口の記録を消す(理由は {@link ServerSwitchChannels})。 */
public final class SwitchChannels {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private SwitchChannels() {
    }

    /** main の thread で、新しいサーバの通信を読み始める前に呼ぶ。 */
    public static void clear(Connection connection) {
        Channel channel = connection.channel();
        if (channel == null) {
            return;
        }
        Set<ResourceLocation> adHoc = channel.attr(ChannelAttributes.ADHOC_CHANNELS).getAndSet(null);
        Map<ConnectionProtocol, Set<ResourceLocation>> common = channel.attr(ChannelAttributes.COMMON_CHANNELS).getAndSet(null);
        int adHocCount = adHoc == null ? 0 : adHoc.size();
        int commonCount = common == null ? 0 : common.values().stream().mapToInt(Set::size).sum();
        LOGGER.info("gomacraft_utility: " + ServerSwitchChannels.ID + ": プロキシの中でサーバを移るので、前のサーバが名乗った"
                + "通信の口の記録を消した(ad-hoc {} 件・common {} 件)", adHocCount, commonCount);
    }
}
