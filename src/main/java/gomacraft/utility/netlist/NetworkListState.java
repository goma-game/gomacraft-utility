package gomacraft.utility.netlist;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 画面の側: 1 つの仕組み(AE2 か Refined Storage)について、サーバから受け取ったネットワークごとの在庫の一覧(Minecraft に
 * 依らない。試験はここを見る)。
 *
 * <p>受け取り方: 画面が問う({@link #due} → {@link #sent})と、サーバは中身が変わった区画({@link ListParts#SECTIONS})の
 * 一覧を分けて送り({@link #part})、最後に「今つながる網と、その区画ごとの印」を送る({@link #done})。{@code done} で、
 * そろった区画だけを入れ替える(途中までしか届かなかった区画は使わず、持っていないと次の問いで名乗る)。中身の変わらない
 * 区画は、画面が持つ印をサーバが見て、送り直さない。
 *
 * <p>捨てる条件:
 * <ul>
 *   <li>サーバが「つながる網が無い」と答えた(端末を持っていない・範囲の外・電力切れ): その場で全部。</li>
 *   <li>網がつながらなくなった({@code done} に載らない): その網だけ。</li>
 *   <li>問いに返事が来ないまま {@link #REPLY_TIMEOUT_MS} を過ぎた(サーバの答える機能が止まった・間隔の下限で捨てられ
 *       続ける): 全部。</li>
 *   <li>最後の答えから {@link #MAX_AGE_MS} を過ぎた(EMI の画面を長く閉じていた): 使わない(印は持ち続け、画面を開き直すと
 *       すぐ問い直す。中身が同じなら送り直させない)。</li>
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
    /** 1 つの網の品の上限(サーバの上限。画面は区画ごとにこれで抑える)。 */
    public static final int MAX_ENTRIES = 32_768;
    /** 受け取る網の数の上限(サーバの上限と同じ)。 */
    public static final int MAX_NETWORKS = 8;

    /**
     * 網の番号と、その区画ごとの印({@link ListParts#SECTIONS} 個。品の無い区画は {@link ListParts#EMPTY}、画面が持って
     * いない区画は {@link ListParts#MISSING})。
     */
    public record Held(int network, List<Long> sections) {
    }

    private record Section<K>(long hash, Map<K, Long> amounts) {
    }

    /** 1 つの網: 区画ごとの印と中身(品の無い区画・持っていない区画は中身が null)。 */
    private record Network<K>(long[] hashes, List<Section<K>> sections) {
    }

    private final Map<Integer, Network<K>> networks = new LinkedHashMap<>();
    /** 受け取り中の区画(網の番号 × 区画の数 + 区画 → 中身)。 */
    private final Map<Long, Section<K>> pending = new HashMap<>();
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

    /** 問いに添える、今持っている網と区画ごとの印(中身の変わらない区画を送り直させないため)。 */
    public List<Held> held() {
        List<Held> out = new ArrayList<>(networks.size());
        for (Map.Entry<Integer, Network<K>> e : networks.entrySet()) {
            List<Long> hashes = new ArrayList<>(ListParts.SECTIONS);
            for (long h : e.getValue().hashes()) {
                hashes.add(h);
            }
            out.add(new Held(e.getKey(), hashes));
        }
        return out;
    }

    private static long slot(int network, int section) {
        return (long) network * ListParts.SECTIONS + section;
    }

    /**
     * 一覧の一部を受け取る。{@code first} で、その区画の受け取りをやり直す。頭({@code first})を受け取っていない続きは
     * 捨てる(途中で {@link #clear} した後の残りを、そろった一覧と取り違えない)。品の数が {@link #MAX_ENTRIES} を越えた
     * 分と、網の数が {@link #MAX_NETWORKS} を越えた分は捨てる。
     */
    public void part(int network, int section, long hash, boolean first, Map<K, Long> entries) {
        if (section < 0 || section >= ListParts.SECTIONS) {
            return;
        }
        long slot = slot(network, section);
        Section<K> p = pending.get(slot);
        if (!first && (p == null || p.hash() != hash)) {
            return;
        }
        if (first) {
            if (p == null && pending.size() >= MAX_NETWORKS * ListParts.SECTIONS) {
                return;
            }
            p = new Section<>(hash, new HashMap<>());
            pending.put(slot, p);
        }
        for (Map.Entry<K, Long> e : entries.entrySet()) {
            if (p.amounts().size() >= MAX_ENTRIES && !p.amounts().containsKey(e.getKey())) {
                break;
            }
            p.amounts().merge(e.getKey(), e.getValue(), Math::max);
        }
    }

    /**
     * 答えの締め。{@code current} は今つながる網と区画ごとの印(空なら、つながる網が無い)。区画ごとに、受け取りがそろった
     * ({@link #part} の印が合う)区画と、前から同じ印で持っている区画だけを残す。そろわなかった区画は持っていない
     * ({@link ListParts#MISSING})と記し、次の問いで送り直させる。
     *
     * @return 数える中身が変わったか
     */
    public boolean done(List<Held> current, long now) {
        Map<Integer, Network<K>> next = new LinkedHashMap<>();
        for (Held h : current) {
            if (next.size() >= MAX_NETWORKS) {
                break;
            }
            if (h.sections().size() != ListParts.SECTIONS) {
                continue;
            }
            Network<K> have = networks.get(h.network());
            long[] hashes = new long[ListParts.SECTIONS];
            List<Section<K>> sections = new ArrayList<>(ListParts.SECTIONS);
            // 網全体でも品の上限を持つ(区画ごとの上限だけだと、区画の数の倍まで受けてしまう)
            int total = 0;
            for (int s = 0; s < ListParts.SECTIONS; s++) {
                long hash = h.sections().get(s);
                Section<K> p = pending.get(slot(h.network(), s));
                Section<K> old = have == null ? null : have.sections().get(s);
                Section<K> use = null;
                if (hash == ListParts.EMPTY) {
                    hashes[s] = ListParts.EMPTY;
                } else if (p != null && p.hash() == hash) {
                    use = p;
                } else if (old != null && old.hash() == hash) {
                    use = old;
                }
                if (use != null && total + use.amounts().size() > MAX_ENTRIES) {
                    use = null;
                }
                if (use != null) {
                    hashes[s] = hash;
                    total += use.amounts().size();
                } else if (hash != ListParts.EMPTY) {
                    hashes[s] = ListParts.MISSING;
                }
                sections.add(use);
            }
            next.put(h.network(), new Network<>(hashes, sections));
        }
        pending.clear();
        lastDone = now;
        awaitingSince = null;
        boolean changed = !sameContents(next);
        networks.clear();
        networks.putAll(next);
        if (changed) {
            version++;
        }
        return changed;
    }

    private boolean sameContents(Map<Integer, Network<K>> next) {
        if (!next.keySet().equals(networks.keySet())) {
            return false;
        }
        for (Map.Entry<Integer, Network<K>> e : next.entrySet()) {
            Network<K> old = networks.get(e.getKey());
            for (int s = 0; s < ListParts.SECTIONS; s++) {
                if (old.sections().get(s) != e.getValue().sections().get(s)) {
                    return false;
                }
            }
            if (!Arrays.equals(old.hashes(), e.getValue().hashes())) {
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

    /** 数える網の中身(網ごとに区画を合わせた表。順は受け取った順)。 */
    public List<Map<K, Long>> networks() {
        List<Map<K, Long>> out = new ArrayList<>(networks.size());
        for (Network<K> n : networks.values()) {
            Map<K, Long> merged = new HashMap<>();
            for (Section<K> s : n.sections()) {
                if (s != null) {
                    merged.putAll(s.amounts());
                }
            }
            out.add(merged);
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
