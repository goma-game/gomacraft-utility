package gomacraft.utility.features.emi_search_tooltip_cache;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** 修飾キーを押していたかもしれない区間(emi_search_tooltip_cache)。時刻は tick(50)ごとの合成の値。 */
class ModifierLogTest {
    @Test
    void spanCoversFromPreviousObservationToRelease() {
        ModifierLog log = new ModifierLog();
        log.observe(0, false);
        log.observe(50, false);
        log.observe(100, true);
        log.observe(150, true);
        log.observe(200, false);
        log.observe(250, false);
        // 押したのは 50 と 100 の間のどこか、離したのは 150 と 200 の間のどこか → 50..200 を押していたかもしれない
        assertTrue(log.touched(60, 70));
        assertTrue(log.touched(180, 190));
        assertTrue(log.touched(0, 50));
        assertFalse(log.touched(0, 49));
        assertFalse(log.touched(201, 240));
        assertTrue(log.observedAfter(240));
        assertFalse(log.observedAfter(250));
        assertFalse(log.downNow());
    }

    @Test
    void openSpanTouchesEverythingAfterItsStart() {
        ModifierLog log = new ModifierLog();
        log.observe(0, false);
        log.observe(50, true);
        assertTrue(log.downNow());
        assertTrue(log.touched(1_000, 2_000));
        assertFalse(log.touched(-100, -1));
        assertTrue(log.lastTouched() >= 50);
    }

    @Test
    void neverPressedTouchesNothing() {
        ModifierLog log = new ModifierLog();
        assertFalse(log.observedAfter(0));
        for (long t = 0; t <= 1_000; t += 50) {
            log.observe(t, false);
        }
        assertFalse(log.touched(0, 1_000));
        assertTrue(log.lastTouched() == Long.MIN_VALUE);
    }
}
