package gomacraft.utility.screenshot.direct;

import java.util.function.LongPredicate;

/**
 * 受け口へ直に送る速さ。前の 1 枚から見積もり、待たせすぎる大きさかを答える(遅い回線では、送っている間ゲームの通信も
 * 遅れる)。今の接続の間だけ覚える。主スレッドだけが触る。Minecraft に依らない。
 */
public final class UploadSpeed {
    /** これより長くかかりそうなら、小さくする(ミリ秒)。 */
    private static final long PATIENCE_MILLIS = 30_000;
    /**
     * 応答までの時間のうち、送り終えた後にかかる分(受け口と Discord の処理。実測で 1〜2 秒)。⚠ 送り終えた時刻は手元では
     * 分からない(画像は先に OS の送りの溜めに入り、そこで「渡した」ことになる)ので、応答までの時間から引く。
     */
    private static final long AFTER_MILLIS = 2_000;
    /** 速さの見本にする大きさの下限。小さい送りでは、上の分のほうが大きい。 */
    private static final long MIN_SAMPLE = 1_000_000;

    private Object connection;
    /** 1 ミリ秒に送れるバイト数。まだ分からなければ 0。 */
    private double rate;

    /**
     * 1 枚の応答が来た(時間の上限で切れたときも)。
     *
     * @param from   送り始めたときの接続
     * @param millis 送り始めから応答まで
     */
    public void sent(Object from, long bytes, long millis) {
        if (bytes >= MIN_SAMPLE) {
            connection = from;
            rate = (double) bytes / Math.max(1, millis - AFTER_MILLIS);
        }
    }

    /** 今の接続で待たせすぎる大きさかを答える物(ほかの糸で使ってよい)。前の 1 枚が無ければ、いつも偽。 */
    public LongPredicate slow(Object now) {
        double limit = connection == now && rate > 0 ? rate * PATIENCE_MILLIS : Double.MAX_VALUE;
        return bytes -> bytes > limit;
    }
}
