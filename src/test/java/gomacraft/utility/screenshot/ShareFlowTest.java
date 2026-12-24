package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ShareFlowTest {
    private static final byte[] DATA = {1};

    /** 読み込み・送信・返事の待ちのどこで接続が替わっても、新しい接続へ続けず、前の返事も受けず、新しい投稿はできる。 */
    @Test
    void neverContinuesOnAnotherConnection() {
        for (int stage = 0; stage < 3; stage++) {
            ShareFlow flow = new ShareFlow();
            Object before = new Object();
            Object after = new Object();
            ShareFlow.Post old = flow.begin(before, "t", Target.CHAT, "").orElseThrow();
            if (stage >= 1) {
                assertTrue(flow.alive(before, old));
                flow.loaded(old, 7, DATA);
                assertEquals(Optional.of(old), flow.sending(before));
            }
            if (stage == 2) {
                flow.sent(old, 1, 1);
                assertTrue(flow.begin(before, "t", Target.CHAT, "").isEmpty(), "返事を待つ間は、同じ 1 枚を重ねない");
            }
            assertTrue(flow.sending(after).isEmpty(), "段 " + stage);
            assertTrue(flow.outcome(after, 7).isEmpty(), "段 " + stage);
            ShareFlow.Post fresh = flow.begin(after, "t", Target.CHAT, "").orElseThrow();
            assertFalse(flow.alive(after, old), "前の読み込みの終わりは、新しい 1 枚に触らない");
            assertTrue(flow.alive(after, fresh));
            flow.loaded(fresh, 8, DATA);
            assertTrue(flow.outcome(after, 7).isEmpty());
            assertEquals(Optional.of("t"), flow.outcome(after, 8));
        }
    }
}
