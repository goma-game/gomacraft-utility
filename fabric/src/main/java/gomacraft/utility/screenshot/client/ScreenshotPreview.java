package gomacraft.utility.screenshot.client;

import com.mojang.blaze3d.platform.NativeImage;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.chatimage.client.ChatImageCache;
import gomacraft.utility.chatimage.client.ImageFetcher;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * 手元のスクショを、確かめの画面に出す絵にする。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した。違うのは型の名前と、書き終わりを待たないこと(ボタンが出るのは
 * 画像を書いた後 —— {@code ShareClient#wrap})。
 */
final class ScreenshotPreview {
    /** 縮めた絵の点の数の上限(4K ちょうど。GPU に約 33 MB)。 */
    private static final long MAX_PIXELS = 3840L * 2160;
    /** 元の大きさの絵でも、長い辺はこれを越えない(GPU が受ける大きさの上限)。 */
    private static final int LARGEST = 16384;
    private static int count;

    /** 読めた絵と、縮める前の大きさ。 */
    record Loaded(NativeImage image, int width, int height) {
    }

    private ScreenshotPreview() {
    }

    /**
     * 出す大きさ(画面の点の数)に合わせて縮めて読む。主スレッドの外で読み、主スレッドで渡す。読めなければ null を渡す。
     * ⚠ 渡した絵を閉じるのは受け手。
     */
    static void load(Path file, int maxWidth, int maxHeight, Consumer<Loaded> done) {
        start(() -> read(file, maxWidth, maxHeight, MAX_PIXELS), done);
    }

    /** 元の大きさのまま読む({@link #load} と同じ約束)。 */
    static void loadFull(Path file, Consumer<Loaded> done) {
        start(() -> read(file, LARGEST, LARGEST, Long.MAX_VALUE), done);
    }

    private static void start(Supplier<Loaded> read, Consumer<Loaded> done) {
        CompletableFuture.supplyAsync(read, Util.ioPool())
                .exceptionally(error -> null)
                .thenAcceptAsync(done, Minecraft.getInstance());
    }

    private static Loaded read(Path file, int maxWidth, int maxHeight, long maxPixels) {
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                return null;
            }
            int width = image.getWidth();
            int height = image.getHeight();
            double scale = Math.min(Math.min((double) maxWidth / width, (double) maxHeight / height),
                    Math.sqrt((double) maxPixels / ((double) width * height)));
            if (scale < 1) {
                image = shrink(image, Math.max(1, (int) Math.round(width * scale)),
                        Math.max(1, (int) Math.round(height * scale)));
            }
            return new Loaded(ImageFetcher.toNative(image), width, height);
        } catch (IOException e) {
            return null;
        }
    }

    /** 半分ずつ縮めてから、決まった大きさにする(一度に縮めると、細い線や字が欠ける)。 */
    private static BufferedImage shrink(BufferedImage image, int width, int height) {
        while (image.getWidth() > width || image.getHeight() > height) {
            int nextWidth = Math.max(width, (image.getWidth() + 1) / 2);
            int nextHeight = Math.max(height, (image.getHeight() + 1) / 2);
            BufferedImage next = new BufferedImage(nextWidth, nextHeight, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, nextWidth, nextHeight, null);
            g.dispose();
            image = next;
        }
        return image;
    }

    /** 絵を登録する(主スレッドで)。落ちたら絵を閉じて null。 */
    static Identifier register(NativeImage image) {
        return ChatImageCache.register(image, Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID,
                "screenshot_preview/" + (count++)));
    }
}
