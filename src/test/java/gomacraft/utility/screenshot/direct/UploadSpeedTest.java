package gomacraft.utility.screenshot.direct;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UploadSpeedTest {
    /** 長く待った 1 枚だけで遅いと決め、速くなれば小さい送りでも戻す。処理が長いだけの送りは、遅いと見ない。 */
    @Test
    void onlyALongWaitMakesAConnectionSlow() {
        UploadSpeed speed = new UploadSpeed();
        Object here = new Object();
        assertFalse(speed.slow(here).test(19_000_000), "最初の 1 枚");
        speed.sent(here, 1_100_000, 5_000);
        assertFalse(speed.slow(here).test(19_000_000), "処理が長いだけかもしれない");
        // 上り 1 Mbps ほど
        speed.sent(here, 3_500_000, 30_000);
        assertTrue(speed.slow(here).test(11_000_000));
        assertFalse(speed.slow(here).test(3_500_000));
        assertFalse(speed.slow(new Object()).test(11_000_000), "別の接続");
        speed.sent(here, 600_000, 6_000);
        assertTrue(speed.slow(here).test(11_000_000), "小さい送りでは、遅くはならず、まだ速くもない");
        speed.sent(here, 900_000, 2_000);
        assertFalse(speed.slow(here).test(11_000_000), "速くなった");
    }
}
