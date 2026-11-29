package gomacraft.utility.emiae;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** {@link BadgeLayout} の座標計算と数量キャッシュを検証する。 */
class BadgeLayoutTest {
    @Test
    void matchesAe2StackSizeRendererCoordinates() {
        // 通常フォント: scale=0.666f, offset=-1
        assertEquals((int) ((10.0f - 1.0f + 16.0f + 2.0f - 12 * 0.666f) * (1.0f / 0.666f)),
                BadgeLayout.labelX(10.0f, 12, false));
        assertEquals((int) ((20.0f - 1.0f + 16.0f - 5.0f * 0.666f) * (1.0f / 0.666f)),
                BadgeLayout.labelY(20.0f, false));
        // 大きいフォント: scale=0.85f, offset=0
        assertEquals((int) ((10.0f + 16.0f + 2.0f - 12 * 0.85f) * (1.0f / 0.85f)),
                BadgeLayout.labelX(10.0f, 12, true));
        assertEquals((int) ((20.0f + 16.0f - 5.0f * 0.85f) * (1.0f / 0.85f)),
                BadgeLayout.labelY(20.0f, true));
    }

    /**
     * 右上の札(#58)が、影ごと品の枠の右の縁と左上の「+」の間に収まる。字の幅は Minecraft の字(数字と K・M は 6、
     * 「.」は 2、「+」は 6。字の後ろの 1 の空きを含む)。短い書き方は 3 字まで(「999」「12K」「.1M」)。
     */
    @Test
    void cornerLabelStaysInsideTheSlotAndRightOfThePlus() {
        int plus = 6;
        for (float x : new float[] {0.0f, 1.0f, 37.0f, 100.5f, 313.0f}) {
            float y = x + 3.0f;
            float plusRight = BadgeLayout.plusRight(x, plus);
            for (int width : new int[] {6, 12, 14, 18}) {
                for (boolean craftable : new boolean[] {false, true}) {
                    float left = craftable ? plusRight + BadgeLayout.CORNER_GAP : x;
                    float s = BadgeLayout.cornerScale(x, left, width);
                    assertTrue(s > 0.0f && s <= BadgeLayout.SCALE_SMALL, "scale " + s);
                    float drawLeft = BadgeLayout.cornerX(x, width, s) * s;
                    // 影は右へ 1 ずれるので、影の右端は drawX + width
                    float drawRight = (BadgeLayout.cornerX(x, width, s) + width) * s;
                    String at = "x=" + x + " width=" + width + " craftable=" + craftable;
                    assertTrue(drawRight <= x + BadgeLayout.CORNER_RIGHT + 1e-3f, at + " right " + drawRight);
                    assertTrue(drawLeft >= left - 1e-3f, at + " left " + drawLeft);
                    assertTrue(BadgeLayout.cornerY(y, s) * s >= y - 1e-3f, at + " top");
                }
            }
            // 「+」の左は品の中
            assertTrue(plusRight - plus * BadgeLayout.SCALE_SMALL >= x - 1.0f, "plus left at x=" + x);
        }
        // 「+」が無く、字が短ければ、縮めない(小さな字のまま)
        assertEquals(BadgeLayout.SCALE_SMALL, BadgeLayout.cornerScale(10.0f, 10.0f, 18));
    }

    @Test
    void cachesFormattedLabelsPerAmountAndFontSizeAndEvictsAtLimit() {
        BadgeLayout.AmountLabelCache<String> cache = new BadgeLayout.AmountLabelCache<>(2);
        AtomicInteger calls = new AtomicInteger();

        assertEquals("1.2k", cache.getOrFormat("iron", 1200, false, () -> {
            calls.incrementAndGet();
            return "1.2k";
        }));
        assertEquals("1.2k", cache.getOrFormat("iron", 1200, false, () -> {
            calls.incrementAndGet();
            return "recomputed";
        }));
        assertEquals(1, calls.get());

        // 数量またはフォントサイズが変われば再計算する
        assertEquals("1.3k", cache.getOrFormat("iron", 1300, false, () -> {
            calls.incrementAndGet();
            return "1.3k";
        }));
        assertEquals("1300", cache.getOrFormat("iron", 1300, true, () -> {
            calls.incrementAndGet();
            return "1300";
        }));
        assertEquals(3, calls.get());

        cache.getOrFormat("gold", 5, false, () -> "5");
        assertEquals(2, cache.size());
        cache.getOrFormat("copper", 8, false, () -> "8");
        assertEquals(1, cache.size());

        cache.clear();
        assertEquals(0, cache.size());
    }
}
