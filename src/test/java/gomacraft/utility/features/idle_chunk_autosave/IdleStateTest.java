package gomacraft.utility.features.idle_chunk_autosave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** いつ見送り、いつ控えを取るか。 */
class IdleStateTest {
    private final IdleState state = new IdleState();
    private int marks;

    private void tick(int players) {
        state.tick(players, () -> marks++);
    }

    @Test
    void marksOnceEachTimeTheLastPlayerLeaves() {
        assertFalse(state.idle(0), "控えを取るまでは見送らない");
        tick(0);
        assertTrue(state.idle(0));
        tick(0);
        assertEquals(1, marks, "誰も居ないままなら、取り直さない");

        // 人が入った: tick の終わりの前から見送らない
        assertFalse(state.idle(1));
        tick(1);
        // 抜けた: 控えを取る tick の終わりまでは見送らない(居た間に変わったチャンクを落とさない)
        assertFalse(state.idle(0));
        tick(0);
        assertEquals(2, marks);
        assertTrue(state.idle(0));
    }

    @Test
    void takesANewMarkAfterReset() {
        tick(0);
        state.reset();
        assertFalse(state.idle(0));
        tick(0);
        assertEquals(2, marks);
        assertTrue(state.idle(0));
    }
}
