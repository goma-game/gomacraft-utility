package gomacraft.utility.emiae;

/**
 * 端末を閉じているときの在庫数の問い合わせの時間の決まり(AE2 と Refined Storage で共有する。Minecraft に依らない。
 * 試験はここを見る)。
 *
 * <p>サーバは 1 人あたり {@link #SERVER_MIN_INTERVAL_MS} に 1 回まで答える。画面の側は、それを割らない間隔で送る:
 * <ul>
 *   <li>まだ数を出せない品(開いた直後・ページを送った・検索を変えた)が見えている間は {@link #NEW_KEY_INTERVAL_MS}
 *       (#107。前は全部 {@link #SEND_INTERVAL_MS} で、開いた・送った直後の品が最長 2 秒待った)。</li>
 *   <li>数を出している品の問い直し(寿命 {@link #TTL_MS} が切れた分)と、前後のページの先読みは {@link #SEND_INTERVAL_MS}。</li>
 * </ul>
 */
public final class RemoteStockTiming {
    /** サーバの 1 人あたりの間隔の下限(重さの理由は {@code ServerStock} の冒頭)。 */
    public static final long SERVER_MIN_INTERVAL_MS = 1000;
    /**
     * まだ数を出せない品が見えているときの送る間隔。サーバの下限に余裕を足す(サーバは受けた時刻で数えるので、
     * 前の問いがサーバの重い tick で遅れて受けられると、間が縮んで見える。縮んだ分はサーバが次の回へ回す ——
     * {@link QueryGate} —— が、古いサーバは黙って捨てるので、捨てられないだけの余裕を持たせる)。
     */
    public static final long NEW_KEY_INTERVAL_MS = 1300;
    /** 数を出している品の問い直しと先読みの送る間隔。 */
    public static final long SEND_INTERVAL_MS = 2000;
    /** 答えの寿命(これを過ぎたら問い直す。出すのは寿命の {@link RemoteStockCache#STALE_FACTOR} 倍まで)。 */
    public static final long TTL_MS = 5000;
    /** サーバが届かないと答えたときに問わない間。 */
    public static final long UNREACHABLE_BACKOFF_MS = 10000;
    /** 返事を待つ期限(捨てられた問いを宙に浮かせない)。 */
    public static final long REPLY_TIMEOUT_MS = 5000;

    private RemoteStockTiming() {
    }

    /** 画面の側の写しを、この決まりで作る。 */
    public static <K> RemoteStockCache<K> newCache(int maxKeys) {
        return new RemoteStockCache<>(TTL_MS, SEND_INTERVAL_MS, NEW_KEY_INTERVAL_MS, UNREACHABLE_BACKOFF_MS,
                REPLY_TIMEOUT_MS, maxKeys);
    }
}
