package gomacraft.utility.emoji.client;

import com.mojang.blaze3d.platform.NativeImage;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFrames;
import gomacraft.utility.emoji.UnicodeEmojis;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.GlyphRenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import org.slf4j.LoggerFactory;

/**
 * 絵文字の絵の作り置き。主スレッドだけが触る(取るのと、画面の大きさへ縮めるのは別のスレッド。主スレッドは GPU へ渡すだけ)。
 *
 * <p>ふつうの絵文字は jar の中から、カスタム絵文字は Discord から読む。読み始めるのは、画面に出そうとしたとき(チャットの行か、
 * 選び口)。一覧を受けただけでは取りにいかない。取れなかったものは {@link #RETRY_MS} の間は「使えない」と答え、チャットの行は
 * 文字に戻る。
 */
final class EmojiImages {
    private static final long RETRY_MS = 60_000;
    /** 1 つの絵文字に持つ大きさの数(チャットの行・選び口。GUI の倍率を変えると、古い大きさから捨てる)。 */
    private static final int MAX_SIZES = 4;
    /** 持っておく絵文字の数。越えたら、しばらく描いていない物から捨てる(選び口を端まで送っても増え続けない)。 */
    private static final int MAX_ENTRIES = 400;
    private static final long KEEP_MS = 2_000;

    /** 画面の点の数に合わせて縮めた絵。コマを縦に並べた 1 枚で、描くときに今のコマの場所を見る。 */
    record Scaled(Identifier location, DynamicTexture texture, GlyphRenderTypes renderTypes, EmojiFrames source) {
        /** 今のコマの上の端(0〜1)。 */
        float top() {
            return (float) source.at(Util.getMillis()) / source.frames().size();
        }

        /** コマ 1 つの高さ(0〜1)。 */
        float height() {
            return 1f / source.frames().size();
        }
    }

    private static final class Entry {
        final String id;
        final boolean animated;
        /** 取れるまで null。 */
        EmojiFrames frames;
        /** 取っている・縮めている途中か(1 つの絵文字で同時に 1 つだけ)。 */
        boolean busy;
        boolean failed;
        long retryAt;
        long usedAt;
        final Map<Integer, Scaled> sizes = new LinkedHashMap<>();

        Entry(String id, boolean animated) {
            this.id = id;
            this.animated = animated;
        }
    }

    private static final ThreadPoolExecutor NETWORK = pool(4);
    /** jar の中の絵を読む・もう取ってある絵を縮める(通信の待ちの後ろに並ばせない)。 */
    private static final ThreadPoolExecutor LOCAL = pool(1);

    /** 描いた順(古いものが先)。 */
    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>(16, 0.75f, true);
    private static int generation;
    private static int textures;
    private static boolean warned;
    /** 取れなかった物のうち、いちばん早く取り直せる時刻。 */
    private static long nextRetry = Long.MAX_VALUE;

    private EmojiImages() {
    }

