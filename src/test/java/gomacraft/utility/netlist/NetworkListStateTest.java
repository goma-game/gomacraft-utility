package gomacraft.utility.netlist;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.netlist.NetworkListState.Held;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class NetworkListStateTest {
    private static Map<String, Long> map(Object... kv) {
        Map<String, Long> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).longValue());
        }
        return m;
    }

    /** 網 1 つを受け取り終えた状態(時刻 0 に問い、0 に答えが来た)。 */
    private static NetworkListState<String> received(int network, long hash, Map<String, Long> amounts) {
        NetworkListState<String> s = new NetworkListState<>();
        s.sent(0);
        s.part(network, hash, true, amounts);
        assertTrue(s.done(List.of(new Held(network, hash)), 0));
        return s;
    }

    @Test
    void asksAtMostOncePerInterval() {
        NetworkListState<String> s = new NetworkListState<>();
        assertTrue(s.due(0), "初めはすぐ問う");
        s.sent(0);
        assertFalse(s.due(NetworkListState.QUERY_INTERVAL_MS - 1));
        assertTrue(s.due(NetworkListState.QUERY_INTERVAL_MS));
        assertTrue(NetworkListState.QUERY_INTERVAL_MS > NetworkListServer.MIN_INTERVAL_MS,
                "サーバの下限より長く問う(短いと黙って捨てられる)");
    }

    @Test
    void usesOnlyNetworksWhosePartsAllArrived() {
        NetworkListState<String> s = new NetworkListState<>();
        s.sent(0);
        s.part(1, 11, true, map("a", 1));
        s.part(1, 11, false, map("b", 2));
        // 網 2 は途中までしか届いていない(印が違う)
        s.part(2, 99, true, map("c", 3));
        s.done(List.of(new Held(1, 11), new Held(2, 22)), 0);
        assertTrue(s.usable(0));
        assertEquals(List.of(map("a", 1, "b", 2)), List.copyOf(s.networks()));
        assertEquals(List.of(new Held(1, 11)), s.held(), "そろわなかった網は持たない(次に送り直させる)");
    }

    @Test
    void ignoresTheTailOfAListWhoseHeadWasDropped() {
        NetworkListState<String> s = new NetworkListState<>();
        s.part(1, 11, true, map("a", 1));
        s.clear();
        // 頭を捨てた後に続きと締めが届いても、そろった一覧とは数えない(印が合うので送り直されなくなる)
        s.part(1, 11, false, map("b", 2));
        s.done(List.of(new Held(1, 11)), 0);
        assertFalse(s.usable(0));
        assertTrue(s.held().isEmpty(), "持っていないので、次の問いで送り直させる");
    }

    @Test
    void firstPartRestartsTheNetwork() {
        NetworkListState<String> s = new NetworkListState<>();
        s.part(1, 11, true, map("a", 1));
        s.part(1, 11, true, map("b", 2));
        s.done(List.of(new Held(1, 11)), 0);
        assertEquals(List.of(map("b", 2)), List.copyOf(s.networks()));
    }

    @Test
    void keepsUnchangedNetworksWithoutParts() {
        NetworkListState<String> s = received(1, 11, map("a", 1));
        int version = s.version();
        s.sent(5000);
        assertFalse(s.done(List.of(new Held(1, 11)), 5000), "印が同じなら送り直しが無くても持ち続ける");
        assertEquals(version, s.version(), "中身が変わらなければ数え直させない");
        assertEquals(List.of(map("a", 1)), List.copyOf(s.networks()));
    }

    @Test
    void dropsDisconnectedNetworksAndAllWhenUnreachable() {
        NetworkListState<String> s = new NetworkListState<>();
        s.part(1, 11, true, map("a", 1));
        s.part(2, 22, true, map("b", 1));
        s.done(List.of(new Held(1, 11), new Held(2, 22)), 0);
        assertTrue(s.done(List.of(new Held(2, 22)), 1), "つながらなくなった網だけ捨てる");
        assertEquals(List.of(map("b", 1)), List.copyOf(s.networks()));
        assertTrue(s.done(List.of(), 2), "つながる網が無い: 全部捨てる");
        assertFalse(s.usable(2));
    }

    @Test
    void dropsEverythingWhenRepliesStop() {
        NetworkListState<String> s = received(1, 11, map("a", 1));
        s.sent(5000);
        assertTrue(s.usable(5000 + NetworkListState.REPLY_TIMEOUT_MS - 1), "返事の期限の内は使い続ける");
        int version = s.version();
        assertFalse(s.usable(5000 + NetworkListState.REPLY_TIMEOUT_MS), "期限を過ぎたら捨てる");
        assertTrue(s.held().isEmpty());
        assertTrue(s.version() != version, "捨てたら数え直させる");
    }

    @Test
    void oldListIsNotUsedButKeptForTheNextAnswer() {
        NetworkListState<String> s = received(1, 11, map("a", 1));
        assertTrue(s.usable(NetworkListState.MAX_AGE_MS - 1));
        assertFalse(s.usable(NetworkListState.MAX_AGE_MS), "古い一覧は使わない");
        assertEquals(List.of(new Held(1, 11)), s.held(), "印は持ち続け、中身が同じなら送り直させない");
        s.sent(NetworkListState.MAX_AGE_MS);
        s.done(List.of(new Held(1, 11)), NetworkListState.MAX_AGE_MS + 10);
        assertTrue(s.usable(NetworkListState.MAX_AGE_MS + 10));
    }

    @Test
    void limitsEntriesAndNetworks() {
        NetworkListState<String> s = new NetworkListState<>();
        Map<String, Long> big = new HashMap<>();
        for (int i = 0; i < NetworkListState.MAX_ENTRIES + 10; i++) {
            big.put("k" + i, 1L);
        }
        s.part(1, 1, true, big);
        List<Held> current = new java.util.ArrayList<>();
        current.add(new Held(1, 1));
        for (int n = 2; n <= NetworkListState.MAX_NETWORKS + 3; n++) {
            s.part(n, n, true, map("x", 1));
            current.add(new Held(n, n));
        }
        s.done(current, 0);
        assertEquals(NetworkListState.MAX_NETWORKS, s.networks().size());
        assertEquals(NetworkListState.MAX_ENTRIES, s.networks().iterator().next().size());
    }

    @Test
    void clearForgetsEverything() {
        NetworkListState<String> s = received(1, 11, map("a", 1));
        s.clear();
        assertFalse(s.usable(0));
        assertTrue(s.held().isEmpty());
        assertTrue(s.due(0));
    }

    @Test
    void countsTheLargestAmountPerItemAcrossNetworksCapped() {
        NetworkListState<String> ae = new NetworkListState<>();
        ae.part(1, 1, true, map("plank", 4, "stick", 100));
        ae.part(2, 2, true, map("plank", 6));
        ae.done(List.of(new Held(1, 1), new Held(2, 2)), 0);
        NetworkListState<String> rs = received(1, 7, map("plank", 5, "iron", 3));
        Map<String, Long> counted = NetworkLists.counted(List.of(ae, rs), 0);
        assertEquals(map("plank", 6, "stick", NetworkLists.CAP, "iron", 3), counted,
                "足さずに一番多い数(つないだ網の二重の数えを避ける)、数は頭打ち");
    }

    @Test
    void countsNothingWithoutUsableLists() {
        NetworkListState<String> empty = new NetworkListState<>();
        NetworkListState<String> stale = received(1, 1, map("a", 1));
        assertNull(NetworkLists.counted(List.of(empty, stale), NetworkListState.MAX_AGE_MS));
        assertEquals(map("a", 1), NetworkLists.counted(List.of(empty, stale), 0));
    }
}
