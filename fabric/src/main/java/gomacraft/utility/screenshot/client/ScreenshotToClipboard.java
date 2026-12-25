package gomacraft.utility.screenshot.client;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.screenshot_clipboard.Dib;
import gomacraft.utility.features.screenshot_clipboard.ScreenshotClipboard;
import gomacraft.utility.features.screenshot_clipboard.WindowsClipboard;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 保存できたスクリーンショットを、クリップボードに入れる(#219)。「保存しました」の知らせを横で見るだけで、知らせと保存には
 * 手を付けない。仕事は専用のスレッドがする。
 */
public final class ScreenshotToClipboard {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    /** 次に入れる 1 枚。続けて撮ったら、新しいほうに替わる。 */
    private static final AtomicReference<Path> NEXT = new AtomicReference<>();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("gomacraft_utility screenshot clipboard").daemon().factory());

    /** Windows でなければ null。 */
    private static WindowsClipboard clipboard;

    private ScreenshotToClipboard() {
    }

    public static void init() {
        if (Util.getPlatform() == Util.OS.WINDOWS) {
            clipboard = new WindowsClipboard();
        }
    }

    /** バニラの {@code Screenshot.grab} の知らせの受け手を包む(mixin から呼ぶ)。受け手には、来た知らせをそのまま渡す。 */
    public static Consumer<Component> wrap(Consumer<Component> delegate) {
        if (clipboard == null) {
            return delegate;
        }
        return message -> {
            delegate.accept(message);
            Features.guard(ScreenshotClipboard.ID, () -> ShareClient.savedFile(message).ifPresent(file -> {
                if (NEXT.getAndSet(file) == null) {
                    WORKER.execute(ScreenshotToClipboard::next);
                }
            }));
        };
    }

    private static void next() {
        // ⚠ 先に取り出す(機能を切られて何もしなかったときも、次の 1 枚を受けられるように)
        Path file = NEXT.getAndSet(null);
        Features.guard(ScreenshotClipboard.ID, () -> copy(file));
    }

    private static void copy(Path file) {
        try {
            byte[] png = Files.readAllBytes(file);
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) {
                throw new IOException("not an image");
            }
            WindowsClipboard.Result result = clipboard.put(Dib.of(image), png, () -> NEXT.get() != null);
            if (result != WindowsClipboard.Result.DONE && result != WindowsClipboard.Result.SKIPPED) {
                LOGGER.warn("gomacraft_utility: スクリーンショットをクリップボードに入れられなかった({}): {}", result,
                        file.getFileName());
            }
        } catch (IOException | ArithmeticException e) {
            LOGGER.warn("gomacraft_utility: スクリーンショットをクリップボードに入れられなかった: {}", e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
