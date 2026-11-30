package gomacraft.utility.netlist;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class NetworkListServerTest {
    private static NetworkListServer.Snapshot snapshot() {
        return new NetworkListServer.Snapshot(0, new long[ListParts.SECTIONS], List.of(), false, 0);
    }

    @Test
    void failedRebuildDropsTheOldSnapshot() {
        NetworkListServer.Slot slot = new NetworkListServer.Slot(1);
        slot.snapshot = snapshot();
        slot.queued = true;
        NetworkListServer.rebuild(new NetworkListServer.Rebuild(slot, List.of()), copy -> {
            throw new IllegalStateException("壊した倉庫");
        }, new NetworkListServer.FailureLog("試験"), 0);
        assertNull(slot.snapshot, "作り直しに失敗したら古い作り置きで答え続けない(答えに載せず、画面はその網を捨てる)");
        assertFalse(slot.queued, "失敗しても、次の写しを取れるようにする");
    }

    @Test
    void errorInOneRebuildStillReleasesTheRest() {
        NetworkListServer.Slot a = new NetworkListServer.Slot(1);
        NetworkListServer.Slot b = new NetworkListServer.Slot(2);
        NetworkListServer.Slot c = new NetworkListServer.Slot(3);
        for (NetworkListServer.Slot s : List.of(a, b, c)) {
            s.snapshot = snapshot();
            s.queued = true;
        }
        List<NetworkListServer.Rebuild> rebuilds = List.of(new NetworkListServer.Rebuild(a, List.of()),
                new NetworkListServer.Rebuild(b, List.of()), new NetworkListServer.Rebuild(c, List.of()));
        NetworkListServer.Snapshot made = snapshot();
        // RuntimeException でない例外(Error)は rebuild の catch を抜けるが、後ろの網の印は戻る
        assertThrows(AssertionError.class, () -> NetworkListServer.rebuildAll(rebuilds, r -> copy -> {
            if (r.slot() == b) {
                throw new AssertionError("壊した作り直し");
            }
            return made;
        }, new NetworkListServer.FailureLog("試験"), 0));
        assertSame(made, a.snapshot, "前の網は作り直せた");
        for (NetworkListServer.Slot s : List.of(a, b, c)) {
            assertFalse(s.queued, "印が戻らないと、その網の写しが二度と取られない: " + s.id);
        }
        assertNull(b.snapshot, "終わらなかった網は古い作り置きで答えない");
        assertNull(c.snapshot, "終わらなかった網は古い作り置きで答えない");
    }

    @Test
    void releaseUndoesTheMarksWhenNotSubmitted() {
        NetworkListServer.Slot a = new NetworkListServer.Slot(1);
        a.queued = true;
        a.copiedAt = 123;
        NetworkListServer.release(List.of(new NetworkListServer.Rebuild(a, List.of())));
        assertFalse(a.queued);
        assertTrue(a.copiedAt < 0, "次の問いで写し直させる");
    }

    @Test
    void successfulRebuildReplacesTheSnapshot() {
        NetworkListServer.Slot slot = new NetworkListServer.Slot(1);
        slot.queued = true;
        NetworkListServer.Snapshot made = snapshot();
        NetworkListServer.rebuild(new NetworkListServer.Rebuild(slot, List.of()), copy -> made,
                new NetworkListServer.FailureLog("試験"), 0);
        assertSame(made, slot.snapshot);
        assertFalse(slot.queued);
    }
}
