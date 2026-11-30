package gomacraft.utility.netlist;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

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
