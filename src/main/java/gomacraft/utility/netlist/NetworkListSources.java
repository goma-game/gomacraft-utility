package gomacraft.utility.netlist;

import gomacraft.utility.Features;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import net.minecraft.Util;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * 網の在庫の一覧を送る仕組み(AE2・Refined Storage・Mekanism の QIO・Occultism・RFTools Storage)の名簿。各仕組みの通信の機能(在庫の数の問い合わせと同じ機能 ——
 * サーバで答えるのも、画面で問うのも、この機能が入のときだけ)が、通信の口を登録するときに名乗る。画面の側
 * ({@code netlist.client.RemoteLists})は、ここに並んだ仕組みを全部問い、{@link NetworkLists#counted} で数える。
 */
public final class NetworkListSources {
    /**
     * 1 つの仕組み。
     *
     * @param parentFeature 親の在庫表示機能の名前。画面の側だけが見る: 切ってあれば問わず、持っている一覧を数える前に
     *                      捨てる({@code RemoteLists#counted})。届いた part・done の受け手はこれを見ない(届いた分は
     *                      いったん受け、次に数えるときに捨てる)。サーバで答えるかは見ない
     * @param feature       通信の機能の名前。切ってあれば、サーバは答えず、画面は問わず、届いた part・done も受け手が
     *                      捨て({@code Features.guard})、持っている一覧も数える前に捨てる
     */
    public record Source(String parentFeature, String feature, NetworkListChannel channel,
            NetworkListState<NetworkListChannel.ItemKey> state) {
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private NetworkListSources() {
    }

    public static List<Source> all() {
        return SOURCES;
    }

    /**
     * 通信の口を登録し、名簿に名乗る(サーバと画面の両方で、同じ形で呼ぶ)。登録は optional の registrar で行う。
     *
     * @param networks その人の端末が今つながる網(端末の Mod 自身の判定で)
     * @param contents 網の中身の写し(主の糸で呼ぶ。返した表は別の糸が読むので、呼び手は持ち続けない)
     */
    public static <N> void register(PayloadRegistrar registrar, String parentFeature, String feature,
            NetworkListChannel channel, String name, Function<ServerPlayer, List<N>> networks,
            Function<N, List<NetworkListChannel.Entry>> contents) {
        NetworkListServer<N> server = new NetworkListServer<>(channel, name);
        Source source = new Source(parentFeature, feature, channel, new NetworkListState<>());
        registrar.playToServer(channel.query, channel.queryCodec, (query, context) -> Features.guard(feature, () -> {
            if (context.player() instanceof ServerPlayer player) {
                server.handle(player, query, networks, contents);
            }
        }));
        registrar.playToClient(channel.part, channel.partCodec,
                (part, context) -> Features.guard(feature, () -> source.state().part(
                        part.network(), part.section(), part.hash(), part.first(), amounts(part.entries()))));
        registrar.playToClient(channel.done, channel.doneCodec,
                (done, context) -> Features.guard(feature,
                        () -> source.state().done(done.networks(), Util.getMillis())));
        SOURCES.add(source);
    }

    static Map<NetworkListChannel.ItemKey, Long> amounts(List<NetworkListChannel.Entry> entries) {
        Map<NetworkListChannel.ItemKey, Long> out = new HashMap<>(entries.size() * 2);
        for (NetworkListChannel.Entry e : entries) {
            out.merge(new NetworkListChannel.ItemKey(e.item(), e.components()), (long) e.amount(), Math::max);
        }
        return out;
    }
}
