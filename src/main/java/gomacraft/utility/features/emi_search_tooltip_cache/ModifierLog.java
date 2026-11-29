package gomacraft.utility.features.emi_search_tooltip_cache;

import java.util.ArrayDeque;

/**
 * 修飾キー(Shift・Ctrl・Alt)が押されていたかもしれない時の区間(emi_search_tooltip_cache)。Minecraft に依らない。
 *
 * <p>なぜ: Shift や Ctrl を押している間だけ文を足す・変える Mod がある(押して詳しく、など)。押している間に作った文を
 * 保存すると、押していない人に古い文を出す。ただし既定のキーでは Ctrl が走る・Shift がしゃがむなので、押していた回を丸ごと
 * 捨てると、遊びながらでは作り置きが保存されない。だから品ごとに「作っていた間に押されていたかもしれないか」を見る。
 *
 * <p>描画のスレッドの tick ごとに {@link #observe} で今の状態を受ける。押されていたかもしれない区間は、押されているのを
 * 見た tick の 1 つ前の観察(まだ離れていた時)から、離れたのを見た観察までと広めに取る(tick の間に押した・tick が遅れた分も
 * 含める)。区間が判定の時点の後ろへ開いたままなら、押されていると数える。
 */
public final class ModifierLog {
    /** これより古い区間は捨てる(判定に使うのは、焼き付けと突き合わせの間だけ)。 */
    static final long KEEP_NANOS = 15L * 60L * 1_000_000_000L;

    private final ArrayDeque<long[]> spans = new ArrayDeque<>();
    private long lastObserved;
    private boolean observedOnce;
    /** 押されているのを見ている間か({@link #openStart} はその区間の始まり)。 */
    private boolean open;
    private long openStart;

    /** 描画のスレッドの tick で呼ぶ。 */
    public synchronized void observe(long now, boolean down) {
        if (down && !open) {
            open = true;
            openStart = observedOnce ? lastObserved : now;
        } else if (!down && open) {
            open = false;
            spans.addLast(new long[] {openStart, now});
        }
        lastObserved = now;
        observedOnce = true;
        while (!spans.isEmpty() && spans.peekFirst()[1] < now - KEEP_NANOS) {
            spans.removeFirst();
        }
    }

    /** {@code [start, end]} の間に押されていたかもしれないか。 */
    public synchronized boolean touched(long start, long end) {
        if (open && openStart <= end) {
            return true;
        }
        for (long[] span : spans) {
            if (span[0] <= end && span[1] >= start) {
                return true;
            }
        }
        return false;
    }

    /** {@code time} より後に観察したか(その時点の前後の状態が分かったか)。 */
    public synchronized boolean observedAfter(long time) {
        return observedOnce && lastObserved > time;
    }

    /** 今、押されているか(最後の観察で)。 */
    public synchronized boolean downNow() {
        return open;
    }

    /** 最後に押されていたかもしれない時(無ければ {@link Long#MIN_VALUE})。開いていれば最後の観察の時。 */
    public synchronized long lastTouched() {
        if (open) {
            return lastObserved;
        }
        return spans.isEmpty() ? Long.MIN_VALUE : spans.peekLast()[1];
    }
}
