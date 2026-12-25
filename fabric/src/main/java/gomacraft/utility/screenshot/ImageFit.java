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
 * 撮った PNG を、送れる大きさにする。上限の内なら 1 バイトも変えない。越えたら、まず色を変えずに圧縮し直し、それでも
 * 越えるときだけ JPEG にする。Minecraft に依らない。
 */
public final class ImageFit {
    private static final float[] QUALITIES = {0.95f, 0.9f, 0.75f, 0.6f};

    private ImageFit() {
    }

    /**
     * ⚠ 4K で 1 秒ほどかかることがあるので、主スレッドの外で呼ぶ。
     *
     * @param max  送ってよい大きさ(バイト)
     * @param slow この大きさを送ると待たせすぎるか(真なら、PNG が上限の内でも JPEG にする)
     * @return 送る中身。読めない・どうしても越えるなら空
     */
    public static Optional<byte[]> fit(Path file, long max, LongPredicate slow) {
        try {
            byte[] png = Files.readAllBytes(file);
            Optional<ScreenshotRules.Size> size = ScreenshotRules.size(png);
            if (size.isEmpty() || !ScreenshotRules.acceptable(size.get())) {
                // 縦横は、作り直しても変わらない
                return Optional.empty();
            }
            boolean fits = png.length <= max;
            boolean hurry = slow.test(png.length);
            if (fits && !hurry) {
                return Optional.of(png);
            }
            BufferedImage source = ImageIO.read(file.toFile());
            if (source == null) {
                return Optional.empty();
            }
            BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
            rgb.createGraphics().drawImage(source, 0, 0, null);
            // 半分より小さくなることはまず無いので、2 倍を越えていたら試さない
            if (!hurry && png.length <= max * 2) {
                byte[] packed = PngRepack.pack(rgb);
                if (packed.length <= max && !slow.test(packed.length)) {
                    return Optional.of(packed);
                }
            }
            for (float quality : QUALITIES) {
                byte[] jpeg = jpeg(rgb, quality);
                if (jpeg.length <= max) {
                    return Optional.of(fits && png.length <= jpeg.length ? png : jpeg);
                }
            }
            return Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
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
