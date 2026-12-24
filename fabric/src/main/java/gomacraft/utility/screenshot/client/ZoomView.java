package gomacraft.utility.screenshot.client;

/** 画面いっぱいに広げた絵の、大きさと位置。Minecraft に依らない。 */
final class ZoomView {
    private final int imageWidth;
    private final int imageHeight;
    private int areaWidth;
    private int areaHeight;
    private double min;
    private double max;
    private double scale;
    private double left;
    private double top;

    ZoomView(int imageWidth, int imageHeight) {
        this.imageWidth = imageWidth;
        this.imageHeight = imageHeight;
    }

    /**
     * 画面に収まる大きさに合わせる。
     *
     * @param actual 絵の 1 点が画面の 1 点になる倍率。その 4 倍まで寄れる
     */
    void fit(int width, int height, double actual) {
        areaWidth = width;
        areaHeight = height;
        min = Math.min((double) width / imageWidth, (double) height / imageHeight);
        max = Math.max(min, actual * 4);
        scale = min;
        settle();
    }

    /** ({@code x}, {@code y}) の下にある点を動かさずに、大きさを変える。 */
    void zoom(double x, double y, double factor) {
        double next = Math.clamp(scale * factor, min, max);
        left = x - (x - left) * next / scale;
        top = y - (y - top) * next / scale;
        scale = next;
        settle();
    }

    void drag(double dx, double dy) {
        left += dx;
        top += dy;
        settle();
    }

    /** 画面より小さい向きは真ん中に、大きい向きは端が画面の内に入らないように置く。 */
    private void settle() {
        left = place(left, imageWidth * scale, areaWidth);
        top = place(top, imageHeight * scale, areaHeight);
    }

    private static double place(double at, double size, int area) {
        return size <= area ? (area - size) / 2 : Math.clamp(at, area - size, 0);
    }

    int left() {
        return (int) Math.round(left);
    }

    int top() {
        return (int) Math.round(top);
    }

    int width() {
        return Math.max(1, (int) Math.round(imageWidth * scale));
    }

    int height() {
        return Math.max(1, (int) Math.round(imageHeight * scale));
    }
}
