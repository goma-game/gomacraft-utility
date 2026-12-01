package gomacraft.utility.netlist.client;

import gomacraft.utility.Features;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.NetworkListState;
import gomacraft.utility.netlist.NetworkLists;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 画面の側: 端末を開いていないときの「作れるもの」のために、網の在庫の一覧をサーバへ問い、数える在庫を返す(#93)。
 * 呼ぶのは EMI の「作れるもの」の作り直しの口だけ(EMI は画面を描いている・操作している間だけそこを通るので、EMI の画面が
 * 開いている間だけ問う)。主の糸だけが触る。
 */
public final class RemoteLists {
    private static ClientPacketListener connection;
    private static Map<NetworkListChannel.ItemKey, Long> cached;
    private static long cachedKey = Long.MIN_VALUE;

    private RemoteLists() {
    }

    /**
     * 数える在庫(品 → 数。頭打ち済み)。使える一覧が無ければ null。網の中身が変わらない間は同じ実体を返す。問う時が
     * 来ていれば、仕組みごとに問う(サーバにこの Mod の口が無い・その仕組みの通信の機能を切ってあれば問わない)。
     */
    public static Map<NetworkListChannel.ItemKey, Long> counted(long now) {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            // 入り直した・別のサーバへ移った: 前の一覧を捨てる
            clear();
            connection = current;
        }
        if (current == null) {
            return null;
        }
        List<NetworkListState<NetworkListChannel.ItemKey>> active = new ArrayList<>();
        long key = 17;
        for (NetworkListSources.Source source : NetworkListSources.all()) {
            NetworkListState<NetworkListChannel.ItemKey> state = source.state();
            if (!Features.registry().isOn(source.parentFeature())
                    || !Features.registry().isOn(source.feature())
                    || !current.hasChannel(source.channel().query)) {
                state.clear();
                continue;
            }
            if (state.due(now)) {
                PacketDistributor.sendToServer(new NetworkListChannel.Query(source.channel().query, state.held()));
                state.sent(now);
            }
            active.add(state);
            key = key * 31 + System.identityHashCode(state);
            key = key * 31 + state.version();
            key = key * 31 + (state.usable(now) ? 1 : 0);
        }
        if (key != cachedKey) {
            cachedKey = key;
            cached = NetworkLists.counted(active, now);
        }
        return cached;
    }

    public static void clear() {
        for (NetworkListSources.Source source : NetworkListSources.all()) {
            source.state().clear();
        }
        cached = null;
        cachedKey = Long.MIN_VALUE;
    }
}
