package gomacraft.utility.emiae;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RemoteStockCacheTest {
    /** 寿命 3 秒・間隔 1 秒(まだ数を出せない品は 0.6 秒)・届かないときの間 10 秒・返事の期限 2.5 秒・1 回 2 品。 */
    private static RemoteStockCache<String> cache() {
        return new RemoteStockCache<>(3000, 1000, 600, 10000, 2500, 2);
    }

    @Test
    void asksOnlyForSeenKeysAtMostOncePerIntervalAndWithinTheLimit() {
        RemoteStockCache<String> c = cache();
        assertNull(c.get("a", 0));
        assertNull(c.get("b", 0));
        assertNull(c.get("c", 0));
        assertEquals(List.of("a", "b"), c.takeDue(0), "1 回は上限まで");
        c.get("c", 500);
        assertEquals(List.of(), c.takeDue(599), "まだ数を出せない品でも、短いほうの間隔の内は送らない");
        c.get("c", 600);
        assertEquals(List.of("c"), c.takeDue(600), "まだ数を出せない品は、短いほうの間隔で送る(#107)");
        assertEquals(List.of(), c.takeDue(5000), "見ていない品は問わない");
    }

    @Test
    void refreshingShownCountsWaitsTheLongInterval() {
        RemoteStockCache<String> c = cache();
        c.put("a", new StockIndex.Stock(5, false), 0);
        c.get("b", 2500);
        assertEquals(List.of("b"), c.takeDue(2500));
        c.put("b", new StockIndex.Stock(1, false), 2550);
        // a は古くなったが数は出している: 問い直しは長いほうの間隔
        assertEquals(5, c.get("a", 3000).stored());
        assertEquals(List.of(), c.takeDue(3100), "数を出している品の問い直しに短い間隔を使った");
        c.get("a", 3500);
        assertEquals(List.of("a"), c.takeDue(3500));
    }

    @Test
    void keysOfPagesLeftBehindAreNotSentAndTheCurrentPageGoesFirst() {
        RemoteStockCache<String> c = new RemoteStockCache<>(3000, 1000, 600, 10000, 2500, 2);
        c.get("x", 0);
        assertEquals(List.of("x"), c.takeDue(0));
        // 1 ページ目を見て、すぐ 2 ページ目へ送った
        c.get("p1a", 100);
        c.get("p1b", 100);
        for (long now = 200; now <= 1200; now += 100) {
            c.get("p2a", now);
            c.get("p2b", now);
        }
        assertEquals(List.of("p2a", "p2b"), c.takeDue(1200), "今のページの品を先に、通り過ぎたページの品は捨てる");
        assertEquals(List.of(), c.takeDue(5000), "通り過ぎたページの品を後から送った");
    }

    @Test
    void visibleKeysComeFirstAndPrefetchFillsAtMostHalfTheQuery() {
        RemoteStockCache<String> c = new RemoteStockCache<>(3000, 1000, 600, 10000, 2500, 4);
        c.prefetch("n1", 0);
        c.prefetch("n2", 0);
        c.prefetch("n3", 0);
        c.get("v1", 0);
        c.get("v2", 0);
        assertEquals(List.of("v1", "v2"), c.takeDue(0), "見えている品が上限の半分を埋めたら、先読みは載せない");
        RemoteStockCache<String> d = new RemoteStockCache<>(3000, 1000, 600, 10000, 2500, 4);
        d.prefetch("n1", 0);
        d.prefetch("n2", 0);
        d.prefetch("n3", 0);
        d.get("v", 0);
        assertEquals(List.of("v", "n1"), d.takeDue(0), "見えている品を先に、先読みは上限の半分まで");
    }

    @Test
    void prefetchRidesOnTheSpareRoomAndNeverUsesTheShortInterval() {
        RemoteStockCache<String> c = new RemoteStockCache<>(3000, 1000, 600, 10000, 2500, 4);
        c.get("v", 0);
        c.prefetch("n1", 0);
        c.prefetch("v", 0);
        assertEquals(List.of("v", "n1"), c.takeDue(0), "見えている品を先に、余りに先読み");
        c.put("v", new StockIndex.Stock(1, false), 10);
        c.put("n1", new StockIndex.Stock(1, false), 10);
        // 次のページへ送った: 先読みで知っているので、すぐ数が出る
        assertEquals(1, c.get("n1", 300).stored());
        c.prefetch("n1", 300);
        c.prefetch("m", 700);
        assertEquals(List.of(), c.takeDue(700), "先読みだけで短い間隔を使った");
        c.prefetch("m", 1000);
        assertEquals(List.of("m"), c.takeDue(1000), "先読みだけでも長いほうの間隔では送る");
    }

    @Test
    void doesNotAskAgainWhileWaitingForTheReply() {
        RemoteStockCache<String> c = cache();
        c.get("a", 0);
        assertEquals(List.of("a"), c.takeDue(0));
        // 返事の前に描画が何度も同じ品を求めても、溜めない
        c.get("a", 100);
        c.get("a", 1100);
        assertEquals(List.of(), c.takeDue(1100), "返事を待っている品をもう一度送った");
        c.put("a", new StockIndex.Stock(5, false), 1200);
        assertEquals(5, c.get("a", 1300).stored());
    }

    @Test
    void aDroppedQueryIsAskedAgainAfterTheReplyTimeout() {
        RemoteStockCache<String> c = cache();
        c.get("a", 0);
        c.takeDue(0);
        // サーバが黙って捨てた(返事が来ない)。期限の後は、また問う
        c.get("a", 2499);
        assertEquals(List.of(), c.takeDue(2499));
        c.get("a", 2500);
        assertEquals(List.of("a"), c.takeDue(2500));
    }

    @Test
    void sendsEachKeyOncePerCycleOverTime() {
        // 30 秒、毎フレーム(16 ミリ秒ごと)同じ品を見て、返事は送ってから 200 ミリ秒で来る
        RemoteStockCache<String> c = RemoteStockTiming.newCache(256);
        List<Long> sentAt = new ArrayList<>();
        long replyAt = -1;
        for (long now = 0; now <= 30000; now += 16) {
            c.get("a", now);
            if (!c.takeDue(now).isEmpty()) {
                sentAt.add(now);
                replyAt = now + 200;
            }
            if (replyAt >= 0 && now >= replyAt) {
                c.put("a", new StockIndex.Stock(1, false), now);
                replyAt = -1;
            }
        }
        // 寿命 5 秒ごとに 1 回(0, 5.2, 10.4 … 秒あたり)で、30 秒で 6 回
        assertEquals(6, sentAt.size(), "送った時刻: " + sentAt);
    }

    @Test
    void keepsShowingStaleCountsWhileAskingAgain() {
        RemoteStockCache<String> c = cache();
        c.get("a", 0);
        c.takeDue(0);
        c.put("a", new StockIndex.Stock(5, true), 100);
        assertEquals(5, c.get("a", 200).stored());
        assertEquals(List.of(), c.takeDue(1200), "新しい答えは問い直さない");
        assertEquals(5, c.get("a", 3100).stored(), "古くなっても数は出し続ける(点滅させない)");
        assertEquals(List.of("a"), c.takeDue(3100), "古くなったら問い直す");
    }

    @Test
    void stopsShowingCountsTooOldWhenTheServerStopsAnswering() {
        RemoteStockCache<String> c = cache();
        c.put("a", new StockIndex.Stock(5, false), 0);
        assertEquals(5, c.get("a", 8999).stored(), "寿命の 3 倍の内は出す");
        assertNull(c.get("a", 9000), "寿命の 3 倍を過ぎた数は出さない");
    }

    @Test
    void putBackReturnsKeysThatDidNotFitToTheQueue() {
        RemoteStockCache<String> c = cache();
        c.get("a", 0);
        c.get("b", 0);
        List<String> taken = c.takeDue(0);
        assertEquals(List.of("a", "b"), taken);
        c.putBack(List.of("b"));
        assertEquals(List.of("b"), c.takeDue(1000), "戻した品は次の回に送る(返事の待ちに残らない)");
    }

    @Test
    void zeroAndNotCraftableIsNotShown() {
        RemoteStockCache<String> c = cache();
        c.put("a", new StockIndex.Stock(0, false), 0);
        assertNull(c.get("a", 1));
    }

    @Test
    void unreachableClearsAndBacksOff() {
        RemoteStockCache<String> c = cache();
        c.put("a", new StockIndex.Stock(5, false), 0);
        c.unreachable(100);
        assertNull(c.get("a", 200));
        assertEquals(List.of(), c.takeDue(5000), "届かないと言われたら、しばらく問わない");
        c.get("a", 10100);
        assertEquals(List.of("a"), c.takeDue(10100), "間が明けたら、見えている品を問う");
        c.clear();
        assertTrue(c.takeDue(10200).isEmpty());
    }

    @Test
    void changingHeldItemsEndsTheBackoffButKeepsTheSendInterval() {
        RemoteStockCache<String> c = cache();
        c.held(1, 0);
        c.get("a", 0);
        assertEquals(List.of("a"), c.takeDue(0));
        c.unreachable(100);
        c.held(1, 1000);
        c.get("a", 1000);
        assertEquals(List.of(), c.takeDue(1000), "手持ちが同じなら、届かないの間は待つ");
        c.held(2, 1000);
        assertEquals(List.of("a"), c.takeDue(1000), "端末を手に入れたら、間を待たずに問う");
        c.unreachable(1100);
        c.held(3, 1200);
        c.get("a", 1200);
        assertEquals(List.of(), c.takeDue(1200), "前に送ってから短いほうの間隔の内は、手持ちが変わっても送らない");
        c.get("a", 1600);
        assertEquals(List.of("a"), c.takeDue(1600));

        RemoteStockCache<String> d = cache();
        d.held(1, 0);
        d.put("b", new StockIndex.Stock(5, false), 0);
        d.held(2, 100);
        assertEquals(5, d.get("b", 1100).stored(), "持ち替えても、出している数は消さない");
        assertEquals(List.of("b"), d.takeDue(1100), "持ち替えたら、出している数を問い直す");
    }
}
