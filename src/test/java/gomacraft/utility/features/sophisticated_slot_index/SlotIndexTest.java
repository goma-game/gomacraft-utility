package gomacraft.utility.features.sophisticated_slot_index;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** 近道の答えが、元の処理の答えと同じこと(空の倉庫・倉庫の増減・古い番号・範囲の外を含む)。 */
class SlotIndexTest {
    /** 元の処理(Sophisticated Core の {@code getIndexForSlot} を読んだとおりの形)。 */
    private static int original(List<Integer> ends, int slot) {
        if (slot < 0) {
            return -1;
        }
        for (int i = 0; i < ends.size(); i++) {
            if (slot - ends.get(i) < 0) {
                return i;
            }
        }
        return -1;
    }

    private static List<Integer> ends(List<Integer> sizes) {
        List<Integer> out = new ArrayList<>();
        int total = 0;
        for (int size : sizes) {
            total += size;
            out.add(total);
        }
        return out;
    }

    @Test
    void agreesWithTheOriginalForEverySlotAndEveryHint() {
        Random random = new Random(1);
        List<Integer> sizes = new ArrayList<>();
        for (int round = 0; round < 300; round++) {
            // 倉庫を足す・外す(前の回の番号が、古いまま残る形)
            if (sizes.isEmpty() || random.nextInt(3) > 0) {
                sizes.add(random.nextInt(sizes.size() + 1), random.nextInt(4) == 0 ? 0 : random.nextInt(9));
            } else {
                sizes.remove(random.nextInt(sizes.size()));
            }
            List<Integer> ends = ends(sizes);
            int total = ends.isEmpty() ? 0 : ends.getLast();
            for (int slot = -2; slot < total + 3; slot++) {
                int expected = original(ends, slot);
                for (int hint = -1; hint < sizes.size() + 2; hint++) {
                    int near = SlotIndex.near(ends, slot, hint);
                    assertTrue(near == SlotIndex.MISS || near == expected,
                            "slot=" + slot + " hint=" + hint + " ends=" + ends + ": " + near + " != " + expected);
                }
            }
        }
    }

    @Test
    void readingInOrderNeverFallsBackWhenEveryStorageHasSlots() {
        List<Integer> ends = ends(List.of(27, 54, 1, 108, 27));
        int hint = 0;
        for (int slot = 0; slot < ends.getLast(); slot++) {
            int near = SlotIndex.near(ends, slot, hint);
            assertEquals(original(ends, slot), near, "順に読む間は、いつも近道で決まる: " + slot);
            hint = near;
        }
    }
}
