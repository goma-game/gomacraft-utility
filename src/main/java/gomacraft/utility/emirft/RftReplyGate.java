package gomacraft.utility.emirft;

/**
 * RFTools Storage の画面の開閉や対象切替({@code clear})をまたいだインフライト応答の識別と送信待ちを行うゲート。
 * Minecraft に依らない(試験はここを見る)。
 */
public final class RftReplyGate {
    private final long minIntervalMs;
    private final long timeoutMs;
    private long lastSentAt = Long.MIN_VALUE / 2;
    private boolean awaitingCurrent;
    private boolean stalePending;
    private long staleSentAt = Long.MIN_VALUE / 2;

    public RftReplyGate(long minIntervalMs, long timeoutMs) {
        this.minIntervalMs = minIntervalMs;
        this.timeoutMs = timeoutMs;
    }

    /** キャッシュ破棄(画面の開閉・対象切替)時に、現在の送信待ちを古い応答待ちへ移す。 */
    public void onClear() {
        if (awaitingCurrent) {
            stalePending = true;
            staleSentAt = lastSentAt;
        }
        awaitingCurrent = false;
    }

    /** 接続切替時に全状態を初期化する。 */
    public void reset() {
        awaitingCurrent = false;
        stalePending = false;
        lastSentAt = Long.MIN_VALUE / 2;
        staleSentAt = Long.MIN_VALUE / 2;
    }

    /** 次の問い合わせを送ってよいか(切替前の未着応答がある間は最低間隔が明けるまで待つ)。 */
    public boolean canSend(long now) {
        if (!stalePending) {
            return true;
        }
        long elapsed = now - staleSentAt;
        return elapsed < 0 || elapsed >= minIntervalMs;
    }

    /** 問い合わせを送った時刻を記録する。 */
    public void onSend(long now) {
        lastSentAt = now;
        awaitingCurrent = true;
    }

    /**
     * サーバからの応答を受け取るべきか。切替前の古い応答なら破棄(false)して古い待ちを解く。
     * 現在の待ちが無ければ false を返す。
     */
    public boolean acceptReply(long now) {
        if (stalePending) {
            stalePending = false;
            long elapsed = now - staleSentAt;
            if (elapsed >= 0 && elapsed < timeoutMs) {
                return false;
            }
        }
        if (!awaitingCurrent) {
            return false;
        }
        awaitingCurrent = false;
        return true;
    }
}
