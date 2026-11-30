package gomacraft.utility.netlist;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 端末を開いていない人の「作れるもの」のために、その人の端末が今つながる網の在庫の一覧を送る(#93)。
 * 仕組み(AE2・Refined Storage)ごとに 1 つ持ち、網の見つけ方と中身の読み方だけを仕組みの側から受け取る。
 *
 * <p>重さ:
 * <ul>
 *   <li>1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで(早い問いは黙って捨てる。画面は {@link NetworkListState#QUERY_INTERVAL_MS}
 *       おきに、EMI の画面を開いている間だけ問う)。在庫の数の問い合わせとは別に数える(片方の問いで、もう片方を捨てない)。
 *       網を見つけるのに端末ごとに接続を調べる(在庫の数の問い合わせと同じ判定と、その重さ —— {@code ServerStock} の注記)
 *       ので、下限を長めに取る。</li>
 *   <li>網の中身は、網ごとに {@link #SNAPSHOT_MS} の間は作り置きを使い回す(同じ網を見る人が何人いても、集計を引いて一覧を
 *       作るのは 1 回)。AE2 は集計を引いたときに作り直すことがあり、そのときの重さは端末を開いている人の 1 tick 分と同じ
 *       程度({@code ServerStock} の注記)。</li>
 *   <li>網は区画({@link ListParts#SECTIONS})に分けて印を作り、作り置きを作り直すときも、印の変わらない区画は前の分け方を
 *       使い回す(送る大きさを測るための書き出しは、変わった区画の品だけ)。画面へも、画面が持つ印と違う区画だけを送る。
 *       数は {@link NetworkLists#CAP} で頭打ちにしてから印を作るので、在庫の数が頭打ちの線の上で動いても送り直さない。</li>
 * </ul>
 *
 * @param <N> 網(AE2 の {@code IGrid}、Refined Storage の {@code Network})。同じ網は同じ実体で渡す
 */
public final class NetworkListServer<N> {
    /** 1 人あたりの問いの間隔の下限(時刻で数える)。 */
    public static final long MIN_INTERVAL_MS = 4000;
    /** 網の中身の作り置きを使い回す時間。 */
    public static final long SNAPSHOT_MS = 1000;

    private static final Logger LOGGER = LoggerFactory.getLogger("gomacraft_utility");

    /**
     * 網の中身の作り置き。区画ごとの印と、送る分け方。
     *
     * @param encoded 作るときに送る大きさを測った(書き出した)品の数(測りの試験が読む)
     */
    public record Snapshot(long at, long[] hashes, List<List<List<NetworkListChannel.Entry>>> parts, boolean truncated,
            int encoded) {
    }

    private final NetworkListChannel channel;
    private final String name;
    private final Map<ServerPlayer, Long> lastMs = new WeakHashMap<>();
    /** 網 → 番号(網の実体で引く。網が消えれば外れる)。 */
    private final Map<N, Integer> ids = Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<N, Snapshot> snapshots = Collections.synchronizedMap(new WeakHashMap<>());
    private int nextId = 1;
    private boolean loggedTruncation;
    private boolean loggedFailure;

    /** @param name ログに出す仕組みの名前 */
    public NetworkListServer(NetworkListChannel channel, String name) {
        this.channel = channel;
        this.name = name;
    }

    /** 間隔の下限を見て、通すなら時刻を記す。 */
    boolean allow(ServerPlayer player, long now) {
        synchronized (lastMs) {
            Long last = lastMs.get(player);
            if (last != null && now - last < MIN_INTERVAL_MS && now >= last) {
                return false;
            }
            lastMs.put(player, now);
            return true;
        }
    }

    /**
     * 問いに答える(主の糸で呼ぶ)。
     *
     * @param networks その人の端末が今つながる網(仕組みの側が、端末の Mod 自身の判定で見つける)
     * @param contents 網の中身(在庫が 1 以上の品。数は頭打ちにしなくてよい)
     */
    public void handle(ServerPlayer player, NetworkListChannel.Query query, Function<ServerPlayer, List<N>> networks,
            Function<N, Iterable<NetworkListChannel.Entry>> contents) {
        long now = System.currentTimeMillis();
        if (!allow(player, now)) {
            return;
        }
        if (!player.connection.hasChannel(channel.part) || !player.connection.hasChannel(channel.done)) {
            return;
        }
        Map<Integer, List<Long>> held = new HashMap<>();
        for (NetworkListState.Held h : query.held()) {
            held.put(h.network(), h.sections());
        }
        List<NetworkListState.Held> current = new ArrayList<>();
        for (N network : distinct(networks.apply(player))) {
            if (current.size() >= NetworkListState.MAX_NETWORKS) {
                break;
            }
            int id = id(network);
            Snapshot snapshot;
            try {
                snapshot = snapshot(network, now, contents, player.registryAccess());
            } catch (RuntimeException e) {
                // その網だけ飛ばす(アドオンの倉庫の作りの違いなど)。通信の機能ごと止めると、在庫の数まで消えるため
                if (!loggedFailure) {
                    loggedFailure = true;
                    LOGGER.warn("gomacraft_utility: {} の網の中身を読めないので、作れるものの判定に数えない(以後は書かない)",
                            name, e);
                }
                continue;
            }
            List<Long> have = held.get(id);
            List<Long> hashes = new ArrayList<>(ListParts.SECTIONS);
            for (int s = 0; s < ListParts.SECTIONS; s++) {
                long hash = snapshot.hashes()[s];
                hashes.add(hash);
                boolean same = have != null && have.size() == ListParts.SECTIONS && have.get(s) == hash;
                if (same || hash == ListParts.EMPTY) {
                    continue;
                }
                List<List<NetworkListChannel.Entry>> parts = snapshot.parts().get(s);
                if (parts.isEmpty()) {
                    // 品が全部送れない大きさだった区画も「受け取りがそろった」と分かるように 1 つ送る
                    PacketDistributor.sendToPlayer(player,
                            new NetworkListChannel.Part(channel.part, id, s, hash, true, List.of()));
                }
                for (int i = 0; i < parts.size(); i++) {
                    PacketDistributor.sendToPlayer(player,
                            new NetworkListChannel.Part(channel.part, id, s, hash, i == 0, parts.get(i)));
                }
            }
            current.add(new NetworkListState.Held(id, hashes));
        }
        PacketDistributor.sendToPlayer(player, new NetworkListChannel.Done(channel.done, current));
    }

    /** 同じ網(同じ実体)は 1 回だけ(別の端末が同じ網へつながる)。 */
    static <N> List<N> distinct(List<N> networks) {
        Set<N> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<N> out = new ArrayList<>(networks.size());
        for (N n : networks) {
            if (n != null && seen.add(n)) {
                out.add(n);
            }
        }
        return out;
    }

    private int id(N network) {
        synchronized (ids) {
            Integer id = ids.get(network);
            if (id == null) {
                id = nextId++;
                ids.put(network, id);
            }
            return id;
        }
    }

    private Snapshot snapshot(N network, long now, Function<N, Iterable<NetworkListChannel.Entry>> contents,
            RegistryAccess registries) {
        Snapshot s = snapshots.get(network);
        if (s != null && now - s.at() < SNAPSHOT_MS && now >= s.at()) {
            return s;
        }
        Snapshot made = build(contents.apply(network), registries, s, now);
        if (made.truncated() && !loggedTruncation) {
            loggedTruncation = true;
            LOGGER.warn("gomacraft_utility: {} の網の品が {} を越えたので、作れるものの判定には越えた分を数えない(以後は書かない)",
                    name, NetworkListState.MAX_ENTRIES);
        }
        snapshots.put(network, made);
        return made;
    }

    /**
     * 網の中身から作り置きを作る(自己検査が重さを測るためにも呼ぶ)。{@code previous} と印の同じ区画は、前の分け方を
     * 使い回す(書き出さない)。
     */
    public static Snapshot build(Iterable<NetworkListChannel.Entry> contents, RegistryAccess registries,
            Snapshot previous, long now) {
        List<NetworkListChannel.Entry> entries = new ArrayList<>();
        for (NetworkListChannel.Entry e : contents) {
            if (e.amount() > 0) {
                entries.add(e.amount() > NetworkLists.CAP
                        ? new NetworkListChannel.Entry(e.item(), e.components(), (int) NetworkLists.CAP) : e);
            }
        }
        ListParts.Sections<NetworkListChannel.Entry> sections = ListParts.sections(entries,
                e -> BuiltInRegistries.ITEM.getId(e.item()),
                e -> ((long) BuiltInRegistries.ITEM.getId(e.item()) << 32) ^ e.components().hashCode() * 31L ^ e.amount());
        List<List<List<NetworkListChannel.Entry>>> parts = new ArrayList<>(ListParts.SECTIONS);
        int encoded = 0;
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            for (int s = 0; s < ListParts.SECTIONS; s++) {
                long hash = sections.hashes()[s];
                if (previous != null && previous.hashes()[s] == hash) {
                    parts.add(previous.parts().get(s));
                    continue;
                }
                List<NetworkListChannel.Entry> section = sections.entries().get(s);
                encoded += section.size();
                parts.add(ListParts.split(section, e -> {
                    buf.clear();
                    try {
                        NetworkListChannel.Entry.CODEC.encode(buf, e);
                    } catch (RuntimeException ex) {
                        // 書けない品(成分の作りの違うアドオンの品など)は送らない(大きすぎる品と同じ扱い)
                        return Integer.MAX_VALUE;
                    }
                    return buf.writerIndex();
                }));
            }
        } finally {
            buf.release();
        }
        return new Snapshot(now, sections.hashes(), parts, sections.truncated(), encoded);
    }
}
