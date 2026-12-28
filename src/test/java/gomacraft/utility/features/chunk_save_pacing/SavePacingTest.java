package gomacraft.utility.features.chunk_save_pacing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** いつ延ばし、いつバニラの 10 秒のままにするか。 */
class SavePacingTest {
    private static final long QUIET = SavePacing.QUIET_MILLIS;
    private static final long EXTRA = SavePacing.EXTRA_MILLIS;
    private static final long STORED = 1_000_000L;

    private final SavePacing pacing = new SavePacing(QUIET);

    private long ask(boolean blockChanged, int players, long now) {
        return pacing.readyAt(STORED, blockChanged, players, now);
    }

    @Test
    void waitsOutTheQuietTimeAfterStartAndAfterTheLastPlayer() {
        assertEquals(STORED, ask(false, 0, 0), "起動の直後は延ばさない");
        assertEquals(STORED, ask(false, 0, QUIET - 1));
        assertEquals(STORED + EXTRA, ask(false, 0, QUIET));
        // 人が入った次の問いから、もう延ばさない
        assertEquals(STORED, ask(false, 1, QUIET + 10));
        assertEquals(STORED, ask(false, 3, QUIET * 10));
        // 抜けた直後は、居た間に変わった物を書き終えるまで延ばさない
        assertEquals(STORED, ask(false, 0, QUIET * 11 - 1));
        assertEquals(STORED + EXTRA, ask(false, 0, QUIET * 11));
    }

    @Test
    void blockChangesFirstSavesAndForcedSavesKeepTheVanillaPace() {
        ask(false, 0, 0);
        long now = QUIET * 2;
        assertEquals(STORED + EXTRA, ask(false, 0, now));
        assertEquals(STORED, ask(true, 0, now), "ブロックが変わったチャンク");
        assertEquals(-1, pacing.readyAt(-1, false, 0, now), "まだ保存していないチャンクは、すぐ保存してよい");
        pacing.forced(true);
        assertEquals(STORED, ask(false, 0, now), "頼まれた保存の間");
        pacing.forced(false);
        assertEquals(STORED + EXTRA, ask(false, 0, now));
    }
}
