package gomacraft.utility.emiae;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class QueryGateTest {
    @Test
    void answersAtMostOncePerIntervalAndHoldsEarlyQueriesInsteadOfDroppingThem() {
        QueryGate<String, String> gate = new QueryGate<>(1000, 3);
        assertEquals(List.of("a"), gate.offer("p", List.of("a"), 0));
        // 下限を割って届いた: 捨てずに預かる(#107。前は捨てて、画面は返事の期限まで待った)
        assertNull(gate.offer("p", List.of("b"), 400));
        assertNull(gate.offer("p", List.of("c"), 700));
        assertTrue(gate.takeDue(999).isEmpty(), "下限の内に答えた");
        assertEquals(Map.of("p", List.of("c", "b")), gate.takeDue(1000), "預かった品を、新しい問いの品から 1 回で答える");
        assertFalse(gate.hasPending());
        // 答えた時刻から数え直す
        assertNull(gate.offer("p", List.of("d"), 1500));
        assertEquals(Map.of("p", List.of("d")), gate.takeDue(2000));
    }

    @Test
    void aQueryAfterTheIntervalTakesTheHeldKeysAlong() {
        QueryGate<String, String> gate = new QueryGate<>(1000, 3);
        gate.offer("p", List.of("a"), 0);
        assertNull(gate.offer("p", List.of("b"), 500));
        // tick より先に次の問いが届いた
        assertEquals(List.of("c", "b"), gate.offer("p", List.of("c"), 1000));
        assertTrue(gate.takeDue(5000).isEmpty());
    }

    @Test
    void heldKeysAreCappedKeepingTheNewestQueryFirst() {
        QueryGate<String, String> gate = new QueryGate<>(1000, 3);
        gate.offer("p", List.of("x"), 0);
        assertNull(gate.offer("p", List.of("a", "b"), 100));
        assertNull(gate.offer("p", List.of("c", "d"), 200));
        assertEquals(Map.of("p", List.of("c", "d", "a")), gate.takeDue(1000));
    }

    @Test
    void playersAreCountedApart() {
        QueryGate<String, String> gate = new QueryGate<>(1000, 3);
        assertEquals(List.of("a"), gate.offer("p", List.of("a"), 0));
        assertEquals(List.of("a"), gate.offer("q", List.of("a"), 10));
    }

    @Test
    void clientIntervalsStayAboveTheServerFloor() {
        // 画面が下限の近くで送ると、サーバの重い tick で間が縮んで見える。古いサーバはそれを黙って捨てる(返事の期限まで
        // 待たされる)ので、余裕を持たせる
        assertTrue(RemoteStockTiming.NEW_KEY_INTERVAL_MS >= RemoteStockTiming.SERVER_MIN_INTERVAL_MS + 300,
                "まだ数を出せない品の間隔がサーバの下限に近すぎる");
        assertTrue(RemoteStockTiming.SEND_INTERVAL_MS >= RemoteStockTiming.NEW_KEY_INTERVAL_MS);
        // 溜めた品を覚える間が短い間隔より長いと、通り過ぎたページの品が短い間隔の送りを起こし続ける
        assertTrue(RemoteStockCache.DEMAND_WINDOW_MS < RemoteStockTiming.NEW_KEY_INTERVAL_MS,
                "溜めた品を覚える間が、短いほうの送る間隔より長い");
        assertTrue(RemoteStockTiming.REPLY_TIMEOUT_MS > RemoteStockTiming.SERVER_MIN_INTERVAL_MS,
                "預かった問いの答えより先に、画面が返事を諦める");
    }
}