    private static ThreadPoolExecutor pool(int threads) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(threads, threads, 10, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(), r -> {
                    Thread thread = new Thread(r, "gomacraft_utility emoji");
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** 絵で出してよいか。取れなかったばかりのものは false(まだ問われていないもの・読んでいる途中は true)。 */
    static boolean usable(String id) {
        Entry entry = ENTRIES.get(id);
        if (entry == null || !entry.failed) {
            return true;
        }
        if (Util.getMillis() < entry.retryAt) {
            return false;
        }
        ENTRIES.remove(id);
        return true;
    }

    /** 取り直してよい物が出たか(その時刻ごとに 1 度だけ true)。文字に戻した行を、絵に分け直すきっかけ。 */
    static boolean retryDue() {
        long now = Util.getMillis();
        if (now < nextRetry) {
            return false;
        }
        nextRetry = ENTRIES.values().stream().filter(entry -> entry.failed && entry.retryAt > now)
                .mapToLong(entry -> entry.retryAt).min().orElse(Long.MAX_VALUE);
        return true;
    }

    /** {@code size} 点四方の絵。まだ無ければ null を返し、用意を始める。 */
    static Scaled get(String id, boolean animated, int size) {
        Entry entry = ENTRIES.get(id);
        if (entry == null) {
            entry = new Entry(id, animated);
            entry.usedAt = Util.getMillis();
            ENTRIES.put(id, entry);
            trim();
        }
        entry.usedAt = Util.getMillis();
        Scaled scaled = entry.sizes.get(size);
        if (scaled == null && !entry.busy && !entry.failed) {
            load(entry, size);
        }
        return scaled;
    }

    private static void trim() {
        Iterator<Entry> eldest = ENTRIES.values().iterator();
        while (ENTRIES.size() > MAX_ENTRIES) {
            Entry entry = eldest.next();
            if (Util.getMillis() - entry.usedAt < KEEP_MS) {
                return;
            }
            eldest.remove();
            entry.sizes.values().forEach(EmojiImages::release);
        }
    }

    private static void load(Entry entry, int size) {
        entry.busy = true;
        int started = generation;
        EmojiFrames known = entry.frames;
        Minecraft mc = Minecraft.getInstance();
        // カスタム絵文字の ID は数字だけ、ふつうの絵文字の id は「分類/番号」
        boolean unicode = entry.id.indexOf('/') >= 0;
        (known != null || unicode ? LOCAL : NETWORK).execute(() -> {
            EmojiFrames frames = known;
            NativeImage image = null;
            Throwable error = null;
            try {
                if (frames == null) {
                    frames = unicode ? UnicodeEmojis.image(entry.id) : EmojiFetcher.load(entry.id, entry.animated);
                }
                image = shrink(frames, size);
            } catch (Throwable t) {
                error = t;
            }
            EmojiFrames source = frames;
            NativeImage result = image;
            Throwable failure = error;
            mc.execute(() -> finish(entry, started, size, source, result, failure));
        });
    }

    private static void finish(Entry entry, int started, int size, EmojiFrames frames, NativeImage image,
            Throwable error) {
        entry.busy = false;
        if (started != generation || ENTRIES.get(entry.id) != entry) {
            // 捨てた後に届いた絵は、使わずに閉じる
            if (image != null) {
                image.close();
            }
            return;
        }
        if (error != null) {
            fail(entry, error);
            return;
        }
        entry.frames = frames;
        while (entry.sizes.size() >= MAX_SIZES) {
            Iterator<Scaled> eldest = entry.sizes.values().iterator();
            release(eldest.next());
            eldest.remove();
        }
        entry.sizes.put(size, upload(frames, image));
    }

    private static void fail(Entry entry, Throwable error) {
        entry.failed = true;
        if (error instanceof EmojiFetcher.NoImageException) {
            entry.retryAt = Long.MAX_VALUE;
        } else {
            entry.retryAt = Util.getMillis() + RETRY_MS;
            nextRetry = Math.min(nextRetry, entry.retryAt);
        }
        if (!warned) {
            warned = true;
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: 絵文字の絵を取れないものがある(文字のまま出す): {}", error.toString());
        }
        // 絵の場所を空けて待っていた行を、文字に戻す
        EmojiClient.relayoutChat();
    }

    /** コマを縮めて縦に並べる。⚠ 返した絵を閉じるのは呼ぶ側。 */
    private static NativeImage shrink(EmojiFrames source, int size) {
        int count = source.frames().size();
        NativeImage image = new NativeImage(NativeImage.Format.RGBA, size, size * count, false);
        for (int frame = 0; frame < count; frame++) {
            int[] argb = source.frames().get(frame).fit(size);
            for (int i = 0; i < argb.length; i++) {
                // ARGB → ABGR(NativeImage の並び)
                int p = argb[i];
                image.setPixelABGR(i % size, frame * size + i / size,
                        (p & 0xFF00FF00) | ((p >> 16) & 0xFF) | ((p & 0xFF) << 16));
            }
        }
        return image;
    }

    private static Scaled upload(EmojiFrames source, NativeImage image) {
        DynamicTexture texture = new DynamicTexture(() -> GomacraftUtility.MOD_ID + " emoji", image);
        Identifier location = Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "emoji/" + textures++);
        Minecraft.getInstance().getTextureManager().register(location, texture);
        return new Scaled(location, texture, GlyphRenderTypes.createForColorTexture(location), source);
    }

    private static void release(Scaled scaled) {
        Minecraft.getInstance().getTextureManager().release(scaled.location());
    }

    /** 全部を捨てる(接続が替わったとき・機能を止めたとき)。待っている分は始めず、途中の分は届いても使わない。 */
    static void clear() {
        generation++;
        nextRetry = Long.MAX_VALUE;
        NETWORK.getQueue().clear();
        LOCAL.getQueue().clear();
        for (Entry entry : ENTRIES.values()) {
            entry.sizes.values().forEach(EmojiImages::release);
        }
        ENTRIES.clear();
    }
}
