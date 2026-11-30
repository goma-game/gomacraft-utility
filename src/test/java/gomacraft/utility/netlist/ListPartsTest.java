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
        ListParts.Split<Integer> split = ListParts.split(sizes(perPart * 2 + 1, size), s -> s);
        assertEquals(3, split.parts().size());
        assertEquals(perPart, split.parts().get(0).size());
        assertEquals(1, split.parts().get(2).size());
        assertFalse(split.truncated());
        for (List<Integer> part : split.parts()) {
            assertTrue(part.stream().mapToInt(Integer::intValue).sum() <= ListParts.PART_BUDGET_BYTES);
        }
    }

    @Test
    void splitsByEntryCount() {
        ListParts.Split<Integer> split = ListParts.split(sizes(ListParts.MAX_PART_ENTRIES + 1, 1), s -> s);
        assertEquals(2, split.parts().size());
        assertEquals(ListParts.MAX_PART_ENTRIES, split.parts().get(0).size());
    }

    @Test
    void skipsTooBigEntries() {
        List<Integer> entries = List.of(10, ListParts.ENTRY_LIMIT_BYTES + 1, 20);
        ListParts.Split<Integer> split = ListParts.split(entries, s -> s);
        assertEquals(List.of(List.of(10, 20)), split.parts());
        assertFalse(split.truncated(), "大きすぎる品を飛ばすのは打ち切りではない");
    }

    @Test
    void truncatesAtTheNetworkLimit() {
        ListParts.Split<Integer> split = ListParts.split(sizes(NetworkListState.MAX_ENTRIES + 5, 1), s -> s);
        assertTrue(split.truncated());
        assertEquals(NetworkListState.MAX_ENTRIES, split.parts().stream().mapToInt(List::size).sum());
    }

    @Test
    void emptyListHasNoParts() {
        assertTrue(ListParts.split(List.<Integer>of(), s -> s).parts().isEmpty());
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
