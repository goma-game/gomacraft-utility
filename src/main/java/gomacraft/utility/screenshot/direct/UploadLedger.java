package gomacraft.utility.screenshot.direct;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * クライアントの側の、直に送るための帳簿: 今の接続の切符・送りの番号・投稿できたか分からない 1 枚・片方だけ投稿できた
 * 1 枚。主スレッドだけが触る。Minecraft に依らない。
 */
public final class UploadLedger {
    /**
     * 受け取った切符を使う長さ(ミリ秒)。⚠ 切符の期限({@link UploadTicket#LIFE_SECONDS})より短くし、進むだけの時計で
     * 数える(遊ぶ人の PC の時計はずれていることがあるので、切符の中の時刻は見ない)。
     */
    static final long USABLE_MILLIS = 570_000;
    /**
     * 投稿できたか分からない 1 枚を、サーバを通す道へ流さない長さ(ミリ秒)。⚠ 受け口が送りの番号を覚えている長さと同じ。
     * 過ぎてからの押し直しは、本人が Discord を見て決めたものとして、新しい 1 枚と同じに扱う。
     */
    static final long UNRESOLVED_MILLIS = 600_000;
    /** 覚えておく 1 枚の数(古いものから忘れる)。 */
    private static final int MAX_ENTRIES = 64;

    /** 送ってよい先と、見せる切符。 */
    public record Pass(String url, String ticket) {
        @Override
        public String toString() {
            return "Pass";
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private Object connection;
    private Pass pass;
    /** サーバから受けた、受け口の 1 枚の上限(バイト)。 */
    private int maxBytes = UploadConfig.DEFAULT_MAX_BYTES;
    /**
     * 大きさで断られた後に使う上限(バイト)。サーバの知らせた上限のほうが、Discord の本当の上限より大きかったとみて、Discord の
     * 昔からの上限(10 MB)の下に置く。
     */
    public static final int REFUSED_MAX_BYTES = 9 * 1024 * 1024 + 512 * 1024;
    /** 大きさで断られた接続(その間は、上限を {@link #REFUSED_MAX_BYTES} までにする)。 */
    private Object refusedLarge;
    private long receivedAt;
    /**
     * 札 → 送りの番号。結果がはっきりするまで同じ番号を使う(受け口が、同じ番号を 2 度は流さない)。⚠ 行き先では分けない:
     * 「両方」で分からなくなった 1 枚を「チャット」で押し直しても、受け口が同じ 1 枚と見分けられるように。
     */
    private final Map<String, String> uploads = bounded();
    /** 札 → 投稿できたか分からなくなった時刻。 */
    private final Map<String, Long> unresolved = bounded();
    /**
     * 札 → 答えを待っている送りの、始めた時刻。⚠ 送っている間に機能を止めて動かし直すと、同じ 1 枚をもう一度押せる。その間も
     * 「分からない」と同じに扱う。答えを受けずに終わった送りは、{@link #UNRESOLVED_MILLIS} で忘れる。
     */
    private final Map<String, List<Long>> sending = bounded();
    /** 札 → もう投稿できた側(片方だけ通ったとき)。 */
    private final Map<String, Target> posted = bounded();

    private static <V> Map<String, V> bounded() {
        return new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > MAX_ENTRIES;
            }
        };
    }

    /**
     * サーバから切符を受けた。場所が空なら、持っている切符を捨てる(サーバが使うのをやめた)。
     *
     * @return 使える形だったか(取りやめは真)
     */
    public boolean receive(Object from, String url, String ticket, int max, long now) {
        connection = from;
        receivedAt = now;
        pass = null;
        if (url.isEmpty()) {
            return true;
        }
        if (from == null || !UploadConfig.usableUrl(url) || !UploadTicket.FORM.matcher(ticket).matches()
                || !UploadConfig.usableMax(max)) {
            return false;
        }
        pass = new Pass(url, ticket);
        maxBytes = max;
        return true;
    }

