package gomacraft.utility.netlist;

import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 端末を開いていない人の「作れるもの」のために、その人の端末が今つながる網の在庫の一覧を送る(#93)。
 * 仕組み(AE2・Refined Storage)ごとに 1 つ持ち、網の見つけ方と中身の読み方だけを仕組みの側から受け取る。
 *
 * <p>糸の分け方: 主の糸でするのは、網を見つける({@code networks})のと、網の中身の写しを取る({@code contents}。AE2 の
 * 数え表は糸に安全でない)ことだけ。区画分け・印・送る大きさを測る書き出し・payload の組み立ては、別の糸
 * ({@link #WORKER}。1 本)で行い、送るのは主の糸へ戻してから({@code MinecraftServer#execute})。写しの品は品・不変の成分・
 * 数だけなので、別の糸で書き出してよい(Minecraft も成分は通信の糸で書き出す)。別の糸は 1 本なので、網の作り直しは
 * 網ごとに 1 本までで、答えは作り直しの後に組む(作り直しの間に問われても、網を答えから抜かない)。
 *
 * <p>重さ:
 * <ul>
 *   <li>1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで(早い問いは黙って捨てる。画面は {@link NetworkListState#QUERY_INTERVAL_MS}
 *       おきに、EMI の画面を開いている間だけ問う)。在庫の数の問い合わせとは別に数える(片方の問いで、もう片方を捨てない)。
 *       網を見つけるのに端末ごとに接続を調べる(在庫の数の問い合わせと同じ判定と、その重さ —— {@code ServerStock} の注記)
 *       ので、下限を長めに取る。</li>
 *   <li>網の中身は、網ごとに {@link #SNAPSHOT_MS} の間は作り置きを使い回す(同じ網を見る人が何人いても、写しを取るのは
 *       1 回)。AE2 は集計を引いたときに作り直すことがあり、そのときの重さは端末を開いている人の 1 tick 分と同じ程度
 *       ({@code ServerStock} の注記)。</li>
 *   <li>網は区画({@link ListParts#SECTIONS})に分けて印を作り、作り置きを作り直すときも、印の変わらない区画は前の分け方を
 *       使い回す(書き出しは変わった区画の品だけ)。画面へも、画面が持つ印と違う区画だけを送る。数は
 *       {@link NetworkLists#CAP} で頭打ちにしてから印を作るので、在庫の数が頭打ちの線の上で動いても送り直さない。</li>
 * </ul>
 *
 * <p>⚠ 1 つの問いの答えで例外が出ても(端末・倉庫の作りの違うアドオンなど)、その問いだけを捨てる(ログは 1 回)。
 * 通信の機能ごと FAILED にすると、在庫の数のバッジまで再起動まで消えるため。
 *
 * @param <N> 網(AE2 の {@code IGrid}、Refined Storage の {@code Network})。同じ網は同じ実体で渡す
 */
public final class NetworkListServer<N> {
    /** 1 人あたりの問いの間隔の下限(時刻で数える)。 */
    public static final long MIN_INTERVAL_MS = 4000;
    /** 網の中身の作り置きを使い回す時間(問いの間隔の下限に揃える)。 */
    public static final long SNAPSHOT_MS = MIN_INTERVAL_MS;

    private static final Logger LOGGER = LoggerFactory.getLogger("gomacraft_utility");

    /** 区画分けと書き出しの糸(全部の仕組みで 1 本)。 */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gomacraft_utility network lists");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /**
     * 網の中身の作り置き。区画ごとの印と、送る分け方。
     *
     * @param encoded 作るときに送る大きさを測った(書き出した)品の数(測りの試験が読む)
     */
    public record Snapshot(long at, long[] hashes, List<List<List<NetworkListChannel.Entry>>> parts, boolean truncated,
            int encoded) {
    }

    /** 1 つの網の作り置きの置き場(主の糸が作り、別の糸が中身を入れる)。 */
    private static final class Slot {
        final int id;
        volatile Snapshot snapshot;
        /** 主の糸が最後に写しを取った時刻(作り直しを 1 本までにする)。 */
        long copiedAt = Long.MIN_VALUE / 2;

        Slot(int id) {
            this.id = id;
        }
    }

    private record Rebuild(Slot slot, List<NetworkListChannel.Entry> copy) {
    }

    private final NetworkListChannel channel;
    private final String name;
    private final Map<ServerPlayer, Long> lastMs = new WeakHashMap<>();
    /** 網 → 置き場(網の実体で引く。網が消えれば外れる)。主の糸だけが触る。 */
    private final Map<N, Slot> slots = new WeakHashMap<>();
    private int nextId = 1;
    private final AtomicBoolean loggedTruncation = new AtomicBoolean();
    private final AtomicBoolean loggedFailure = new AtomicBoolean();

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

    private void logFailure(Throwable e) {
        if (loggedFailure.compareAndSet(false, true)) {
            LOGGER.warn("gomacraft_utility: {} の網の一覧を作れないので、その問いには答えない(以後は書かない)", name, e);
        }
    }

    /**
     * 問いに答える(主の糸で呼ぶ)。
     *
     * @param networks その人の端末が今つながる網(仕組みの側が、端末の Mod 自身の判定で見つける)
     * @param contents 網の中身の写し(在庫が 1 以上の品。数は頭打ちにしなくてよい)
     */
    public void handle(ServerPlayer player, NetworkListChannel.Query query, Function<ServerPlayer, List<N>> networks,
            Function<N, List<NetworkListChannel.Entry>> contents) {
        try {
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
            List<Slot> answer = new ArrayList<>();
            List<Rebuild> rebuilds = new ArrayList<>();
            for (N network : distinct(networks.apply(player))) {
                if (answer.size() >= NetworkListState.MAX_NETWORKS) {
                    break;
                }
                Slot slot = slots.get(network);
                if (slot == null) {
                    slot = new Slot(nextId++);
                    slots.put(network, slot);
                }
                if (now - slot.copiedAt >= SNAPSHOT_MS || now < slot.copiedAt) {
                    slot.copiedAt = now;
                    rebuilds.add(new Rebuild(slot, contents.apply(network)));
                }
                answer.add(slot);
            }
            RegistryAccess registries = player.registryAccess();
            MinecraftServer server = player.getServer();
            WORKER.execute(() -> {
                try {
                    for (Rebuild r : rebuilds) {
                        Snapshot made = build(r.copy(), registries, r.slot().snapshot, now);
                        if (made.truncated() && loggedTruncation.compareAndSet(false, true)) {
                            LOGGER.warn("gomacraft_utility: {} の網の品が {} を越えたので、作れるものの判定には越えた分を"
                                    + "数えない(以後は書かない)", name, NetworkListState.MAX_ENTRIES);
                        }
                        r.slot().snapshot = made;
                    }
                    List<CustomPacketPayload> payloads = payloads(answer, held);
                    if (server != null) {
                        server.execute(() -> send(player, payloads));
                    }
                } catch (RuntimeException e) {
                    logFailure(e);
                }
            });
        } catch (RuntimeException e) {
            logFailure(e);
        }
    }

    private void send(ServerPlayer player, List<CustomPacketPayload> payloads) {
        try {
            if (player.hasDisconnected()) {
                return;
            }
            for (CustomPacketPayload payload : payloads) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        } catch (RuntimeException e) {
            logFailure(e);
        }
    }

    /** 答えの payload を組む(別の糸で)。区画は、画面が持つ印と違うものだけを送る。 */
    private List<CustomPacketPayload> payloads(List<Slot> answer, Map<Integer, List<Long>> held) {
        List<CustomPacketPayload> out = new ArrayList<>();
        List<NetworkListState.Held> current = new ArrayList<>();
        for (Slot slot : answer) {
            Snapshot snapshot = slot.snapshot;
            if (snapshot == null) {
                // 作れなかった網(写しが空のまま例外になった等)は答えに載せない
                continue;
            }
            List<Long> have = held.get(slot.id);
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
                    out.add(new NetworkListChannel.Part(channel.part, slot.id, s, hash, true, List.of()));
                }
                for (int i = 0; i < parts.size(); i++) {
                    out.add(new NetworkListChannel.Part(channel.part, slot.id, s, hash, i == 0, parts.get(i)));
                }
            }
            current.add(new NetworkListState.Held(slot.id, hashes));
        }
        out.add(new NetworkListChannel.Done(channel.done, current));
        return out;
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

    /** 品の並び(品の上限を越えた網で、どの品を入れるかを並びに依らず決める)。 */
    private static final Comparator<NetworkListChannel.Entry> ORDER =
            Comparator.comparingInt(NetworkListChannel.Entry::itemId).thenComparingInt(NetworkListChannel.Entry::keyHash);

    /**
     * 網の中身の写しから作り置きを作る(別の糸で。自己検査が重さを測るためにも呼ぶ)。{@code previous} と印の同じ区画は、
     * 前の分け方を使い回す(書き出さない)。
     */
    public static Snapshot build(List<NetworkListChannel.Entry> copy, RegistryAccess registries, Snapshot previous,
            long now) {
        List<NetworkListChannel.Entry> entries = copy;
        if (entries.size() > NetworkListState.MAX_ENTRIES) {
            // 上限を越えた網: 入れる品を並びで決める(写しの並びは倉庫の都合で変わる)
            entries = new ArrayList<>(copy);
            entries.sort(ORDER);
        }
        ListParts.Sections<NetworkListChannel.Entry> sections = ListParts.sections(entries,
                NetworkListChannel.Entry::itemId,
                e -> ((long) e.keyHash() << 32) ^ ((long) e.itemId() << 8) ^ e.amount());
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
