package gomacraft.utility.screenshot.server;

import gomacraft.utility.screenshot.ScreenshotComment;
import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Result;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 受けている途中の送りの帳簿(サーバの主スレッドだけが触る)。Minecraft に依らないので JUnit で確かめる。
 *
 * <p>守り(悪意のクライアントを前提にする): 1 人 1 本・全体で {@link ScreenshotRules#MAX_IN_FLIGHT} 本まで、
 * 1 本を始めたら {@link ScreenshotRules#COOLDOWN_MILLIS} は次を始めない、最初の切れ端で全体の大きさを宣言させて
 * 上限を超えたら断る、順番どおりでない・大きさが合わない切れ端はその送りごと捨てる。
 */
public final class InboxState {
    /** 切れ端を受けた結果。{@code result} が空でなければ返事を出す。{@code done} は揃った 1 枚({@code comment} は空もある)。 */
    public record Step(Result result, byte[] done, ScreenshotRules.Target target, String comment) {
        static Step reply(Result result) {
            return new Step(result, null, null, "");
        }

        static Step quiet() {
            return new Step(null, null, null, "");
        }
    }

    private record Pending(int upload, String text) {
    }

    private static final class Upload {
        final int id;
        final int total;
        final byte[] data;
        final int target;
        final String comment;
        /** 最後に切れ端を受けた時刻(止まった送りを捨てる目安)。 */
        long last;
        int next;

        Upload(int id, int total, int target, String comment, long now) {
            this.id = id;
            this.total = total;
            this.target = target;
            this.comment = comment;
            this.data = new byte[total];
            this.last = now;
        }
    }

    private final Map<UUID, Upload> uploads = new HashMap<>();
    private final Map<UUID, Long> lastStart = new HashMap<>();
    /** 切れ端より先に届いたコメント(1 人 1 つ。次の最初の切れ端で使うか捨てる)。 */
    private final Map<UUID, Pending> comments = new HashMap<>();
    /** 揃って、置き場へ書いている途中の数(書き終えたら {@link #written} で減らす)。 */
    private int writing;

    /** 続く送り {@code upload} に付けるコメントを受ける。 */
    public void comment(UUID player, int upload, String text) {
        comments.put(player, new Pending(upload, text));
    }

    /** 置き場の答えが決まっている形(試験が使う)。 */
    Step accept(UUID player, int upload, int total, int index, int target, byte[] data, long now, boolean spoolFull) {
        return accept(player, upload, total, index, target, data, now, () -> spoolFull ? Result.SPOOL_FULL : null);
    }

    /**
     * 1 個の切れ端を受ける。
     *
     * @param spool 置き場が受けられない理由(受けられれば null)。最初の切れ端で、間隔・本数・大きさ・画像の印の確かめを
     *              全部通ったときにだけ問う(断ると決まっている送りのために、置き場のフォルダを読まない —— #241)
     */
    public Step accept(UUID player, int upload, int total, int index, int target, byte[] data, long now,
            Supplier<Result> spool) {
        Upload current = uploads.get(player);
        if (index == 0) {
            Pending pending = comments.remove(player);
            String comment = pending != null && pending.upload == upload ? pending.text : "";
            if (current != null) {
                return Step.reply(Result.BUSY);
            }
            Long last = lastStart.get(player);
            if (last != null && now - last < ScreenshotRules.COOLDOWN_MILLIS) {
                return Step.reply(Result.COOLDOWN);
            }
            if (uploads.size() + writing >= ScreenshotRules.MAX_IN_FLIGHT) {
                return Step.reply(Result.BUSY);
            }
            if (ScreenshotRules.Target.of(target).isEmpty()) {
                // 知らない行き先は受けない(チャンネルを選ぶのはサーバの外の Bot の宣言だけ)
                return Step.reply(Result.BROKEN);
            }
            if (!ScreenshotComment.valid(comment)) {
                // コメントだけを捨てて通さない(黙って落ちたことになる)
                return Step.reply(Result.BROKEN);
            }
            if (!ScreenshotRules.acceptableTotal(total)) {
                return Step.reply(Result.TOO_LARGE);
            }
            if (ScreenshotRules.sniff(data).isEmpty()) {
                return Step.reply(Result.BAD_IMAGE);
            }
            Result blocked = spool.get();
            if (blocked != null) {
                return Step.reply(blocked);
            }
            current = new Upload(upload, total, target, comment, now);
            uploads.put(player, current);
            lastStart.put(player, now);
        } else if (current == null || current.id != upload) {
            // 捨てた送りの残り・古い送りの切れ端(返事は出さない —— 同じ理由を何度も返さない)
            return Step.quiet();
        }
        if (total != current.total || target != current.target || index != current.next
                || data.length != ScreenshotRules.chunkLength(current.total, index)) {
            uploads.remove(player);
            return Step.reply(Result.BROKEN);
        }
        System.arraycopy(data, 0, current.data, index * ScreenshotRules.CHUNK_BYTES, data.length);
        current.next++;
        current.last = now;
        if (current.next < ScreenshotRules.chunkCount(current.total)) {
            return Step.quiet();
        }
        uploads.remove(player);
        writing++;
        return new Step(null, current.data, ScreenshotRules.Target.of(current.target).orElseThrow(),
                current.comment);
    }

    /** 揃った 1 枚を書き終えた(成否によらず呼ぶ)。 */
    public void written() {
        if (writing > 0) {
            writing--;
        }
    }

    /** 捨てた送り(返事の宛先)。 */
    public record Dropped(UUID player, int upload) {
    }

    /**
     * 最後の切れ端から {@link ScreenshotRules#TIMEOUT_MILLIS} 届かない送りを捨てる。捨てた送りを返す
     * (呼び手は BROKEN を返す —— 送る側が待ち続けないように)。
     */
    public java.util.List<Dropped> prune(long now) {
        java.util.List<Dropped> dropped = new java.util.ArrayList<>();
        uploads.entrySet().removeIf(e -> {
            if (now - e.getValue().last > ScreenshotRules.TIMEOUT_MILLIS) {
                dropped.add(new Dropped(e.getKey(), e.getValue().id));
                return true;
            }
            return false;
        });
        lastStart.values().removeIf(t -> now - t > ScreenshotRules.COOLDOWN_MILLIS);
        return dropped;
    }

    /** 抜けた人の途中の送りを捨てる。 */
    public void forget(UUID player) {
        comments.remove(player);
        uploads.remove(player);
    }

    /** 送信途中で機能が止まったときに一致するアップロードだけを捨て、応答対象なら true を返す。 */
    public boolean abortUpload(UUID player, int upload) {
        Upload current = uploads.get(player);
        if (current != null && current.id == upload) {
            uploads.remove(player);
            return true;
        }
        return false;
    }

    int inFlight() {
        return uploads.size() + writing;
    }
}
