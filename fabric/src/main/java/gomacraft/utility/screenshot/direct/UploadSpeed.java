package gomacraft.utility.screenshot.direct;

import java.util.function.LongPredicate;

/**
 * 受け口へ直に送る速さ。前の送りから見積もり、待たせすぎる大きさかを答える(遅い回線では、送っている間ゲームの通信も
 * 遅れる)。今の接続の間だけ覚える。主スレッドだけが触る。Minecraft に依らない。
 *
 * <p>⚠ 迷ったら遅くないほうに倒す(撮ったままの PNG を残す)。送り終えた時刻は手元では分からず(画像は先に OS の送りの溜めに
 * 入り、そこで「渡した」ことになる)、応答までの時間には受け口と Discord の処理が混ざる。だから「遅い」と決めるのは、
 * 処理の長さでは説明の付かないほど待った 1 枚だけにする。
 */
public final class UploadSpeed {
    /** これより長くかかりそうなら、小さくする(ミリ秒)。 */
    private static final long PATIENCE_MILLIS = 30_000;
    /** 応答までこれだけかかった 1 枚だけで、遅いと決める(ミリ秒)。 */
    private static final long LONG_MILLIS = 15_000;
    /** 応答までの時間のうち、受け口と Discord の処理にかかる分(ミリ秒)。 */
    private static final long AFTER_MILLIS = 2_000;

    private Object connection;
    /** 遅いと決めているときの、1 ミリ秒に送れるバイト数。決めていなければ 0。 */
    private double rate;

    /**
     * 1 枚の応答が来た(時間の上限で切れたときも)。
     *
     * @param from   送り始めたときの接続
     * @param millis 送り始めから応答まで
     */
    public void sent(Object from, long bytes, long millis) {
        if (connection != from) {
            connection = from;
            rate = 0;
        }
        if (millis >= LONG_MILLIS) {
            rate = (double) bytes / (millis - AFTER_MILLIS);
        } else if (rate > 0) {
            // 処理の分を引かない値は本当の速さより低いので、これを上回っていれば、速くなったと言い切れる
            rate = Math.max(rate, (double) bytes / Math.max(1, millis));
        }
    }

    /** 今の接続で待たせすぎる大きさかを答える物(ほかの糸で使ってよい)。遅いと決めていなければ、いつも偽。 */
    public LongPredicate slow(Object now) {
        double limit = connection == now && rate > 0 ? rate * PATIENCE_MILLIS : Double.MAX_VALUE;
        return bytes -> bytes > limit;
    }
}
