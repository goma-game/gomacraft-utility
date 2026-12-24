package gomacraft.utility.screenshot.direct;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * クライアントの側の、直に送るための帳簿: 今の接続の切符・送りの番号・片方だけ投稿できた 1 枚。主スレッドだけが触る。
 * Minecraft に依らない。
 */
public final class UploadLedger {
    /**
     * 受け取った切符を使う長さ(ミリ秒)。⚠ 切符の期限({@link UploadTicket#LIFE_SECONDS})より短くし、進むだけの時計で
     * 数える(遊ぶ人の PC の時計はずれていることがあるので、切符の中の時刻は見ない)。
     */
    static final long USABLE_MILLIS = 570_000;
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
    private long receivedAt;
    /** 札と行き先 → 送りの番号。結果がはっきりするまで同じ番号を使う(受け口が、同じ番号を 2 度は流さない)。 */
    private final Map<String, String> uploads = bounded();
    /** 札 → もう投稿できた側(両方へ頼んで、片方だけ通ったとき)。 */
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
    public boolean receive(Object from, String url, String ticket, long now) {
        connection = from;
        receivedAt = now;
        pass = null;
        if (url.isEmpty()) {
            return true;
        }
        if (from == null || !UploadConfig.usableUrl(url) || !UploadTicket.FORM.matcher(ticket).matches()) {
            return false;
        }
        pass = new Pass(url, ticket);
        return true;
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

    /** この 1 枚と行き先の、送りの番号。 */
    public String upload(String token, Target target) {
        return uploads.computeIfAbsent(token + "/" + target.key(), key -> {
            byte[] bytes = new byte[16];
            RANDOM.nextBytes(bytes);
            return HexFormat.of().formatHex(bytes);
        });
    }

    /** 応答を受けた。はっきりした結果なら番号を忘れ、片方だけなら済んだ側を覚える。 */
    public void settle(String token, Target target, UploadReply reply) {
        if (reply.kind() != UploadReply.Kind.UNKNOWN) {
            uploads.remove(token + "/" + target.key());
        }
        if (reply.kind() == UploadReply.Kind.PARTIAL) {
            posted.put(token, reply.posted().iterator().next());
        }
    }
}
