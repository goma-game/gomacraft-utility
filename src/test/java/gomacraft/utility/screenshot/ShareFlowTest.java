package gomacraft.utility.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ShareFlowTest {
    private static final byte[] DATA = {1};

    private static boolean add(ShareFlow flow, Object connection, String token) {
        return flow.add(connection, token, Path.of(token), Target.CHAT, "", false);
    }

    private static Optional<ShareFlow.Post> next(ShareFlow flow, Object connection, long millis) {
        return flow.next(connection, millis, post -> Optional.of(post.target()));
    }

    private static Optional<String> token(ShareFlow flow, Object connection, int upload) {
        return flow.outcome(connection, upload).map(ShareFlow.Post::token);
    }

    private static ShareFlow.Post start(ShareFlow flow, Object connection) {
        assertTrue(add(flow, connection, "t"));
        return next(flow, connection, 0).orElseThrow();
    }

    /** 読み込み・送信・返事の待ちのどこで接続が替わっても、新しい接続へ続けず、前の返事も受けず、新しい投稿はできる。 */
    @Test
    void neverContinuesOnAnotherConnection() {
        for (int stage = 0; stage < 3; stage++) {
            ShareFlow flow = new ShareFlow();
            Object before = new Object();
            Object after = new Object();
            ShareFlow.Post old = start(flow, before);
            if (stage >= 1) {
                assertTrue(flow.alive(before, old));
                flow.loaded(old, 7, DATA);
                assertEquals(Optional.of(old), flow.sending(before));
            }
            if (stage == 2) {
                flow.sent(old, 1, 1);
                assertFalse(add(flow, before, "t"), "返事を待つ間は、同じ 1 枚を重ねない");
            }
            assertTrue(flow.sending(after).isEmpty(), "段 " + stage);
            assertTrue(flow.outcome(after, 7).isEmpty(), "段 " + stage);
            ShareFlow.Post fresh = start(flow, after);
            assertFalse(flow.alive(after, old), "前の読み込みの終わりは、新しい 1 枚に触らない");
            assertTrue(flow.alive(after, fresh));
            flow.loaded(fresh, 8, DATA);
            assertTrue(flow.outcome(after, 7).isEmpty());
            assertEquals(Optional.of("t"), token(flow, after, 8));
        }
    }

    /** 続けて並べた分は、前の結果が出て間隔が空いてから順に始まる。返事の来ない 1 枚は、後ろを止め続けない。 */
    @Test
    void waitingScreenshotsGoOutInOrderWithAGap() {
        ShareFlow flow = new ShareFlow();
        Object here = new Object();
        long gap = ScreenshotRules.COOLDOWN_MILLIS;
        ShareFlow.Post first = start(flow, here);
        for (int i = 0; i < ShareFlow.MAX_WAITING; i++) {
            assertTrue(add(flow, here, "w" + i));
        }
        assertFalse(add(flow, here, "over"));
        assertTrue(next(flow, here, 100).isEmpty(), "前の 1 枚の途中");
        flow.loaded(first, 7, DATA);
        flow.sent(first, 1, 1);
        assertTrue(next(flow, here, 200).isEmpty(), "返事の待ち");
        assertEquals(Optional.of("t"), token(flow, here, 7));
        assertTrue(next(flow, here, 300).isEmpty());
        assertTrue(next(flow, here, 299 + gap).isEmpty(), "間隔が空くまで");
        ShareFlow.Post second = next(flow, here, 300 + gap).orElseThrow();
        assertEquals("w0", second.token());

        flow.loaded(second, 8, DATA);
        assertTrue(next(flow, here, 10_000).isEmpty());
        flow.sent(second, 1, 1);
        long lost = 10_000 + ScreenshotRules.TIMEOUT_MILLIS;
        assertTrue(next(flow, here, lost - 1).isEmpty());
        assertTrue(next(flow, here, lost).isEmpty());
        assertEquals("w1", next(flow, here, lost + gap).orElseThrow().token());
        assertFalse(add(flow, here, "w0"), "返事の来なかった 1 枚を、もう 1 度は出さない");
        flow.cancel();
        assertTrue(next(flow, here, lost + 2 * gap).isEmpty());
        assertEquals("w2", next(flow, here, lost + 3 * gap).orElseThrow().token(), "その後は、返事の無い分を待たない");
        flow.cancel();

        assertTrue(next(flow, new Object(), lost + 5 * gap).isEmpty(), "別の接続へは出さない");
        assertTrue(next(flow, here, lost + 9 * gap).isEmpty(), "戻っても、待っていた分は無い");
    }

    /** 並べた後に変わったことは、始めるときの中身に効く: 済んだ分は飛ばし、片方だけ残った分は絞り、出し直しは差し替える。 */
    @Test
    void whatChangedWhileWaitingIsRespected() {
        ShareFlow flow = new ShareFlow();
        Object here = new Object();
        for (String token : new String[] {"posted", "half", "edited"}) {
            assertTrue(flow.add(here, token, Path.of(token), Target.BOTH, "前", true));
        }
        assertTrue(flow.add(here, "edited", Path.of("edited"), Target.CHAT, "後", false));
        java.util.function.Function<ShareFlow.Post, Optional<Target>> check = post -> switch (post.token()) {
            case "posted" -> Optional.empty();
            case "half" -> Optional.of(Target.SCREENSHOT);
            default -> Optional.of(post.target());
        };
        ShareFlow.Post half = flow.next(here, 0, check).orElseThrow();
        assertEquals("half", half.token());
        assertEquals(Target.SCREENSHOT, half.target());
        flow.cancel();
        assertTrue(flow.next(here, 1, check).isEmpty());
        ShareFlow.Post edited = flow.next(here, 1 + ScreenshotRules.COOLDOWN_MILLIS, check).orElseThrow();
        assertEquals("後", edited.comment());
        assertEquals(Target.CHAT, edited.target());
        assertFalse(edited.auto());
        assertFalse(add(flow, here, "edited"), "始めた後は替えない");
    }
}
