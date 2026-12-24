package gomacraft.utility.emoji;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.IndexColorModel;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * 絵文字の絵(止まった絵なら 1 コマ)。Minecraft に依らない。
 *
 * @param frames コマ(1 つ以上)
 * @param ends   コマごとの、終わりの時刻(始めからのミリ秒)
 */
public record EmojiFrames(List<EmojiPixels> frames, long[] ends) {
    /** 絵の辺の上限(取りにいくときに頼む大きさの 2 倍)。 */
    private static final int MAX_SIDE = 128;
    /** 読むコマの上限と、残すコマの上限(多ければ間引く。1 枚の縦長の絵にまとめるので、長くしすぎない)。 */
    private static final int MAX_READ = 400;
    private static final int MAX_FRAMES = 60;
    private static final String GIF_FRAME = "javax_imageio_gif_image_1.0";

    /** その時刻({@code System.nanoTime} などの進む時計のミリ秒)に見せるコマの番号。 */
    public int at(long millis) {
        long time = Math.floorMod(millis, ends[ends.length - 1]);
        int i = 0;
        while (time >= ends[i]) {
            i++;
        }
        return i;
    }

    /** {@code format} は ImageIO の読み手の名前({@code png} か {@code gif})。違う形の絵は断る。 */
    public static EmojiFrames decode(byte[] data, String format) throws IOException {
        ImageReader reader = ImageIO.getImageReadersByFormatName(format).next();
        try (ImageInputStream stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            reader.setInput(stream);
            return format.equals("gif") ? gif(reader) : still(reader);
        } catch (RuntimeException e) {
            // 壊れた絵で、読み手が範囲の外などの例外を投げることがある
            throw new IOException(e);
        } finally {
            reader.dispose();
        }
    }

    private static EmojiFrames still(ImageReader reader) throws IOException {
        // ⚠ 読む前に頭の大きさを見る(小さなファイルでも、広げると大きな絵になりうる)
        checkSize(reader.getWidth(0), reader.getHeight(0));
        return new EmojiFrames(List.of(pixels(reader.read(0))), new long[] {1000});
    }

    private static EmojiFrames gif(ImageReader reader) throws IOException {
        IIOMetadataNode screen = child((IIOMetadataNode) reader.getStreamMetadata()
                .getAsTree("javax_imageio_gif_stream_1.0"), "LogicalScreenDescriptor");
        int width = number(screen, "logicalScreenWidth");
        int height = number(screen, "logicalScreenHeight");
        checkSize(width, height);
        int count = Math.min(reader.getNumImages(true), MAX_READ);
        int step = (count + MAX_FRAMES - 1) / MAX_FRAMES;

        BufferedImage canvas = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        List<EmojiPixels> frames = new ArrayList<>();
        List<Long> ends = new ArrayList<>();
        long time = 0;
        for (int i = 0; i < count; i++) {
            checkSize(reader.getWidth(i), reader.getHeight(i));
            IIOMetadataNode frame = (IIOMetadataNode) reader.getImageMetadata(i).getAsTree(GIF_FRAME);
            IIOMetadataNode place = child(frame, "ImageDescriptor");
            IIOMetadataNode control = child(frame, "GraphicControlExtension");
            int x = number(place, "imageLeftPosition");
            int y = number(place, "imageTopPosition");
            String disposal = control == null ? "" : control.getAttribute("disposalMethod");
            BufferedImage before = disposal.equals("restoreToPrevious") ? copy(canvas) : null;

            BufferedImage part = reader.read(i);
            Graphics2D graphics = canvas.createGraphics();
            graphics.drawImage(part, x, y, null);
            // 間引くときは、消えたコマの時間を残すコマに足す
            int delay = control == null ? 0 : number(control, "delayTime") * 10;
            time += delay < 20 ? 100 : delay;
            if (i % step == 0) {
                frames.add(pixels(canvas));
                ends.add(time);
            } else {
                ends.set(ends.size() - 1, time);
            }
            if (disposal.equals("restoreToBackgroundColor")) {
                graphics.setComposite(AlphaComposite.Clear);
                graphics.fillRect(x, y, part.getWidth(), part.getHeight());
            }
            graphics.dispose();
            if (before != null) {
                canvas = before;
            }
        }
        if (frames.isEmpty()) {
            throw new IOException("no frames");
        }
        return new EmojiFrames(List.copyOf(frames), ends.stream().mapToLong(Long::longValue).toArray());
    }

    private static void checkSize(int width, int height) throws IOException {
        if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE) {
            throw new IOException("size " + width + "x" + height);
        }
    }

    private static BufferedImage copy(BufferedImage image) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        out.setData(image.getData());
        return out;
    }

    private static EmojiPixels pixels(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        ColorModel model = image.getColorModel();
        if (model instanceof IndexColorModel || model.getColorSpace().getType() != ColorSpace.TYPE_GRAY) {
            return new EmojiPixels(width, height, image.getRGB(0, 0, width, height, null, 0, width));
        }
        // ⚠ 灰色だけの絵を getRGB で読むと、Java が明るさを変換して白っぽくなる。元の値をそのまま使う
        Raster raster = image.getRaster();
        int shift = model.getComponentSize(0) - 8;
        int[] argb = new int[width * height];
        for (int i = 0; i < argb.length; i++) {
            int gray = raster.getSample(i % width, i / width, 0) >> shift;
            int alpha = model.hasAlpha() ? raster.getSample(i % width, i / width, 1) >> shift : 0xFF;
            argb[i] = alpha << 24 | gray << 16 | gray << 8 | gray;
        }
        return new EmojiPixels(width, height, argb);
    }

    /** 無ければ null。 */
    private static IIOMetadataNode child(IIOMetadataNode parent, String name) {
        return (IIOMetadataNode) parent.getElementsByTagName(name).item(0);
    }

    private static int number(IIOMetadataNode node, String attribute) {
        return Integer.parseInt(node.getAttribute(attribute));
    }
}
