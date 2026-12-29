package gomacraft.utility.features.idle_chunk_autosave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** いつ見送り、いつ控えを取るか。 */
class IdleStateTest {
    private final IdleState state = new IdleState();
    private int marks;
    private boolean savingOff;

    private void tick(int players) {
        state.tick(players, savingOff, () -> marks++);
    }

    private boolean idle(int players) {
        return state.idle(players, 0);
    }

    @Test
    void marksOnceEachTimeTheLastPlayerLeaves() {
        assertFalse(idle(0), "控えを取るまでは見送らない");
        tick(0);
        assertTrue(idle(0));
        tick(0);
        assertEquals(1, marks, "誰も居ないままなら、取り直さない");

        // 人が入った: tick の終わりの前から見送らない
        assertFalse(idle(1));
        tick(1);
        // 抜けた: 控えを取る tick の終わりまでは見送らない(居た間に変わったチャンクを落とさない)
        assertFalse(idle(0));
        tick(0);
        assertEquals(2, marks);
        assertTrue(idle(0));
    }

    @Test
    void takesANewMarkAfterReset() {
        tick(0);
        state.reset();
        assertFalse(idle(0));
        tick(0);
        assertEquals(2, marks);
        assertTrue(idle(0));
    }

    @Test
    void waitsForSavingToResumeBeforeMarking() {
        tick(1);
        savingOff = true;
        tick(0);
        tick(0);
        assertEquals(0, marks, "保存を止めている間は控えない");
        assertFalse(idle(0));
        savingOff = false;
        tick(0);
        assertEquals(1, marks, "再開した後に、待っている全部を控える");
        assertTrue(idle(0));
        // 誰も居ないまま保存を止めて戻しても(ワールドの控えを取るときなど)、取り直さない
        savingOff = true;
        tick(0);
        savingOff = false;
        tick(0);
        assertEquals(1, marks);
    }

    @Test
    void stopsLeavingChunksWhenTheAutosaveDoesNotCome() {
        tick(0);
        int limit = IdleState.AUTOSAVE_LIMIT_TICKS;
        state.saved(100);
        assertTrue(state.idle(0, 100 + limit - 1));
        assertFalse(state.idle(0, 100 + limit));
        state.saved(100 + limit);
        assertTrue(state.idle(0, 100 + limit), "保存が来たら、また見送る");
    }
}
