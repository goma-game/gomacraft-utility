package gomacraft.utility.netlist;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 画面の側: 1 つの仕組み(AE2 か Refined Storage)について、サーバから受け取ったネットワークごとの在庫の一覧(Minecraft に
 * 依らない。試験はここを見る)。
 *
 * <p>受け取り方: 画面が問う({@link #due} → {@link #sent})と、サーバは中身が変わった網の一覧を分けて送り
 * ({@link #part})、最後に「今つながる網と、その中身の印」を送る({@link #done})。{@code done} で、そろった網だけを
 * 入れ替える(途中までしか届かなかった網は使わない)。中身の変わらない網は、画面が持つ印をサーバが見て、送り直さない。
 *
 * <p>捨てる条件:
 * <ul>
 *   <li>サーバが「つながる網が無い」と答えた(端末を持っていない・範囲の外・電力切れ): その場で全部。</li>
 *   <li>網がつながらなくなった({@code done} に載らない): その網だけ。</li>
 *   <li>問いに返事が来ないまま {@link #REPLY_TIMEOUT_MS} を過ぎた(サーバの答える機能が止まった・間隔の下限で捨てられ
 *       続ける): 全部。</li>
 *   <li>最後の答えから {@link #MAX_AGE_MS} を過ぎた(EMI の画面を長く閉じていた): 使わない。画面を開き直すと、すぐ問い
 *       直す。</li>
 *   <li>つながり直し・機能を切った: 呼び手が {@link #clear} を呼ぶ。</li>
 * </ul>
 *
 * @param <K> 品の鍵
 */
public final class NetworkListState<K> {
    /** 問う間隔(EMI の画面が開いている間だけ問う)。サーバの下限 {@code NetworkListServer#MIN_INTERVAL_MS} より長く。 */
    public static final long QUERY_INTERVAL_MS = 5000;
    /** 問いに返事が来ないまま、これを過ぎたら一覧を捨てる(問い 2 回分)。 */
    public static final long REPLY_TIMEOUT_MS = 11_000;
    /** 最後の答えからこれを過ぎた一覧は使わない。 */
    public static final long MAX_AGE_MS = 60_000;
    /** 1 つの網で受け取る品の上限(サーバの上限と同じ。越えた分は捨てる)。 */
    public static final int MAX_ENTRIES = 32_768;
    /** 受け取る網の数の上限(サーバの上限と同じ)。 */
    public static final int MAX_NETWORKS = 8;

    /** 網の番号と、その中身の印。 */
    public record Held(int network, long hash) {
    }

    private record Network<K>(long hash, Map<K, Long> amounts) {
    }

    private final Map<Integer, Network<K>> networks = new LinkedHashMap<>();
    private final Map<Integer, Network<K>> pending = new HashMap<>();
    private long lastSent = Long.MIN_VALUE / 2;
    private long lastDone = Long.MIN_VALUE / 2;
    /** 最後の答えの後に初めて問うた時刻(返事を待っていなければ null)。 */
    private Long awaitingSince;
    /** 数える中身が変わるたびに進む(呼び手が数え直すかを決める)。 */
    private int version;

    public int version() {
        return version;
    }

    /** 問う時か。 */
    public boolean due(long now) {
        return now - lastSent >= QUERY_INTERVAL_MS || now < lastSent;
    }

    /** 問うたことを記す。 */
    public void sent(long now) {
        lastSent = now;
        if (awaitingSince == null) {
            awaitingSince = now;
        }
    }

    /** 問いに添える、今持っている網とその印(中身の変わらない網を送り直させないため)。 */
    public List<Held> held() {
        List<Held> out = new ArrayList<>(networks.size());
        for (Map.Entry<Integer, Network<K>> e : networks.entrySet()) {
            out.add(new Held(e.getKey(), e.getValue().hash()));
        }
        return out;
    }

    /**
     * 一覧の一部を受け取る。{@code first} で、その網の受け取りをやり直す。頭({@code first})を受け取っていない続きは
     * 捨てる(途中で {@link #clear} した後の残りを、そろった一覧と取り違えない)。品の数が {@link #MAX_ENTRIES} を越えた
     * 分と、網の数が {@link #MAX_NETWORKS} を越えた分は捨てる。
     */
    public void part(int network, long hash, boolean first, Map<K, Long> entries) {
        Network<K> p = pending.get(network);
        if (!first && (p == null || p.hash() != hash)) {
            return;
        }
        if (first) {
            if (p == null && pending.size() >= MAX_NETWORKS) {
                return;
            }
            p = new Network<>(hash, new HashMap<>());
            pending.put(network, p);
        }
        for (Map.Entry<K, Long> e : entries.entrySet()) {
            if (p.amounts().size() >= MAX_ENTRIES && !p.amounts().containsKey(e.getKey())) {
                break;
            }
            p.amounts().merge(e.getKey(), e.getValue(), Math::max);
        }
    }

    /**
     * 答えの締め。{@code current} は今つながる網とその中身の印(空なら、つながる網が無い)。載った網のうち、
     * 受け取りがそろった({@link #part} の印が合う)網と、前から同じ印で持っている網だけを残す。
     *
     * @return 数える中身が変わったか
     */
    public boolean done(List<Held> current, long now) {
        Map<Integer, Network<K>> next = new LinkedHashMap<>();
        for (Held h : current) {
            if (next.size() >= MAX_NETWORKS) {
                break;
            }
            Network<K> p = pending.get(h.network());
            Network<K> have = networks.get(h.network());
            if (p != null && p.hash() == h.hash()) {
                next.put(h.network(), p);
            } else if (have != null && have.hash() == h.hash()) {
                next.put(h.network(), have);
            }
            // どちらでもない: 途中までしか届かなかった。次の問いで送り直させる(持っていないので印を添えない)
        }
        pending.clear();
        lastDone = now;
        awaitingSince = null;
        boolean changed = !sameNetworks(next);
        networks.clear();
        networks.putAll(next);
        if (changed) {
            version++;
        }
        return changed;
    }

    private boolean sameNetworks(Map<Integer, Network<K>> next) {
        if (next.size() != networks.size()) {
            return false;
        }
        for (Map.Entry<Integer, Network<K>> e : next.entrySet()) {
            if (networks.get(e.getKey()) != e.getValue()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 今の一覧を数えてよいか。返事が来ないまま {@link #REPLY_TIMEOUT_MS} を過ぎていたら、ここで捨てる。
     */
    public boolean usable(long now) {
        if (awaitingSince != null && now - awaitingSince >= REPLY_TIMEOUT_MS) {
            if (!networks.isEmpty()) {
                version++;
            }
            networks.clear();
            pending.clear();
            awaitingSince = null;
        }
        return !networks.isEmpty() && now - lastDone < MAX_AGE_MS && now >= lastDone;
    }

    /** 数える網の中身(順は受け取った順)。 */
    public Collection<Map<K, Long>> networks() {
        List<Map<K, Long>> out = new ArrayList<>(networks.size());
        for (Network<K> n : networks.values()) {
            out.add(n.amounts());
        }
        return out;
    }

    public void clear() {
        if (!networks.isEmpty()) {
            version++;
        }
        networks.clear();
        pending.clear();
        lastSent = Long.MIN_VALUE / 2;
        lastDone = Long.MIN_VALUE / 2;
        awaitingSince = null;
    }
}
