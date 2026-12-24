package gomacraft.utility.emoji.client;

import com.mojang.blaze3d.platform.NativeImage;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFrames;
import java.util.HashMap;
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
 * 絵文字の絵の作り置き。主スレッドだけが触る(読むのは 4 本の別のスレッド)。
 *
 * <p>読み始めるのは、画面に出そうとしたとき(チャットの行か、選び口)。一覧を受けただけでは取りにいかない。取れなかった
 * ものは {@link #RETRY_MS} の間は「使えない」と答え、チャットの行は文字に戻る。
 */
final class EmojiImages {
    private static final long RETRY_MS = 60_000;
    /** 1 つの絵文字に持つ大きさの数(チャットの行・選び口。GUI の倍率を変えると、古い大きさから捨てる)。 */
    private static final int MAX_SIZES = 4;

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
        /** 読めるまで null。 */
        EmojiFrames frames;
        boolean failed;
        long retryAt;
        final Map<Integer, Scaled> sizes = new LinkedHashMap<>();
    }

    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(4, 4, 10, TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(), r -> {
                Thread thread = new Thread(r, "gomacraft_utility emoji");
                thread.setDaemon(true);
                return thread;
            });

    static {
        IO.allowCoreThreadTimeOut(true);
    }

    private static final Map<String, Entry> ENTRIES = new HashMap<>();
    private static int generation;
    private static int textures;
    private static boolean warned;

    private EmojiImages() {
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

    /** {@code size} 点四方の絵。まだ無ければ null を返し、初めてなら読み始める。 */
    static Scaled get(String id, boolean animated, int size) {
        Entry entry = ENTRIES.get(id);
        if (entry == null) {
            entry = new Entry();
            ENTRIES.put(id, entry);
            load(id, animated, entry);
        }
        if (entry.frames == null) {
            return null;
        }
        Scaled scaled = entry.sizes.get(size);
        if (scaled == null) {
            while (entry.sizes.size() >= MAX_SIZES) {
                Iterator<Scaled> eldest = entry.sizes.values().iterator();
                release(eldest.next());
                eldest.remove();
            }
            scaled = upload(entry.frames, size);
            entry.sizes.put(size, scaled);
        }
        return scaled;
    }

    private static void load(String id, boolean animated, Entry entry) {
        int started = generation;
        Minecraft mc = Minecraft.getInstance();
        IO.execute(() -> {
            EmojiFrames frames = null;
            Throwable error = null;
            try {
                frames = EmojiFetcher.load(id, animated);
            } catch (Throwable t) {
                error = t;
            }
            EmojiFrames result = frames;
            Throwable failure = error;
            mc.execute(() -> {
                if (started == generation) {
                    finish(entry, result, failure);
                }
            });
        });
    }

    private static void finish(Entry entry, EmojiFrames frames, Throwable error) {
        if (error == null) {
            entry.frames = frames;
            return;
        }
        entry.failed = true;
        entry.retryAt = error instanceof EmojiFetcher.GoneException ? Long.MAX_VALUE : Util.getMillis() + RETRY_MS;
        if (!warned) {
            warned = true;
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: 絵文字の絵を取れないものがある(文字のまま出す): {}", error.toString());
        }
        // 絵の場所を空けて待っていた行を、文字に戻す
        EmojiClient.relayoutChat();
    }

    private static Scaled upload(EmojiFrames source, int size) {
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
        IO.getQueue().clear();
        for (Entry entry : ENTRIES.values()) {
            entry.sizes.values().forEach(EmojiImages::release);
        }
        ENTRIES.clear();
    }
}
