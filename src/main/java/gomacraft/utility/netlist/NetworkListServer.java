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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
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
 * <p>⚠ 例外は閉じ込める(端末・倉庫の作りの違うアドオンなど)。1 つの網を写せない・作り直せないときは、その網だけを
 * 答えに載せない(画面はその網を捨て、少なく数える側に倒れる。古い作り置きで答え続けない)。問いの全体で出たときは、その
 * 問いだけを捨てる。ログは場所ごとに、最初の 1 回と、その後は間を空けて件数を書く({@link FailureLog})。通信の機能ごと
 * FAILED にすると、在庫の数のバッジまで再起動まで消えるため。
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
    static final class Slot {
        final int id;
        /** 作り置き(作り直しに失敗したら null。答えに載せず、画面はその網を捨てる)。 */
        volatile Snapshot snapshot;
        /** 作り直しが別の糸の列に在るか(その間は写しを取らない —— 作り直しを網ごとに 1 本までにする)。 */
        volatile boolean queued;
        /** 主の糸が最後に写しを取れた時刻。 */
        long copiedAt = Long.MIN_VALUE / 2;

        Slot(int id) {
            this.id = id;
        }
    }

    record Rebuild(Slot slot, List<NetworkListChannel.Entry> copy) {
    }

    /**
     * 失敗のログ(場所ごとに 1 つ)。最初の 1 回は例外ごと書き、その後は {@link #REPEAT_MS} に 1 回まで、間の件数を 1 行で
     * 書く(問いのたびに書かず、続いていることは分かるように)。
     */
    static final class FailureLog {
        static final long REPEAT_MS = 10 * 60 * 1000;
        private final String what;
        private long count;
        private long loggedAt = Long.MIN_VALUE / 2;
        private boolean first = true;

        FailureLog(String what) {
            this.what = what;
        }

        synchronized void failed(Throwable e, long now) {
            count++;
            if (first) {
                first = false;
                loggedAt = now;
                count = 0;
                LOGGER.warn("gomacraft_utility: {}(続く分は {} 分に 1 回、件数だけを書く)", what, REPEAT_MS / 60_000, e);
            } else if (now - loggedAt >= REPEAT_MS) {
                LOGGER.warn("gomacraft_utility: {}: この {} 分に {} 件(最後: {})", what, (now - loggedAt) / 60_000, count,
                        String.valueOf(e));
                loggedAt = now;
                count = 0;
            }
        }
    }

    private final NetworkListChannel channel;
    private final String name;
    private final Map<ServerPlayer, Long> lastMs = new WeakHashMap<>();
    /** 網 → 置き場(網の実体で引く。網が消えれば外れる)。主の糸だけが触る。 */
    private final Map<N, Slot> slots = new WeakHashMap<>();
    private int nextId = 1;
    private final AtomicBoolean loggedTruncation = new AtomicBoolean();
    private final FailureLog handleFailures;
    private final FailureLog copyFailures;
    private final FailureLog buildFailures;
    private final FailureLog sendFailures;

    /** @param name ログに出す仕組みの名前 */
    public NetworkListServer(NetworkListChannel channel, String name) {
        this.channel = channel;
        this.name = name;
        handleFailures = new FailureLog(name + " の網の一覧の問いに答えられない(その問いを捨てる)");
        copyFailures = new FailureLog(name + " の網の中身を写せない(その網を答えに載せない)");
        buildFailures = new FailureLog(name + " の網の一覧を作れない(その網の作り置きを捨てる)");
        sendFailures = new FailureLog(name + " の網の一覧を送れない(その答えを捨てる)");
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
            boolean submitted = false;
            try {
                collect(player, networks, contents, now, answer, rebuilds);
                RegistryAccess registries = player.registryAccess();
                MinecraftServer server = player.getServer();
                WORKER.execute(() -> {
                    rebuildAll(rebuilds, r -> copy -> build(copy, registries, r.slot().snapshot, now), buildFailures,
                            now);
                    for (Rebuild r : rebuilds) {
                        Snapshot made = r.slot().snapshot;
                        if (made != null && made.truncated() && loggedTruncation.compareAndSet(false, true)) {
                            LOGGER.warn("gomacraft_utility: {} の網の品が {} を越えたので、作れるものの判定には越えた分を"
                                    + "数えない(以後は書かない)", name, NetworkListState.MAX_ENTRIES);
                        }
                    }
                    try {
                        List<CustomPacketPayload> payloads = payloads(answer, held);
                        if (server != null) {
                            server.execute(() -> send(player, payloads));
                        }
                    } catch (RuntimeException e) {
                        handleFailures.failed(e, System.currentTimeMillis());
                    }
                });
                submitted = true;
            } finally {
                if (!submitted) {
                    // 別の糸へ渡す前に抜けた(RuntimeException でない例外も): 立てた印を戻し、次の問いで写し直させる
                    release(rebuilds);
                }
            }
        } catch (RuntimeException e) {
            handleFailures.failed(e, System.currentTimeMillis());
        }
    }

    /**
     * 答える網を集め、作り直す網の写しを取る(主の糸で)。写しを取った網には「列に在る」の印を立てる(呼び手は、別の糸へ
     * 渡せなかったら {@link #release} で戻す)。
     */
    private void collect(ServerPlayer player, Function<ServerPlayer, List<N>> networks,
            Function<N, List<NetworkListChannel.Entry>> contents, long now, List<Slot> answer, List<Rebuild> rebuilds) {
        for (N network : distinct(networks.apply(player))) {
            if (answer.size() >= NetworkListState.MAX_NETWORKS) {
                break;
            }
            Slot slot = slots.get(network);
            if (slot == null) {
                slot = new Slot(nextId++);
                slots.put(network, slot);
            }
            if (!slot.queued && (now - slot.copiedAt >= SNAPSHOT_MS || now < slot.copiedAt)) {
                List<NetworkListChannel.Entry> copy;
                try {
                    copy = contents.apply(network);
                } catch (RuntimeException e) {
                    // その網だけ飛ばす(答えに載せないので、画面はその網を捨てる)。写せた時刻は進めない(次の問いで
                    // 写し直す。古い作り置きで答え続けない)
                    copyFailures.failed(e, now);
                    slot.snapshot = null;
                    continue;
                }
                slot.copiedAt = now;
                slot.queued = true;
                rebuilds.add(new Rebuild(slot, copy));
            }
            answer.add(slot);
        }
    }

    /** 渡せなかった作り直しの印を戻す(写せた時刻も戻し、次の問いで写し直させる)。 */
    static void release(List<Rebuild> rebuilds) {
        for (Rebuild r : rebuilds) {
            r.slot().queued = false;
            r.slot().copiedAt = Long.MIN_VALUE / 2;
        }
    }

    /**
     * 列の作り直しを全部回す(別の糸で)。⚠ 途中で RuntimeException でない例外(Error など)が出ても、残りの網の印を必ず
     * 戻す(戻さないと、その網の写しが二度と取られない)。終わらなかった網は作り置きを捨てる(古い作り置きで答えない)。
     * 例外はそのまま投げ直す。
     */
    static void rebuildAll(List<Rebuild> rebuilds,
            Function<Rebuild, Function<List<NetworkListChannel.Entry>, Snapshot>> build, FailureLog failures, long now) {
        int done = 0;
        try {
            for (Rebuild r : rebuilds) {
                rebuild(r, build.apply(r), failures, now);
                done++;
            }
        } finally {
            for (int i = done; i < rebuilds.size(); i++) {
                Slot slot = rebuilds.get(i).slot();
                slot.snapshot = null;
                slot.queued = false;
            }
        }
    }

    /**
     * 1 つの網を作り直す(別の糸で)。失敗したら、その網の作り置きを捨てる(答えに載せないので、画面はその網を捨て、
     * 少なく数える側に倒れる。古い作り置きで答え続けない)。ほかの網の作り直しは続ける。
     */
    static void rebuild(Rebuild r, Function<List<NetworkListChannel.Entry>, Snapshot> build, FailureLog failures,
            long now) {
        try {
            r.slot().snapshot = build.apply(r.copy());
        } catch (RuntimeException e) {
            r.slot().snapshot = null;
            failures.failed(e, now);
        } finally {
            r.slot().queued = false;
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
            sendFailures.failed(e, System.currentTimeMillis());
        }
    }

    /** 答えの payload を組む(別の糸で)。区画は、画面が持つ印と違うものだけを送る。 */
    private List<CustomPacketPayload> payloads(List<Slot> answer, Map<Integer, List<Long>> held) {
        List<CustomPacketPayload> out = new ArrayList<>();
        List<NetworkListState.Held> current = new ArrayList<>();
        for (Slot slot : answer) {
            Snapshot snapshot = slot.snapshot;
            if (snapshot == null) {
                // 写せなかった・作り直しに失敗した網は答えに載せない(画面はその網を捨てる)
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

    /** 仕組みの数え表の 1 行の読み方(写すときに使う)。品でない行・在庫が 0 の行は {@code item} が null を返す。 */
    public interface RowReader<T> {
        Item item(T row);

        DataComponentPatch components(T row);

        long amount(T row);

        /** 品と成分の印(仕組みの鍵が控えていれば、その値)。 */
        int keyHash(T row);
    }

    /**
     * 網の数え表の写しを取る(主の糸で。仕組みの側の {@code contents} が呼ぶ)。品の番号は 1 回だけ引く。品の上限を越える
     * 網は {@link ListParts#cutoff} の線で打ち切る(写す量も上限までにする。1 回目に品の番号だけを数え、2 回目に写す)。
     *
     * @param size 数え表の行の数(越えるかの見積もり。品でない行を含んでよい)
     */
    public static <T> List<NetworkListChannel.Entry> copy(Iterable<T> rows, int size, RowReader<T> reader) {
        int max = NetworkListState.MAX_ENTRIES;
        if (size <= max) {
            List<NetworkListChannel.Entry> out = new ArrayList<>(size);
            for (T row : rows) {
                Item item = reader.item(row);
                if (item != null) {
                    out.add(entry(reader, row, item, BuiltInRegistries.ITEM.getId(item)));
                }
            }
            return out;
        }
        int[] ids = new int[size];
        int n = 0;
        for (T row : rows) {
            Item item = reader.item(row);
            if (item != null && n < ids.length) {
                ids[n++] = BuiltInRegistries.ITEM.getId(item);
            }
        }
        int cutoff = ListParts.cutoff(ids, n, max);
        List<NetworkListChannel.Entry> out = new ArrayList<>(Math.min(n, max));
        int i = 0;
        for (T row : rows) {
            Item item = reader.item(row);
            if (item == null || i >= n) {
                continue;
            }
            int id = ids[i++];
            if (id < cutoff) {
                out.add(entry(reader, row, item, id));
            }
        }
        return out;
    }

    private static <T> NetworkListChannel.Entry entry(RowReader<T> reader, T row, Item item, int id) {
        return new NetworkListChannel.Entry(item, reader.components(row),
                (int) Math.min(reader.amount(row), NetworkLists.CAP), id, reader.keyHash(row));
    }

    /**
     * 網の中身の写しから作り置きを作る(別の糸で。自己検査が重さを測るためにも呼ぶ)。{@code previous} と印の同じ区画は、
     * 前の分け方を使い回す(書き出さない)。
     */
    public static Snapshot build(List<NetworkListChannel.Entry> entries, RegistryAccess registries, Snapshot previous,
            long now) {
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
