package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.screenshot.ScreenshotRules.Format;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ImageFitTest {
    /** 上限の内ならそのまま → 色を変えない圧縮し直し → JPEG の順。遅い回線では、上限の内でも JPEG。 */
    @Test
    void thePictureIsKeptAsLongAsItFits(@TempDir Path folder) throws Exception {
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(1);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 400; x++) {
                int grain = random.nextInt(4);
                image.setRGB(x, y, (x / 2 + grain) << 16 | (y / 2 + grain) << 8 | (x + y) / 4 + grain);
            }
        }
        // 圧縮の弱い PNG(ゲームの書き出しの代わり)
        Path file = folder.resolve("a.png");
        var writer = ImageIO.getImageWritersByFormatName("png").next();
        try (var out = ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(1);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        byte[] png = Files.readAllBytes(file);

        assertArrayEquals(png, ImageFit.fit(file, png.length, size -> false).orElseThrow());

        byte[] packed = ImageFit.fit(file, png.length - 1, size -> false).orElseThrow();
        assertEquals(Optional.of(Format.PNG), ScreenshotRules.sniff(packed));
        assertTrue(packed.length < png.length);
        BufferedImage back = ImageIO.read(new ByteArrayInputStream(packed));
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 400; x++) {
                assertEquals(image.getRGB(x, y), back.getRGB(x, y));
            }
        }

        byte[] jpeg = ImageFit.fit(file, packed.length - 1, size -> false).orElseThrow();
        assertEquals(Optional.of(Format.JPEG), ScreenshotRules.sniff(jpeg));
        assertTrue(jpeg.length < packed.length);
        assertEquals(Optional.of(Format.JPEG),
                ScreenshotRules.sniff(ImageFit.fit(file, png.length, size -> size == png.length).orElseThrow()));
        assertTrue(ImageFit.fit(file, 100, size -> false).isEmpty());
    }
}
