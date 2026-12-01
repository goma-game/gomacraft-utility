package gomacraft.utility.emiae;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * サーバへ問い合わせた在庫数の写し(Minecraft に依らない。試験はここを見る)。
 *
 * <ul>
 *   <li>{@link #get}: 知っている数を返す(古くても返す。数が点滅しないように)。知らない・古い品は「問う品」に溜める。
 *       ただし返事を待っている品は溜めない(同じ品を 1 周期に 2 回送らない)。</li>
 *   <li>{@link #prefetch}: 今は見えていないが、すぐ見えそうな品(前後のページ)を、数を出せないものだけ「先読みの品」に溜める。
 *       先読みは問う品の後ろに、1 回の上限の半分までの余りで載せる。</li>
 *   <li>{@link #takeDue}: 送る間隔が来ていれば、溜まった品を上限まで取り出し、返事を待つ品として時刻と一緒に覚える。
 *       間隔は 2 つ(#107): まだ数を出せない品が見えていれば短い {@code newKeyIntervalMs}、数を出している品の問い直しと
 *       先読みだけなら {@code sendIntervalMs}。⚠ 返事の待ちには期限を付ける(古いサーバは間隔の下限を割った問いを黙って
 *       捨てるので、期限が無いと宙に浮く)。</li>
 *   <li>{@link #unreachable}: サーバが届かないと答えたら、数を消し、しばらく問わない。</li>
 * </ul>
 *
 * <p>溜めた品は、最後に求められた時刻を持つ。{@link #DEMAND_WINDOW_MS} より前から求められていない品(ページを送って
 * 見えなくなった品)は送らずに捨てる。送るときは、最後に求められたのが新しい品から並べる(今見えているページの品が、
 * 通り過ぎたページの品の後ろで待たないように)。
 *
 * @param <K> 品の鍵
 */
public final class RemoteStockCache<K> {
    private record Known(StockIndex.Stock stock, long at) {
    }

    /**
     * 溜めた品を、最後に求められてからこの間だけ覚える(描画は毎フレーム求めるので、見えている品は外れない)。
     * ⚠ 短いほうの送る間隔より短くする(長いと、通り過ぎたページの品が「まだ数を出せない品」として短い間隔の送りを
     * 起こし続ける。{@code QueryGateTest} が固定する)。
     */
    static final long DEMAND_WINDOW_MS = 1000;

    private final long ttlMs;
    private final long sendIntervalMs;
    private final long newKeyIntervalMs;
    private final long unreachableBackoffMs;
    private final long replyTimeoutMs;
    private final int maxKeys;
    private final Map<K, Known> known = new HashMap<>();
    /** 見えていて問う品 → 最後に求められた時刻。 */
    private final Map<K, Long> wanted = new LinkedHashMap<>();
    /** 先読みの品 → 最後に求められた時刻。 */
    private final Map<K, Long> ahead = new LinkedHashMap<>();
    /** 送って返事を待っている品 → 送った時刻。 */
    private final Map<K, Long> inFlight = new HashMap<>();
    private long lastSent = Long.MIN_VALUE / 2;
    private long quietUntil = Long.MIN_VALUE / 2;
    /** サーバが最後に「届かない」と答えたか(届く答えが来たら戻す)。 */
    private boolean unreachable;
    /**
     * 返事が来ないまま期限を過ぎた回数(品ごと。答えが来たら消す)。サーバの答える機能が止まった・品の鍵を読めない、のように
     * 問い直しても答えが来ない品を、{@link #answered} で「答え済み(数は無い)」と数えるため。
     */
    private final Map<K, Integer> timeouts = new HashMap<>();

    /** 返事が来ないまま期限を過ぎた回数がこれに達したら、答え済み(数は無い)と数える。 */
    static final int TIMEOUTS_AS_ANSWERED = 2;

    /**
     * @param sendIntervalMs   数を出している品の問い直しと先読みの送る間隔
     * @param newKeyIntervalMs まだ数を出せない品が見えているときの送る間隔(サーバの下限より長く)
     * @param replyTimeoutMs   返事を待つ期限。これを過ぎた品は、また問う品に戻れる
     */
    public RemoteStockCache(long ttlMs, long sendIntervalMs, long newKeyIntervalMs, long unreachableBackoffMs,
            long replyTimeoutMs, int maxKeys) {
        if (newKeyIntervalMs > sendIntervalMs) {
            throw new IllegalArgumentException("newKeyIntervalMs は sendIntervalMs 以下にする");
        }
        this.ttlMs = ttlMs;
        this.sendIntervalMs = sendIntervalMs;
        this.newKeyIntervalMs = newKeyIntervalMs;
        this.unreachableBackoffMs = unreachableBackoffMs;
        this.replyTimeoutMs = replyTimeoutMs;
        this.maxKeys = maxKeys;
    }

    public StockIndex.Stock get(K key, long now) {
        if (key == null) {
            return null;
        }
        Known k = known.get(key);
        if ((k == null || now - k.at() >= ttlMs) && !waiting(key, now)
                && (wanted.containsKey(key) || wanted.size() < maxKeys * 4)) {
            wanted.put(key, now);
            ahead.remove(key);
        }
        if (k == null || (k.stock().stored() <= 0 && !k.stock().craftable())) {
            return null;
        }
        // 古い数は寿命の間は出し続けるが、寿命の STALE_FACTOR 倍を過ぎたら出さない(サーバが答えなくなったのに、
        // 古い数が出続けないように)
        if (!showable(k, now)) {
            return null;
        }
        return k.stock();
    }

    /**
     * すぐ見えそうな品(前後のページ)を先読みに溜める。出せる答えを知っている品は溜めない(見えたら古い数をすぐ出し、
     * そこから問い直す)。
     */
    public void prefetch(K key, long now) {
        if (key == null || wanted.containsKey(key)) {
            return;
        }
        Known k = known.get(key);
        if ((k != null && showable(k, now)) || waiting(key, now)) {
            return;
        }
        if (ahead.containsKey(key) || ahead.size() < maxKeys * 4) {
            ahead.put(key, now);
        }
    }

    private boolean showable(Known k, long now) {
        return now - k.at() < ttlMs * STALE_FACTOR;
    }

    /** 古い数を出し続ける上限(寿命の何倍まで)。 */
    static final int STALE_FACTOR = 3;

    /**
     * {@link #takeDue} で取り出したが送らなかった品を、問う品へ戻す(送れる大きさに収まらなかった分)。返事の待ちからも外す。
     */
    public void putBack(List<K> keys) {
        for (K key : keys) {
            Long sent = inFlight.remove(key);
            wanted.put(key, sent == null ? lastSent : sent);
        }
    }

    private boolean waiting(K key, long now) {
        Long sent = inFlight.get(key);
        if (sent == null) {
            return false;
        }
        if (now - sent >= replyTimeoutMs) {
            inFlight.remove(key);
            // 上限は新しい品を足すときだけ見る(既に数えている品は、表が埋まっても数え続ける)
            if (timeouts.containsKey(key) || timeouts.size() < maxKeys * 64) {
                timeouts.merge(key, 1, Integer::sum);
            }
            return false;
        }
        return true;
    }

    public List<K> takeDue(long now) {
        long since = now - lastSent;
        // 短いほうの間隔の内は、溜めた品を見るまでもなく送らない(毎フレーム呼ばれるので、ここを軽くする)。
        // 時計が戻った(since < 0)ときは待たない(待つと戻った分だけ止まる)
        if (now < quietUntil || (since >= 0 && since < newKeyIntervalMs)) {
            return List.of();
        }
        forgetUnseen(wanted, now);
        forgetUnseen(ahead, now);
        if (wanted.isEmpty() && ahead.isEmpty()) {
            return List.of();
        }
        boolean due = since < 0 || since >= sendIntervalMs || anyNew(now);
        if (!due) {
            return List.of();
        }
        List<K> keys = new ArrayList<>(Math.min(wanted.size() + ahead.size(), maxKeys));
        drain(wanted, keys, maxKeys, now);
        // 先読みは 1 回の上限の半分まで(サーバが問いを預かって重ねるとき、新しい問いの先読みが、預かった問いの
        // 見えている品を押し出さないように)
        drain(ahead, keys, maxKeys / 2, now);
        lastSent = now;
        if (inFlight.size() > maxKeys * 16) {
            // 返事が来ないまま溜まった分(期限で外れるはずだが、念のため)
            inFlight.clear();
        }
        return keys;
    }

    /** 見えている問う品に、まだ数を出せない品(知らない・古すぎる)があるか。 */
    private boolean anyNew(long now) {
        for (K key : wanted.keySet()) {
            Known k = known.get(key);
            if (k == null || !showable(k, now)) {
                return true;
            }
        }
        return false;
    }

    private void forgetUnseen(Map<K, Long> queue, long now) {
        queue.values().removeIf(seen -> now - seen > DEMAND_WINDOW_MS);
    }

    /** 最後に求められたのが新しい順に、{@code limit} まで取り出す(同じ時刻なら溜めた順)。 */
    private void drain(Map<K, Long> queue, List<K> keys, int limit, long now) {
        if (keys.size() >= limit || queue.isEmpty()) {
            return;
        }
        List<Map.Entry<K, Long>> order = new ArrayList<>(queue.entrySet());
        order.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (Map.Entry<K, Long> e : order) {
            if (keys.size() >= limit) {
                break;
            }
            K key = e.getKey();
            queue.remove(key);
            keys.add(key);
            inFlight.put(key, now);
        }
    }

    public void put(K key, StockIndex.Stock stock, long now) {
        unreachable = false;
        inFlight.remove(key);
        timeouts.remove(key);
        known.put(key, new Known(stock, now));
        if (known.size() > maxKeys * 64) {
            // 長く遊ぶと見た品が溜まる。まず、もう出さない古さの答えを捨てる(出している数は消さない)。それでも
            // 溢れるときだけ全部捨てて問い直す
            known.values().removeIf(k -> now - k.at() >= ttlMs * STALE_FACTOR);
            if (known.size() > maxKeys * 64) {
                known.clear();
            }
        }
    }

    public void unreachable(long now) {
        known.clear();
        wanted.clear();
        ahead.clear();
        inFlight.clear();
        timeouts.clear();
        quietUntil = now + unreachableBackoffMs;
        unreachable = true;
    }

    /**
     * 待っても {@link #get} の答えが変わらないか: サーバが届かないと答えた(届く答えが来るまで)か、その品の答えを
     * {@link #get} が出す古さの内に知っているか、問い直しても返事が来ないまま {@link #TIMEOUTS_AS_ANSWERED} 回、期限を
     * 過ぎた(サーバの答える機能が止まった・品の鍵を読めない。待ち続けると、ほかの仕組みの数まで出ない)。
     */
    public boolean answered(K key, long now) {
        if (unreachable) {
            return true;
        }
        Known k = known.get(key);
        if (k != null && showable(k, now)) {
            return true;
        }
        Integer missed = timeouts.get(key);
        return missed != null && missed >= TIMEOUTS_AS_ANSWERED;
    }

    /**
     * 手持ちの品の組(端末を探す欄 —— 持ち物・Curios の枠 —— にある品の種類)の印を渡す。フレームごとに呼んでよい。
     * 印が前と変わったら(端末を手に入れた・持ち替えた・手放した)、次の送りを待たせない:
     * <ul>
     *   <li>サーバが届かないと答えた後の、問わない間({@code unreachableBackoffMs})を解く。端末を持たないうちに問うと
     *       届かないと答えが来て、その後に端末を手に入れても、この間が明けるまで数が出なかった。</li>
     *   <li>出している数は出したまま、問い直しの順へ回す(届く網が替わりうる)。</li>
     * </ul>
     * 送る間隔({@code newKeyIntervalMs}・{@code sendIntervalMs})は崩さない(前に送った時刻は変えない)ので、サーバの
     * 1 人あたりの下限({@link QueryGate})を割る速さでは送らない。「届かない」の印も、答えが来るまで変えない(待っている
     * あいだに、ほかの仕組みの数を描く順を止めない)。最初の 1 回は印を覚えるだけ。
     */
    public void held(long signature, long now) {
        if (heldKnown && signature == heldSignature) {
            return;
        }
        boolean first = !heldKnown;
        heldKnown = true;
        heldSignature = signature;
        if (first) {
            return;
        }
        quietUntil = Long.MIN_VALUE / 2;
        known.replaceAll((key, k) -> now - k.at() < ttlMs ? new Known(k.stock(), now - ttlMs) : k);
    }

    private boolean heldKnown;
    private long heldSignature;

    public void clear() {
        heldKnown = false;
        known.clear();
        wanted.clear();
        ahead.clear();
        inFlight.clear();
        timeouts.clear();
        lastSent = Long.MIN_VALUE / 2;
        quietUntil = Long.MIN_VALUE / 2;
        unreachable = false;
    }
}
