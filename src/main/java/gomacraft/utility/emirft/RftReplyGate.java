package gomacraft.utility.emirft;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * RFTools Storage の在庫数の問いと答えを、画面の開閉・スキャナーの替わり({@code clear})の前後で分けるゲート
 * (Minecraft に依らない。試験はここを見る)。
 *
 * <p>答えは、どの問いへの答えかを持たない(通信の形は変えない —— 版の違うサーバとクライアントが混ざっても壊れない
 * ように)。そのうえ、答えは問いと 1 対 1 ではない: サーバは下限を割った問いを預かって、次の問いとまとめて 1 つで答える
 * ({@code QueryGate})。古いサーバは黙って捨てる。だから「どの答えが古いか」を答えの側から当てることはできない。
 *
 * <p>そこで、送る側を絞る: {@code clear} の時点でまだ答えの来ていない問い(切替の前の問い)が残っている間は、新しい
 * 問いを送らない。その間に届く答えは、どれも切替の前の問いへの答えなので、全部捨てる。切替の前の問いが残っていなければ、
 * 届いた答えは全部受ける(宙に浮いた問いが何本あっても、正しい答えを捨てない)。切替の後の最初の問いをサーバが受けるのは、
 * 画面の開閉がサーバへ伝わった後(開くのはサーバが決め、閉じるのは閉じたことを先に送る)なので、その答えは新しい画面で
 * 数えたもの。
 *
 * <p>切替の前の問いへの答えが来ない(サーバがまとめた・古いサーバが捨てた)ときは、その問いを期限({@code timeoutMs})で
 * 外してから送る。待つのが延びるだけで、古い数は出さない。加えて、切替の前に最後に送った時刻からサーバの下限
 * ({@code minIntervalMs})が明けるまでも送らない(古いサーバは下限を割った問いを黙って捨てる)。
 */
public final class RftReplyGate {
    private final long minIntervalMs;
    private final long timeoutMs;
    /** 答えの来ていない問いの送った時刻(古い順)。答え 1 つで先頭を 1 つ外す。 */
    private final Deque<Long> outstanding = new ArrayDeque<>();
    /** {@link #outstanding} の先頭からこの数が、切替の前に送った問い。 */
    private int stale;
    /** 切替の前に最後に送った時刻。 */
    private long staleSentAt = Long.MIN_VALUE / 2;
    private long lastSentAt = Long.MIN_VALUE / 2;

    public RftReplyGate(long minIntervalMs, long timeoutMs) {
        this.minIntervalMs = minIntervalMs;
        this.timeoutMs = timeoutMs;
    }

    /** 写しを捨てた(画面の開閉・スキャナーの替わり)。今、答えの来ていない問いを、切替の前の問いにする。何度呼んでもよい。 */
    public synchronized void onClear() {
        if (outstanding.size() > stale) {
            staleSentAt = lastSentAt;
        }
        stale = outstanding.size();
    }

    /** 接続が替わった(入り直した・別のサーバ): 前の接続の問いの答えは来ないので、全部忘れる。 */
    public synchronized void reset() {
        outstanding.clear();
        stale = 0;
        staleSentAt = Long.MIN_VALUE / 2;
        lastSentAt = Long.MIN_VALUE / 2;
    }

    /** 次の問いを送ってよいか(切替の前の問いが残っている間と、その最後の送りからサーバの下限が明けるまでは送らない)。 */
    public synchronized boolean canSend(long now) {
        expire(now);
        if (stale > 0) {
            return false;
        }
        long elapsed = now - staleSentAt;
        // 時計が戻った(elapsed < 0)ときは待たない(待つと戻った分だけ止まる)
        return elapsed < 0 || elapsed >= minIntervalMs;
    }

    /** 問いを送った。 */
    public synchronized void onSend(long now) {
        expire(now);
        outstanding.addLast(now);
        lastSentAt = now;
    }

    /** 答えが届いた。受けるなら真(切替の前の問いへの答えなら偽 —— 捨てる)。 */
    public synchronized boolean acceptReply(long now) {
        expire(now);
        if (outstanding.isEmpty()) {
            // 期限を過ぎてから届いた答えなど(切替の前の問いは残っていない)
            return true;
        }
        outstanding.pollFirst();
        if (stale > 0) {
            stale--;
            return false;
        }
        return true;
    }

    /** 期限を過ぎた問いを外す(答えが来ないものとみなす)。 */
    private void expire(long now) {
        while (!outstanding.isEmpty()) {
            long elapsed = now - outstanding.peekFirst();
            // 時計が戻った(elapsed < 0)ときも外す(待つと戻った分だけ止まる)
            if (elapsed >= 0 && elapsed < timeoutMs) {
                return;
            }
            outstanding.pollFirst();
            if (stale > 0) {
                stale--;
            }
        }
    }
}
