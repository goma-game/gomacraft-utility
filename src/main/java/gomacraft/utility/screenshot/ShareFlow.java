package gomacraft.utility.screenshot;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 1 枚の投稿の流れ(読み込み → 送信 → 返事の待ち)。クライアントの主スレッドだけが触る。Minecraft に依らないので
 * JUnit で確かめる。
 *
 * <p>⚠ 投稿は、押したときの接続に結び付ける。どの口も今の接続を受け取り、始めたときの接続と違えば(抜けた・別のサーバへ
 * 入り直した・プロキシの中で移った)、途中のものと返事の待ちを全部捨てる。押したときとは別のサーバへ画像を送らず、
 * 前の接続の結果も出さないため。捨てた 1 枚は自動で送り直さない(もう一度押せば、そのときの接続へ送る)。
 *
 * <p>接続は同一性({@code ==})で比べる。プレイの受け手(クライアントの {@code ClientPacketListener})は、入り直しでも、
 * 下の通信をつないだままの移動でも作り直されるので、それを渡す。
 */
public final class ShareFlow {
    /** 送る 1 枚。{@link #loaded} が中身を入れるまでは読み込みの途中。 */
    public static final class Post {
        private final String token;
        private final Target target;
        private final String comment;
        private int upload;
        private byte[] data;
        private int next;

        private Post(String token, Target target, String comment) {
            this.token = token;
            this.target = target;
            this.comment = comment;
        }

        public Target target() {
            return target;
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

        /** 次に送る切れ端の番号。 */
        public int next() {
            return next;
        }
    }

    /** 途中のものが結び付いている接続。 */
    private Object connection;
    /** 読んでいるか送っている 1 枚。 */
    private Post current;
    /** 送り終えて返事を待っている送り → 札。 */
    private final Map<Integer, String> awaiting = new LinkedHashMap<>();
    /** この接続で最後に受け取られた時刻(単調な時計のミリ秒)。まだ無ければ null。 */
    private Long acceptedAt;

    /** 今の接続に合わせる。前と違う接続(無いときは null)なら、途中のものを捨てる。 */
    private void sync(Object now) {
        if (connection != now) {
            reset();
            connection = now;
        }
    }

    /** 途中のものを全部捨てる(機能を止めた・動かし直したとき)。 */
    public void reset() {
        connection = null;
        current = null;
        awaiting.clear();
        acceptedAt = null;
    }

    /** サーバが 1 枚を受け取った。 */
    public void accepted(long millis) {
        acceptedAt = millis;
    }

    /**
     * 撮ったものを自動で始めてよいか。前の 1 枚の途中・返事の待ち・受け取られてから決まりの間隔の内は始めない
     * (サーバが断ると分かっている画像を流さない)。手で押したときは見ない(サーバが決める)。
     */
    public boolean readyForAuto(Object now, long millis) {
        sync(now);
        return current == null && awaiting.isEmpty()
                && (acceptedAt == null || millis - acceptedAt >= ScreenshotRules.COOLDOWN_MILLIS);
    }

    /** 1 枚を始める。途中の 1 枚が在るか、同じ札の返事を待っていれば空。 */
    public Optional<Post> begin(Object now, String token, Target target, String comment) {
        sync(now);
        if (current != null || awaiting.containsValue(token)) {
            return Optional.empty();
        }
        current = new Post(token, target, comment);
        return Optional.of(current);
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
            awaiting.put(post.upload, post.token);
            current = null;
        }
    }

    /**
     * サーバの返事を受ける。今の接続で始めた送りに当たれば、その札を返して流れから外す。当たらなければ空(前の接続の
     * 送りの返事など。呼び手は何も出さない)。
     */
    public Optional<String> outcome(Object now, int upload) {
        Optional<Post> post = sending(now);
        if (post.isPresent() && post.get().upload == upload) {
            // 送り終える前に来る返事は、途中で断られたもの
            current = null;
            return Optional.of(post.get().token);
        }
        return Optional.ofNullable(awaiting.remove(upload));
    }
}
