package gomacraft.utility.emoji;

/**
 * 絵文字の絵の点(ARGB)。Minecraft に依らない。
 *
 * <p>GUI の文字は、絵を近い点(NEAREST)で縮める。元の絵をそのまま渡すと輪郭がぎざぎざになるので、画面の点の数に合わせて
 * 先に縮めておく({@link #fit})。
 */
public record EmojiPixels(int width, int height, int[] argb) {
    /** {@code size} 四方の真ん中に、縦横比を保って収めた絵(面積で平均する。余りは透明)。 */
    public int[] fit(int size) {
        double scale = (double) size / Math.max(width, height);
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        int left = (size - w) / 2;
        int top = (size - h) / 2;
        int[] out = new int[size * size];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out[(top + y) * size + left + x] = average((double) x * width / w, (double) (x + 1) * width / w,
                        (double) y * height / h, (double) (y + 1) * height / h);
            }
        }
        return out;
    }

    /** 四角の中の平均。色は透明度を掛けてから足す(透明な点の色が縁ににじまないように)。 */
    private int average(double x0, double x1, double y0, double y1) {
        double a = 0;
        double r = 0;
        double g = 0;
        double b = 0;
        double area = 0;
        for (int y = (int) y0; y < Math.min(height, Math.ceil(y1)); y++) {
            double rows = Math.min(y + 1, y1) - Math.max(y, y0);
            for (int x = (int) x0; x < Math.min(width, Math.ceil(x1)); x++) {
                double weight = rows * (Math.min(x + 1, x1) - Math.max(x, x0));
                int pixel = argb[y * width + x];
                double alpha = weight * (pixel >>> 24);
                area += weight;
                a += alpha;
                r += alpha * ((pixel >> 16) & 0xFF);
                g += alpha * ((pixel >> 8) & 0xFF);
                b += alpha * (pixel & 0xFF);
            }
        }
        if (a <= 0 || area <= 0) {
            return 0;
        }
        return (int) Math.round(a / area) << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8
                | (int) Math.round(b / a);
    }
}
