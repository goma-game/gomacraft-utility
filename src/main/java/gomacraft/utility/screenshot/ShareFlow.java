package gomacraft.utility.screenshot;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.function.Function;

/**
 * 投稿の流れ(順番の待ち → 読み込み → 送信 → 返事の待ち)。1 枚ずつ順に進める。クライアントの主スレッドだけが触る。
 * Minecraft に依らないので JUnit で確かめる。
 *
 * <p>⚠ 投稿は、押したときの接続に結び付ける。どの口も今の接続を受け取り、始めたときの接続と違えば(抜けた・別のサーバへ
 * 入り直した・プロキシの中で移った)、待っている分も、途中のものも、返事の待ちも全部捨てる。押したときとは別のサーバへ画像を送らず、
 * 前の接続の結果も出さないため。捨てた 1 枚は自動で送り直さない(もう一度押せば、そのときの接続へ送る)。
 *
 * <p>接続は同一性({@code ==})で比べる。プレイの受け手(クライアントの {@code ClientPacketListener})は、入り直しでも、
 * 下の通信をつないだままの移動でも作り直されるので、それを渡す。
 */
public final class ShareFlow {
    /** 順番を待てる数。 */
    static final int MAX_WAITING = 5;

    /** 送る 1 枚。{@link #loaded} が中身を入れるまでは読み込みの途中。 */
    public static final class Post {
        private final String token;
        private final Path file;
        private Target target;
        private String comment;
        private boolean auto;
        private int upload;
        private byte[] data;
        private int next;
        private boolean retried;

        private Post(String token, Path file, Target target, String comment, boolean auto) {
            this.token = token;
            this.file = file;
            this.target = target;
            this.comment = comment;
            this.auto = auto;
        }

        public String token() {
            return token;
        }

        public Path file() {
            return file;
        }

        public Target target() {
            return target;
        }

        /** 撮ったものを自動で並べたか(手で押した分は偽)。 */
        public boolean auto() {
            return auto;
        }

        /** 付けるコメント(無ければ空)。 */
        public String comment() {
            return comment;
        }

        public int upload() {
            return upload;
        }

        public byte[] data() {
            return data;
        }

        /** 送り直してよいか(1 枚に 1 回だけ真)。 */
        public boolean mayRetry() {
            boolean first = !retried;
            retried = true;
            return first;
        }

        /** 次に送る切れ端の番号。 */
        public int next() {
            return next;
        }
    }

    /** 途中のものが結び付いている接続。 */
    private Object connection;
    /** 順番を待っている分(古い順)。 */
    private final Queue<Post> waiting = new ArrayDeque<>();
    /** 読んでいるか送っている 1 枚。 */
    private Post current;
    /** 送り終えて返事を待っている送り → 1 枚。 */
    private final Map<Integer, Post> awaiting = new LinkedHashMap<>();
    /** 最後に送り終えた送り(その返事が来るまで、次を始めない)。次を始めたら null。 */
    private Integer awaited;
    /** 前の {@link #next} で、1 枚が流れていたか。 */
    private boolean busy;
    /** 流れている 1 枚を最後に送っていた時刻(単調な時計のミリ秒)。 */
    private long sentAt;
    /** 前の 1 枚が終わった時刻。まだ無ければ null。 */
    private Long endedAt;
    /** 接続が替わって、自動で並べた待ちの分を捨てたか。 */
    private boolean droppedAuto;

    /** 今の接続に合わせる。前と違う接続(無いときは null)なら、途中のものを捨てる。 */
    private void sync(Object now) {
        if (connection != now) {
            droppedAuto |= waiting.stream().anyMatch(Post::auto);
            reset();
            connection = now;
        }
    }

    /** 接続が替わって、自動で並べた待ちの分を捨てていれば真(1 回だけ)。 */
    public boolean takeDroppedAuto() {
        boolean dropped = droppedAuto;
        droppedAuto = false;
        return dropped;
    }

    /** 途中のものを全部捨てる(機能を止めた・動かし直したとき)。 */
    public void reset() {
        connection = null;
        waiting.clear();
        current = null;
        awaiting.clear();
        busy = false;
        endedAt = null;
    }

