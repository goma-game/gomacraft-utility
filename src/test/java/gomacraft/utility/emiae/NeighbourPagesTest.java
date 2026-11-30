package gomacraft.utility.emiae;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

class NeighbourPagesTest {
    @Test
    void middlePage() {
        assertArrayEquals(new int[] {20, 30, 0, 10}, NeighbourPages.ranges(10, 10, 35));
    }

    @Test
    void wrapsAtBothEndsLikeEmi() {
        // 最初のページの前は最後のページ(端数のページ)
        assertArrayEquals(new int[] {10, 20, 30, 35}, NeighbourPages.ranges(0, 10, 35));
        // 最後のページの次は最初のページ
        assertArrayEquals(new int[] {0, 10, 20, 30}, NeighbourPages.ranges(30, 10, 35));
    }

    @Test
    void aSinglePageOrBrokenInputsPrefetchNothing() {
        assertArrayEquals(new int[] {0, 0, 0, 0}, NeighbourPages.ranges(0, 10, 10));
        assertArrayEquals(new int[] {0, 0, 0, 0}, NeighbourPages.ranges(0, 0, 35));
        assertArrayEquals(new int[] {0, 0, 0, 0}, NeighbourPages.ranges(40, 10, 35));
    }
}
