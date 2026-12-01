package gomacraft.utility.emirft;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RftReplyGateTest {
    private static final long MIN_INTERVAL = 1000;
    private static final long TIMEOUT = 5000;

    @Test
    void acceptsReplyForCurrentGeneration() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        assertFalse(gate.acceptReply(100), "送っていない返事は受けない");
        assertTrue(gate.canSend(100));
        gate.onSend(100);
        assertTrue(gate.acceptReply(150));
        assertFalse(gate.acceptReply(200), "2 重の返事は受けない");
    }

    @Test
    void dropsStaleReplyAcrossCloseThenOpen() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        // 閉画面(タブレット無し)で送信
        gate.onSend(1000);
        // 直後にスキャナーを開いてキャッシュを破棄
        gate.onClear();
        // サーバ下限が明けるまでは次を送らず待つ
        assertFalse(gate.canSend(1200));
        // 先着した閉画面の「届かない」返事は捨て、以後は新しい送信を許可する
        assertFalse(gate.acceptReply(1250));
        assertTrue(gate.canSend(1250));
        // 開画面で送り直し、その返事は受ける
        gate.onSend(1300);
        assertTrue(gate.acceptReply(1350));
    }

    @Test
    void dropsStaleReplyAcrossOpenThenCloseWithoutResending() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        // 開画面で送信
        gate.onSend(2000);
        // 閉じて clear(タブレット未所持なので以降送信されない)
        gate.onClear();
        // 開画面時の在庫データ返事が遅延到着しても破棄する
        assertFalse(gate.acceptReply(2100));
    }

    @Test
    void recoversAfterStaleReplyTimeout() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(1000);
        gate.onClear();
        // 最低間隔を過ぎたら新しい送信が可能になる(前の返事は欠損した想定)
        assertFalse(gate.canSend(1999));
        assertTrue(gate.canSend(2000));
        gate.onSend(2000);
        // 前のタイムアウト(1000 + 5000)以降に届いた返事は新しい送信への返事として通す
        assertTrue(gate.acceptReply(6000));
    }

    @Test
    void resetClearsStalePendingAcrossConnections() {
        RftReplyGate gate = new RftReplyGate(MIN_INTERVAL, TIMEOUT);
        gate.onSend(1000);
        gate.onClear();
        assertFalse(gate.canSend(1100));
        gate.reset();
        assertTrue(gate.canSend(1100));
        assertFalse(gate.acceptReply(1150));
        gate.onSend(1200);
        assertTrue(gate.acceptReply(1250));
    }
}
