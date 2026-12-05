package gomacraft.utility.features.vanilla_server_join_adastra_gravity.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import earth.terrarium.adastra.api.systems.PlanetData;
import org.junit.jupiter.api.Test;

/**
 * NeoForge でないサーバとつないでいる間、Ad Astra の惑星のデータによらず地球のデータ(重力 1.0)を返すこと
 * (vanilla_server_join_adastra_gravity)。
 *
 * <p>残す理由: ここが黙って壊れると(重力の倍率を取り違える、条件の向きを逆にする、前のサーバの古いデータを通す)、
 * NeoForge でないサーバで地上から跳べなくなる、または Ad Astra を積んだサーバの惑星の重力が地球の値に化け、何も赤くならない。
 */
class EarthPlanetDataTest {
    @Test
    void vanillaSessionUsesEarthGravity() {
        assertEquals(1.0f, EarthPlanetData.forSession(null, true).gravity());

        // 前に居た Ad Astra のサーバのデータ(月)が手元に残っていても、NeoForge でないサーバとつないでいる間は地球
        PlanetData moon = new PlanetData(false, (short) -160, 0.166f);
        assertEquals(1.0f, EarthPlanetData.forSession(moon, true).gravity());

        // NeoForge のサーバとの接続では、Ad Astra の扱いのまま(機能を止めたときは呼び手の guard がそのまま返す)
        assertSame(moon, EarthPlanetData.forSession(moon, false));
        assertNull(EarthPlanetData.forSession(null, false));
    }
}
