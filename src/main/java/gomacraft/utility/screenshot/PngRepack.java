package gomacraft.utility.screenshot;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * PNG を、色を 1 点も変えずに小さく書き直す。ゲームの書き出しは圧縮が弱く、4K の実物で 3 割ほど縮んだ。Minecraft に
 * 依らない。
 */
final class PngRepack {
    /** ⚠ 6 以上は、ほとんど小さくならないのに数倍かかる(実測)。 */
    private static final int LEVEL = 4;
    private static final int FILTERS = 5;

    private PngRepack() {
    }

    /** @param image 透けない絵(透明度は書かない) */
    static byte[] pack(BufferedImage image) throws IOException {
        int width = image.getWidth();
        int height = image.getHeight();
        ByteArrayOutputStream pixels = new ByteArrayOutputStream(width * height);
        Deflater deflater = new Deflater(LEVEL);
        try {
            byte[] buffer = new byte[1 << 16];
            int[] argb = new int[width];
            byte[] above = new byte[width * 3];
            byte[] row = new byte[width * 3];
            // 先頭の 1 バイトはフィルタの番号
            byte[][] lines = new byte[FILTERS][width * 3 + 1];
            for (int y = 0; y < height; y++) {
                image.getRGB(0, y, width, 1, argb, 0, width);
                for (int x = 0; x < width; x++) {
                    row[x * 3] = (byte) (argb[x] >> 16);
                    row[x * 3 + 1] = (byte) (argb[x] >> 8);
                    row[x * 3 + 2] = (byte) argb[x];
                }
                deflater.setInput(best(row, above, lines));
                while (!deflater.needsInput()) {
                    pixels.write(buffer, 0, deflater.deflate(buffer));
                }
                byte[] swap = above;
                above = row;
                row = swap;
            }
            deflater.finish();
            while (!deflater.finished()) {
                pixels.write(buffer, 0, deflater.deflate(buffer));
            }
        } finally {
            deflater.end();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(pixels.size() + 64);
        DataOutputStream data = new DataOutputStream(out);
        data.writeLong(0x89504E470D0A1A0AL);
        ByteArrayOutputStream header = new ByteArrayOutputStream();
        DataOutputStream fields = new DataOutputStream(header);
        fields.writeInt(width);
        fields.writeInt(height);
        // 1 色 8 bit・RGB・決まった圧縮とフィルタの方式・飛び越しなし
        fields.write(new byte[] {8, 2, 0, 0, 0});
        chunk(data, "IHDR", header.toByteArray());
        chunk(data, "IDAT", pixels.toByteArray());
        chunk(data, "IEND", new byte[0]);
        return out.toByteArray();
    }

    /** 残りの絶対値の和がいちばん小さいフィルタの行(PNG の仕様が勧める選び方)。 */
    private static byte[] best(byte[] row, byte[] above, byte[][] lines) {
        byte[] best = lines[0];
        long least = Long.MAX_VALUE;
        for (int filter = 0; filter < FILTERS; filter++) {
            byte[] line = lines[filter];
            line[0] = (byte) filter;
            long sum = 0;
            for (int i = 0; i < row.length; i++) {
                int left = i >= 3 ? row[i - 3] & 0xFF : 0;
                int up = above[i] & 0xFF;
                int guess = switch (filter) {
                    case 1 -> left;
                    case 2 -> up;
                    case 3 -> (left + up) / 2;
                    case 4 -> paeth(left, up, i >= 3 ? above[i - 3] & 0xFF : 0);
                    default -> 0;
                };
                line[i + 1] = (byte) (row[i] - guess);
                sum += Math.abs(line[i + 1]);
            }
            if (sum < least) {
                least = sum;
                best = line;
            }
        }
        return best;
    }

    private static int paeth(int left, int up, int corner) {
        int byLeft = Math.abs(up - corner);
        int byUp = Math.abs(left - corner);
        int byCorner = Math.abs(left + up - 2 * corner);
        return byLeft <= byUp && byLeft <= byCorner ? left : byUp <= byCorner ? up : corner;
    }

    private static void chunk(DataOutputStream out, String type, byte[] body) throws IOException {
        byte[] name = type.getBytes(StandardCharsets.US_ASCII);
        CRC32 sum = new CRC32();
        sum.update(name);
        sum.update(body);
        out.writeInt(body.length);
        out.write(name);
        out.write(body);
        out.writeInt((int) sum.getValue());
    }
}