    /**
     * 1 枚を、順番の最後に並べる。始めるのは {@link #next}。同じ札がまだ待っていれば、順番はそのままで中身を替える
     * (確かめの画面で直して、出し直した)。
     *
     * @return 並べたか。待っている数が上限に達しているか、同じ札をもう始めていれば偽
     */
    public boolean add(Object now, String token, Path file, Target target, String comment, boolean auto) {
        sync(now);
        for (Post post : waiting) {
            if (post.token.equals(token)) {
                post.target = target;
                post.comment = comment;
                post.auto = auto;
                return true;
            }
        }
        boolean started = current != null && current.token.equals(token)
                || awaiting.values().stream().anyMatch(post -> post.token.equals(token));
        if (started || waiting.size() >= MAX_WAITING) {
            return false;
        }
        waiting.add(new Post(token, file, target, comment, auto));
        return true;
    }

    /**
     * 待っている 1 枚を始める番なら、始めて返す(tick ごとに呼ぶ)。前の 1 枚の結果が出て、決まりの間隔が空いてから始める
     * (サーバと受け口に、間隔で断られない)。
     *
     * @param check 始める直前の見直し(並べた後に変わったことを見る)。送ってよい行き先を返す。空なら捨てて次へ進む
     */
    public Optional<Post> next(Object now, long millis, Function<Post, Optional<Target>> check) {
        sync(now);
        if (current != null) {
            sentAt = millis;
        }
        // 返事の来ない 1 枚に、後ろを止めさせない(サーバが揃わない送りを捨てる長さまで待つ)
        if (current != null
                || awaited != null && awaiting.containsKey(awaited) && millis - sentAt < ScreenshotRules.TIMEOUT_MILLIS) {
            busy = true;
            return Optional.empty();
        }
        if (busy) {
            busy = false;
            endedAt = millis;
        }
        if (waiting.isEmpty() || endedAt != null && millis - endedAt < ScreenshotRules.COOLDOWN_MILLIS) {
            return Optional.empty();
        }
        while (!waiting.isEmpty()) {
            Post post = waiting.remove();
            Optional<Target> target = check.apply(post);
            if (target.isEmpty()) {
                continue;
            }
            post.target = target.get();
            busy = true;
            sentAt = millis;
            awaited = null;
            // 返事の来なかった 1 枚は、札だけ覚えておけばよい
            awaiting.values().forEach(lost -> lost.data = null);
            current = post;
            return Optional.of(post);
        }
        return Optional.empty();
    }

    /** 読み込みが終わった 1 枚が、まだ生きているか(接続が替わった・止めた後なら偽。何も出さずに捨てる)。 */
    public boolean alive(Object now, Post post) {
        sync(now);
        return current == post;
    }

    /** 読めた中身を入れて、送り始める({@link #alive} を確かめてから呼ぶ)。 */
    public void loaded(Post post, int upload, byte[] data) {
        post.upload = upload;
        post.data = data;
        post.next = 0;
    }

    /** 途中の 1 枚をやめる(札は残るので、押し直せる)。 */
    public void cancel() {
        current = null;
    }

    /** 今の接続へ送っている途中の 1 枚(読み込みの途中は空)。 */
    public Optional<Post> sending(Object now) {
        sync(now);
        return current == null || current.data == null ? Optional.empty() : Optional.of(current);
    }

    /** {@code next} の手前まで送った。{@code count} 個を送り終えたら、返事の待ちへ移す。 */
    public void sent(Post post, int next, int count) {
        post.next = next;
        if (next >= count) {
            awaiting.put(post.upload, post);
            awaited = post.upload;
            current = null;
        }
    }

    /**
     * サーバの返事を受ける。今の接続で始めた送りに当たれば、その 1 枚を返して流れから外す。当たらなければ空(前の接続の
     * 送りの返事など。呼び手は何も出さない)。
     */
    public Optional<Post> outcome(Object now, int upload) {
        Optional<Post> post = sending(now);
        if (post.isPresent() && post.get().upload == upload) {
            // 送り終える前に来る返事は、途中で断られたもの
            current = null;
            return post;
        }
        return Optional.ofNullable(awaiting.remove(upload));
    }

    /**
     * 断られた 1 枚を、送り直すまで自分の番のままにする(もう一度 {@link #loaded} を呼ぶと送り始める)。
     *
     * @return もう次の 1 枚が始まっていれば偽
     */
    public boolean hold(Post post) {
        if (current != null) {
            return false;
        }
        post.data = null;
        current = post;
        return true;
    }
}
