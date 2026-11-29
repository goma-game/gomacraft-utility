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
     * 上の帯の札(#58)が、影ごと左上の「+」と右の限り(枠の右の縁か、EMI のお気に入りのレシピの印の手前)の間に
     * 収まる。字の幅は Minecraft の字(数字と K・M は 6、「.」は 2、「+」は 6。字の後ろの 1 の空きを含む)。
     * 短い書き方は 3 字まで(「999」「12K」「.1M」)。
     */
    @Test
    void cornerLabelStaysBetweenThePlusAndTheRightLimit() {
        int plus = 6;
        for (float x : new float[] {0.0f, 1.0f, 37.0f, 100.5f, 313.0f}) {
            float y = x + 3.0f;
            float plusRight = BadgeLayout.plusRight(x, plus);
            for (boolean beforeMark : new boolean[] {false, true}) {
                float right = BadgeLayout.cornerRight(x, beforeMark);
                // 右の限りは枠の右の縁の内側で、お気に入りのレシピでは EMI の印(x + 12 から)の手前
                assertTrue(right <= x + (beforeMark ? BadgeLayout.FAVORITE_MARK_LEFT : 17.0f), "right at x=" + x);
                for (int width : new int[] {6, 12, 14, 18}) {
                    for (boolean craftable : new boolean[] {false, true}) {
                        float left = craftable ? plusRight + BadgeLayout.CORNER_GAP : x;
                        float s = BadgeLayout.cornerScale(left, right, width);
                        String at = "x=" + x + " width=" + width + " craftable=" + craftable
                                + " beforeMark=" + beforeMark;
                        assertTrue(s > 0.0f && s <= BadgeLayout.SCALE_SMALL, at + " scale " + s);
                        float drawLeft = BadgeLayout.cornerX(right, width, s) * s;
                        // 影は右へ 1 ずれるので、影の右端は drawX + width
                        float drawRight = (BadgeLayout.cornerX(right, width, s) + width) * s;
                        assertTrue(drawRight <= right + 1e-3f, at + " right " + drawRight);
                        assertTrue(drawLeft >= left - 1e-3f, at + " left " + drawLeft);
                        assertTrue(BadgeLayout.cornerY(y, s) * s >= y - 1e-3f, at + " top");
                    }
                }
            }
            // 「+」の左は品の中
            assertTrue(plusRight - plus * BadgeLayout.SCALE_SMALL >= x - 1.0f, "plus left at x=" + x);
        }
        // 「+」が無く、字が短ければ、縮めない(小さな字のまま)
        assertEquals(BadgeLayout.SCALE_SMALL,
                BadgeLayout.cornerScale(10.0f, BadgeLayout.cornerRight(10.0f, false), 18));
    }

    /**
     * 左下の札(#71)が、影ごと品の枠の中に収まり、右下の EMI のできる数(右寄せ。幅 6 の 1 字と 12 の 2 字。3 字以上は入れる幅が無く、倍率 0 で右上へ逃がす)と
     * 重ならない。字の幅の取り方は上の試験と同じ。
     */
    @Test
    void bottomLeftLabelStaysInsideTheSlotAndLeftOfTheCount() {
        for (float x : new float[] {0.0f, 1.0f, 37.0f, 100.5f, 313.0f}) {
            float y = x + 3.0f;
            for (int countWidth : new int[] {6, 12}) {
                float right = BadgeLayout.bottomLeftRight(x, countWidth);
                // できる数の左端(右の縁の内側から右寄せ)より左
                assertTrue(right <= x + BadgeLayout.CORNER_RIGHT - countWidth, "right x=" + x);
                for (int width : new int[] {6, 12, 14, 18}) {
                    float s = BadgeLayout.cornerScale(x, right, width);
                    String at = "x=" + x + " count=" + countWidth + " width=" + width;
                    assertTrue(s > 0.0f && s <= BadgeLayout.SCALE_SMALL, at + " scale " + s);
                    int drawX = BadgeLayout.bottomLeftX(x, s);
                    int drawY = BadgeLayout.bottomLeftY(y, s);
                    assertTrue(drawX * s >= x - 1e-3f, at + " left");
                    assertTrue((drawX + width) * s <= right + 1e-3f, at + " right");
                    assertTrue(drawY * s >= y - 1e-3f, at + " top");
                    assertTrue((drawY + 8) * s <= y + 16.0f + 1e-3f, at + " bottom");
                }
            }
            // できる数が 3 字(幅 18)だと左下に幅が無い。そのときだけ右上へ逃がし、右上でも左上の「+」と
            // お気に入りのレシピの印を避ける(幅が無ければ倍率 0 で描かない)
            assertEquals(0.0f, BadgeLayout.bottomLeftScale(x, 18, 6));
            assertTrue(BadgeLayout.bottomLeftScale(x, 12, 6) > 0.0f);
            float plusRight = BadgeLayout.plusRight(x, 6) + BadgeLayout.CORNER_GAP;
            float top = BadgeLayout.cornerScale(plusRight, BadgeLayout.cornerRight(x, false), 12);
            assertTrue(top > 0.0f, "top band x=" + x);
            assertTrue((BadgeLayout.cornerX(BadgeLayout.cornerRight(x, false), 12, top) + 12) * top
                    <= BadgeLayout.cornerRight(x, false) + 1e-3f, "top right x=" + x);
        }
    }

    @Test
    void emiCountWidthIsCappedAtFourteen() {
        assertEquals(6, BadgeLayout.emiCountWidth(6));
        assertEquals(14, BadgeLayout.emiCountWidth(30));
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
