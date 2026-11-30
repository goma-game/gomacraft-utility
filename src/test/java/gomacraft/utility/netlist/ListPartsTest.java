package gomacraft.utility.netlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class ListPartsTest {
    private static List<Integer> sizes(int count, int size) {
        return new ArrayList<>(Collections.nCopies(count, size));
    }

    @Test
    void splitsByByteBudget() {
        int size = 1000;
        int perPart = ListParts.PART_BUDGET_BYTES / size;
        List<List<Integer>> parts = ListParts.split(sizes(perPart * 2 + 1, size), s -> s);
        assertEquals(3, parts.size());
        assertEquals(perPart, parts.get(0).size());
        assertEquals(1, parts.get(2).size());
        for (List<Integer> part : parts) {
            assertTrue(part.stream().mapToInt(Integer::intValue).sum() <= ListParts.PART_BUDGET_BYTES);
        }
    }

    @Test
    void splitsByEntryCount() {
        List<List<Integer>> parts = ListParts.split(sizes(ListParts.MAX_PART_ENTRIES + 1, 1), s -> s);
        assertEquals(2, parts.size());
        assertEquals(ListParts.MAX_PART_ENTRIES, parts.get(0).size());
    }

    @Test
    void skipsTooBigAndUnwritableEntries() {
        List<Integer> entries = List.of(10, ListParts.ENTRY_LIMIT_BYTES + 1, Integer.MAX_VALUE, 20);
        assertEquals(List.of(List.of(10, 20)), ListParts.split(entries, s -> s));
    }

    @Test
    void emptySectionHasNoParts() {
        assertTrue(ListParts.split(List.<Integer>of(), s -> s).isEmpty());
    }

    @Test
    void sectionsAreHashedSeparately() {
        // 品 = 区画の番号として使う(区画は品の番号で決まる)
        List<Integer> before = new ArrayList<>(List.of(0, 1, 2, 65));
        List<Integer> after = new ArrayList<>(before);
        after.add(3);
        ListParts.Sections<Integer> a = ListParts.sections(before, i -> i, i -> i);
        ListParts.Sections<Integer> b = ListParts.sections(after, i -> i, i -> i);
        assertEquals(List.of(1, 65), a.entries().get(1), "区画は番号の余りで決まる");
        for (int s = 0; s < ListParts.SECTIONS; s++) {
            if (s == 3) {
                assertNotEquals(a.hashes()[s], b.hashes()[s], "品の現れた区画だけ印が変わる");
            } else {
                assertEquals(a.hashes()[s], b.hashes()[s]);
            }
        }
        assertEquals(ListParts.EMPTY, a.hashes()[3], "品の無い区画");
        for (long h : b.hashes()) {
            assertNotEquals(ListParts.MISSING, h, "サーバの印は「持っていない」の値にならない");
        }
        assertFalse(b.truncated());
    }

    @Test
    void truncatesAtTheNetworkLimit() {
        ListParts.Sections<Integer> s = ListParts.sections(sizes(NetworkListState.MAX_ENTRIES + 5, 1), i -> i, i -> i);
        assertTrue(s.truncated());
        assertEquals(NetworkListState.MAX_ENTRIES, s.entries().stream().mapToInt(List::size).sum());
    }

    @Test
    void cutoffKeepsWholeItemsWithSmallIdsAndIgnoresOrder() {
        // 番号 1 が 3 品、2 が 2 品、3 が 2 品: 上限 5 なら番号 1 と 2 だけ(番号 3 は全部入れない)
        int[] ids = {3, 1, 2, 1, 3, 2, 1};
        assertEquals(3, ListParts.cutoff(ids, ids.length, 5));
        int[] shuffled = {1, 1, 2, 3, 2, 1, 3};
        assertEquals(3, ListParts.cutoff(shuffled, shuffled.length, 5), "並びに依らない");
        assertEquals(2, ListParts.cutoff(ids, ids.length, 4), "番号 2 を全部は入れられない");
        assertEquals(Integer.MAX_VALUE, ListParts.cutoff(ids, ids.length, 7), "越えていなければ打ち切らない");
        assertEquals(1, ListParts.cutoff(ids, ids.length, 2), "一番小さい番号も入らなければ何も入れない");
    }

    @Test
    void hashIgnoresOrderButSeesContent() {
        long a = ListParts.hash(List.of(1L, 2L, 3L), v -> v);
        assertEquals(a, ListParts.hash(List.of(3L, 1L, 2L), v -> v));
        assertNotEquals(a, ListParts.hash(List.of(1L, 2L, 4L), v -> v));
        assertNotEquals(a, ListParts.hash(List.of(1L, 2L), v -> v));
        assertNotEquals(ListParts.hash(List.<Long>of(), v -> v), ListParts.hash(List.of(0L), v -> v));
    }
}
