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
    /** 縮めた絵の長い辺は、これより小さくする(4K のままだと 1 枚で約 33 MB を GPU に置く。フル HD は縮めない)。 */
    private static final int SMALL = 1921;
    /** 元の大きさの絵でも、長い辺はこれより小さくする(GPU が受ける大きさの上限)。 */
    private static final int LARGEST = 16384;
    private static int count;

    /** 読めた絵と、縮める前の大きさ。 */
    record Loaded(NativeImage image, int width, int height) {
    }

    private ScreenshotPreview() {
    }

    /**
     * 主スレッドの外で読み、主スレッドで渡す。読めなければ null を渡す。⚠ 渡した絵を閉じるのは受け手。
     *
     * @param full 元の大きさのまま読むか
     */
    static void load(Path file, boolean full, Consumer<Loaded> done) {
        CompletableFuture.supplyAsync(() -> read(file, full ? LARGEST : SMALL), Util.ioPool())
                .exceptionally(error -> null)
                .thenAcceptAsync(done, Minecraft.getInstance());
    }

    private static Loaded read(Path file, int limit) {
        try {
            BufferedImage image = ImageIO.read(file.toFile());
            if (image == null) {
                return null;
            }
            int width = image.getWidth();
            int height = image.getHeight();
            // 半分ずつ縮める(一度に縮めると、細い線や字が欠ける)
            while (Math.max(image.getWidth(), image.getHeight()) >= limit) {
                BufferedImage half = new BufferedImage(Math.max(1, image.getWidth() / 2),
                        Math.max(1, image.getHeight() / 2), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = half.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(image, 0, 0, half.getWidth(), half.getHeight(), null);
                g.dispose();
                image = half;
            }
            return new Loaded(ImageFetcher.toNative(image), width, height);
        } catch (IOException e) {
            return null;
        }
    }

    /** 絵を登録する(主スレッドで)。落ちたら絵を閉じて null。 */
    static Identifier register(NativeImage image) {
        return ChatImageCache.register(image, Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID,
                "screenshot_preview/" + (count++)));
    }
}