    /** 今の接続から、直に送ってよい 1 枚の大きさ(バイト)。 */
    public int maxBytes(Object now) {
        int max = connection == now ? maxBytes : UploadConfig.DEFAULT_MAX_BYTES;
        return refusedLarge == now ? Math.min(max, REFUSED_MAX_BYTES) : max;
    }

    /** 上限の内のはずの 1 枚を、大きさで断られた。この接続の間は、次から先に小さくする(毎回断られないように)。 */
    public void refusedLarge(Object now) {
        refusedLarge = now;
    }

    /** 今の接続で使える切符。無い・古い・別の接続のものなら空。 */
    public Optional<Pass> pass(Object now, long millis) {
        return pass != null && connection == now && millis - receivedAt < USABLE_MILLIS
                ? Optional.of(pass) : Optional.empty();
    }

    /** まだ投稿していない側だけに絞った行き先。全部済んでいれば空。 */
    public Optional<Target> remaining(String token, Target target) {
        Target done = posted.get(token);
        if (done == null) {
            return Optional.of(target);
        }
        if (target == Target.BOTH) {
            return Optional.of(done == Target.CHAT ? Target.SCREENSHOT : Target.CHAT);
        }
        return target == done ? Optional.empty() : Optional.of(target);
    }

    /**
     * この 1 枚が、投稿できたか分からないままか(答えを待っている間も含む)。真の間は、サーバを通す道へ流さない(同じ画像が
     * 2 度出うる)。長く経ったものは忘れ、何も残らなければ番号も忘れる。
     */
    public boolean unresolved(String token, long now) {
        boolean known = unresolved.containsKey(token) || sending.containsKey(token);
        unresolved.computeIfPresent(token, (key, since) -> now - since >= UNRESOLVED_MILLIS ? null : since);
        sending.computeIfPresent(token, (key, starts) -> {
            starts.removeIf(start -> now - start >= UNRESOLVED_MILLIS);
            return starts.isEmpty() ? null : starts;
        });
        boolean left = unresolved.containsKey(token) || sending.containsKey(token);
        if (known && !left) {
            uploads.remove(token);
        }
        return left;
    }

    /** この 1 枚を送り始める。返すのは送りの番号。答えは、同じ {@code now} を添えて {@link #settle} へ渡す。 */
    public String upload(String token, long now) {
        unresolved(token, now);
        sending.computeIfAbsent(token, key -> new ArrayList<>()).add(now);
        return uploads.computeIfAbsent(token, key -> {
            byte[] bytes = new byte[16];
            RANDOM.nextBytes(bytes);
            return HexFormat.of().formatHex(bytes);
        });
    }

    /**
     * 応答を受けて、帳簿に付ける。
     *
     * @param started この送りを始めた時刻(⚠ 分からないままの長さは、受け口が番号を覚え始めるより前から数える)
     * @return 次の動き。前の送りが分からないままの 1 枚は、受け口に断られても、サーバを通す道へは流さない
     */
    public UploadReply settle(String token, UploadReply reply, long started, long now) {
        sending.computeIfPresent(token, (key, starts) -> {
            starts.remove((Long) started);
            return starts.isEmpty() ? null : starts;
        });
        switch (reply.kind()) {
            // 最初に分からなくなった送りから数える。受け口も最初の 1 回から数え、その間は同じ答えを返す(押し直すたびに
            // 数え直すと、いつまでも送り直せない)
            case UNKNOWN -> unresolved.putIfAbsent(token, started);
            case RELAY -> {
                if (unresolved(token, now)) {
                    // 今回は流れていないが、前の送りが届いていたかは分からないまま。番号も残す
                    return UploadReply.of(UploadReply.Kind.UNKNOWN, reply.reason());
                }
                uploads.remove(token);
            }
            default -> {
                unresolved.remove(token);
                if (!sending.containsKey(token)) {
                    // 同じ番号の送りがまだ答えを待っている間は、番号を替えない(次の押し直しが別の 1 枚になる)
                    uploads.remove(token);
                }
                if (reply.kind() == UploadReply.Kind.PARTIAL) {
                    posted.put(token, reply.posted().iterator().next());
                }
            }
        }
        return reply;
    }
}
