package gomacraft.utility.features.screenshot_clipboard;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * 画像を、Windows のクリップボードの CF_DIB の形(ファイルの頭の無い BMP)にする。Minecraft に依らない。
 *
 * <p>1 点 24 bit にする: 32 bit の形は、4 つ目の byte を透明度と読む相手と読まない相手がいて、見え方が分かれる。
 */
public final class Dib {
    /** {@code BITMAPINFOHEADER} の大きさ。 */
    private static final int HEADER = 40;

    private Dib() {
    }

    /** @throws ArithmeticException 大きすぎて入らない */
    public static byte[] of(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        // 行の長さは 4 の倍数に詰める
        int stride = Math.addExact(Math.multiplyExact(width, 3), 3) & ~3;
        int pixels = Math.multiplyExact(stride, height);
        ByteBuffer out = ByteBuffer.allocate(Math.addExact(HEADER, pixels)).order(ByteOrder.LITTLE_ENDIAN);
        // 高さが正なら、行は下から上へ並ぶ。残り(圧縮なし・解像度・色の表)は 0
        out.putInt(HEADER).putInt(width).putInt(height).putShort((short) 1).putShort((short) 24).putInt(0).putInt(pixels);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, height - 1 - y, width, 1, row, 0, width);
            out.position(HEADER + y * stride);
            for (int argb : row) {
                out.put((byte) argb).put((byte) (argb >> 8)).put((byte) (argb >> 16));
            }
        }
        return out.array();
    }
}
