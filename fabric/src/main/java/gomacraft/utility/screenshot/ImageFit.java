package gomacraft.utility.screenshot;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.LongPredicate;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * 撮った PNG を、送れる大きさにする。上限の内なら 1 バイトも変えない。越えるとき(と、遅い回線で待たせすぎるとき)は、
 * まず色を変えずに圧縮し直し、それでも足りないときだけ JPEG にする。Minecraft に依らない。
 */
public final class ImageFit {
    private static final float[] QUALITIES = {0.95f, 0.9f, 0.75f, 0.6f};

    private ImageFit() {
    }

    /**
     * ⚠ 4K で 1 秒ほどかかることがあるので、主スレッドの外で呼ぶ。
     *
     * @param max  送ってよい大きさ(バイト)
     * @param slow この大きさを送ると待たせすぎるか(真なら、上限の内でも、待たせすぎない大きさまで小さくしてみる)
     * @return 送る中身。待たせすぎない物が作れなければ、上限の内でいちばん小さい物。それも無い・読めないなら空
     */
    public static Optional<byte[]> fit(Path file, long max, LongPredicate slow) {
        byte[] best = null;
        try {
            byte[] png = Files.readAllBytes(file);
            Optional<ScreenshotRules.Size> size = ScreenshotRules.size(png);
            if (size.isEmpty() || !ScreenshotRules.acceptable(size.get())) {
                // 縦横は、作り直しても変わらない
                return Optional.empty();
            }
            if (png.length <= max) {
                if (!slow.test(png.length)) {
                    return Optional.of(png);
                }
                best = png;
            }
            BufferedImage source = ImageIO.read(file.toFile());
            if (source == null) {
                return Optional.ofNullable(best);
            }
            BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(source, 0, 0, null);
            // 半分より小さくなることはまず無いので、半分でも足りないなら試さない
            long half = png.length / 2;
            if (half <= max && !slow.test(half) && opaque(source)) {
                byte[] packed = PngRepack.pack(rgb);
                if (packed.length <= max && !slow.test(packed.length)) {
                    return Optional.of(packed);
                }
                best = smaller(best, packed, max);
            }
            for (float quality : QUALITIES) {
                byte[] jpeg = jpeg(rgb, quality);
                if (jpeg.length <= max && !slow.test(jpeg.length)) {
                    return Optional.of(jpeg);
                }
                best = smaller(best, jpeg, max);
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            // 作り直せなくても、上限の内の物が在れば送る
        }
        return Optional.ofNullable(best);
    }

    private static byte[] smaller(byte[] best, byte[] made, long max) {
        return made.length <= max && (best == null || made.length < best.length) ? made : best;
    }

    /** 透けた点が 1 つも無いか。⚠ ゲームの書き出しは、透けていなくても透明度の欄を持つので、欄の有無では決めない。 */
    private static boolean opaque(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return true;
        }
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int argb : row) {
                if (argb >>> 24 != 0xFF) {
                    return false;
                }
            }
        }
        return true;
    }

    private static byte[] jpeg(BufferedImage image, float quality) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(quality);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
