package gomacraft.utility.features.chunk_save_pacing;

/**
 * 間隔の決め方だけ(Minecraft に依らない。試験はここを見る)。理由は {@link ChunkSavePacing}。
 *
 * <p>バニラは、保存したチャンクに「次に保存してよい時刻」(保存した時刻 + 10 秒)を覚える。ここはその時刻を受けて、
 * 延ばしてよいときだけ {@link #EXTRA_MILLIS} を足して返す。覚えた値そのものは書き換えないので、延ばす条件が
 * 外れた(人が入った・ブロックが変わった・機能を切った)次の tick から、バニラの 10 秒に戻る。
 *
 * <p>サーバの糸からだけ呼ぶ。
 */
public final class SavePacing {
    /** バニラの 10 秒に足す分(合わせて 300 秒)。 */
    public static final long EXTRA_MILLIS = 290_000L;

    /**
     * 最後の人が抜けてから、延ばし始めるまでの間。人が居る間に変わったチャンク(抜ける直前にチェストへ入れた品など)が、
     * 持ち物の保存(抜けたとき)と離れないよう、10 秒の間隔のうちに全部書き終わるのを待つ。
     */
    public static final long QUIET_MILLIS = 60_000L;

    private final long quietMillis;
    private boolean started;
    private long lastBusy;
    private boolean forced;

    public SavePacing(long quietMillis) {
        this.quietMillis = quietMillis;
    }

    /** コマンドなどの、頼まれた保存の間か。その間は延ばさない(凍結・控えの前に古い中身を残さない)。 */
    public void forced(boolean value) {
        forced = value;
    }

    /**
     * 次に保存してよい時刻。
     *
     * @param stored バニラが覚えた時刻(この読み込みの間にまだ保存していなければ負。すぐ保存してよい)
     * @param blockChanged 前の保存の後に、ブロックが変わったか
     * @param players サーバに居る人の数
     * @param now 戻らない時計(ミリ秒)
     */
    public long readyAt(long stored, boolean blockChanged, int players, long now) {
        if (!started || players > 0) {
            started = true;
            lastBusy = now;
        }
        if (stored < 0 || forced || blockChanged || players > 0 || now - lastBusy < quietMillis) {
            return stored;
        }
        return stored + EXTRA_MILLIS;
    }
}
