package gomacraft.utility.emiae;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * サーバの側の、1 人あたりの問い合わせの間隔の下限(Minecraft に依らない。AE2 と Refined Storage で共有。試験はここを見る)。
 *
 * <p>下限を割って届いた問いは、捨てずに預かり、下限が明けた最初の tick にまとめて答える(#107)。前は黙って捨てていた
 * ので、サーバの重い tick で前の問いの受けが遅れて間が縮んで見えると、画面は返事の期限(5 秒)まで待たされた。答える回数は
 * 前と同じく 1 人あたり下限に 1 回までで、重さは変わらない。
 *
 * <p>預かる品は 1 人 {@code maxKeys} まで。重なったら新しい問いの品を先に残す(古い問いの品は画面が期限の後に問い直す)。
 *
 * @param <P> 人(サーバの実物は ServerPlayer。弱い参照で持つ —— 抜けた人を残さない)
 * @param <K> 品の鍵
 */
public final class QueryGate<P, K> {
    private final long minIntervalMs;
    private final int maxKeys;
    private final Map<P, Long> last = new WeakHashMap<>();
    private final Map<P, Set<K>> pending = new WeakHashMap<>();

    public QueryGate(long minIntervalMs, int maxKeys) {
        this.minIntervalMs = minIntervalMs;
        this.maxKeys = maxKeys;
    }

    /**
     * 問いを受ける。下限が明けていれば、預かっていた品と合わせて今答える品を返し、時刻を記す。明けていなければ預かって
     * null を返す。
     */
    public synchronized List<K> offer(P player, List<K> keys, long now) {
        Set<K> merged = new LinkedHashSet<>();
        for (K key : keys) {
            if (merged.size() >= maxKeys) {
                break;
            }
            merged.add(key);
        }
        Set<K> held = pending.remove(player);
        if (held != null) {
            for (K key : held) {
                if (merged.size() >= maxKeys) {
                    break;
                }
                merged.add(key);
            }
        }
        if (open(player, now)) {
            last.put(player, now);
            return new ArrayList<>(merged);
        }
        pending.put(player, merged);
        return null;
    }

    /** 下限が明けた人の、預かっていた品(時刻を記す)。tick ごとに呼ぶ。 */
    public synchronized Map<P, List<K>> takeDue(long now) {
        if (pending.isEmpty()) {
            return Map.of();
        }
        Map<P, List<K>> due = new LinkedHashMap<>();
        var it = pending.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (open(e.getKey(), now)) {
                it.remove();
                last.put(e.getKey(), now);
                due.put(e.getKey(), new ArrayList<>(e.getValue()));
            }
        }
        return due;
    }

    /** 預かっている人がいるか(tick ごとの見張りを軽くする)。 */
    public synchronized boolean hasPending() {
        return !pending.isEmpty();
    }

    private boolean open(P player, long now) {
        Long at = last.get(player);
        // 時計が戻った(now < at)ときは通す(待つと戻った分だけ止まる)
        return at == null || now - at >= minIntervalMs || now < at;
    }
}
