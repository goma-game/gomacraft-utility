package gomacraft.utility.emirft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RftReplyGateTest {
    private static final long MIN_INTERVAL = 1000;
    private static final long TIMEOUT = 5000;

    @Test
    void acceptsEveryReplyWithoutClear() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        // サーバが重く、答えが 1.3 秒を越えて遅れて、2 本の問いが宙に浮く
        assertTrue(gate.canSend(0));
        gate.onSend(0);
        assertTrue(gate.canSend(1300));
        gate.onSend(1300);
        // 切替が無ければ、続けて届いた 2 本とも受ける(2 本目を捨てると、その品は期限まで待たされる)
        assertTrue(gate.acceptReply(2700), "1 本目の答えを受ける");
        assertTrue(gate.acceptReply(2800), "2 本目の答えも受ける");
        // 頼んでいない答え(期限を過ぎてから届いたなど)も、切替が無ければ受ける(直す前と同じ)
        assertTrue(gate.acceptReply(2900));
    }

    @Test
    void dropsBothRepliesInFlightAtClear() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(0);
        gate.onSend(1300);
        // 2 本が宙にあるまま画面を開閉した
        gate.onClear();
        // 1 本目の古い答えを捨てる。2 本目がまだなので、新しい問いは送らない(送ると、古い答えと区別できない)
        assertFalse(gate.acceptReply(2000), "切替の前の 1 本目の答えは捨てる");
        assertFalse(gate.canSend(2400), "切替の前の問いが残る間は送らない");
        // 2 本目の古い答えも捨てる
        assertFalse(gate.acceptReply(2500), "切替の前の 2 本目の答えも捨てる");
        // 切替の前の問いが片付いたので送れる。その答えは受ける
        assertTrue(gate.canSend(2500));
        gate.onSend(2500);
        assertTrue(gate.acceptReply(2600), "切替の後の問いの答えは受ける");
    }

    @Test
    void mergedStaleRepliesHoldUntilTimeoutThenAcceptFresh() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(0);
        gate.onSend(1300);
        gate.onClear();
        // サーバが 2 本の問いをまとめて 1 つで答えた(どちらの答えかは分からないので、切替の前の答えとして捨てる)
        assertFalse(gate.acceptReply(2000));
        // 2 本目の答えは来ない。来ないまま新しい問いを送ると、その答えと古い答えを区別できないので、期限まで送らない
        assertFalse(gate.canSend(2100));
        assertFalse(gate.canSend(1300 + TIMEOUT - 1));
        assertTrue(gate.canSend(1300 + TIMEOUT), "期限で外したら送る");
        gate.onSend(1300 + TIMEOUT);
        // 新しい問いの答えは受ける
        assertTrue(gate.acceptReply(1300 + TIMEOUT + 100), "切替の後の問いの答えは受ける");
    }

    @Test
    void holdsUntilServerFloorAfterLastStaleSend() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(1000);
        gate.onClear();
        // 古い答えが早く届いても、切替の前の最後の送りからサーバの下限が明けるまでは送らない
        // (古いサーバは下限を割った問いを黙って捨てる)
        assertFalse(gate.acceptReply(1200));
        assertFalse(gate.canSend(1999));
        assertTrue(gate.canSend(2000));
    }

    @Test
    void clearIsIdempotentAndClearWithNothingInFlightDoesNotHold() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        // 何も宙に無いときの切替は、待たせない
        gate.onClear();
        assertTrue(gate.canSend(0));
        gate.onSend(5000);
        // 同じ切替で 2 回呼ばれても、捨てるのは 1 本だけ
        gate.onClear();
        gate.onClear();
        assertFalse(gate.acceptReply(5100));
        assertTrue(gate.canSend(6000));
        gate.onSend(6000);
        assertTrue(gate.acceptReply(6100));
    }

    @Test
    void resetForgetsQueriesOfPreviousConnection() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(1000);
        gate.onClear();
        assertFalse(gate.canSend(1100));
        gate.reset();
        assertTrue(gate.canSend(1100));
        gate.onSend(1200);
        assertTrue(gate.acceptReply(1250));
    }
}
