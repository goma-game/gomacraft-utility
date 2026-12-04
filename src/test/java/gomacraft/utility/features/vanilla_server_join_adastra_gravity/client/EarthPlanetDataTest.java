package gomacraft.utility.features.vanilla_server_join_adastra_gravity.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import earth.terrarium.adastra.api.systems.PlanetData;
import org.junit.jupiter.api.Test;

/**
 * NeoForge でないサーバとつないでいる間、Ad Astra の惑星のデータが無ければ地球のデータ(重力 1.0)を返すこと
 * (vanilla_server_join_adastra_gravity)。
 *
 * <p>残す理由: ここが黙って壊れると(重力の倍率を取り違える、条件の向きを逆にする)、NeoForge でないサーバで地上から
 * 跳べなくなる、または Ad Astra を積んだサーバの惑星の重力が地球の値に化け、何も赤くならない。
 */
class EarthPlanetDataTest {
    @Test
    void vanillaSessionWithoutDataUsesEarthGravity() {
        PlanetData earth = EarthPlanetData.orEarth(null, () -> true, () -> true);
        assertEquals(1.0f, earth.gravity());

        // サーバが送ったデータ(Ad Astra を積んだサーバ)はそのまま
        PlanetData moon = new PlanetData(false, (short) -160, 0.166f);
        assertSame(moon, EarthPlanetData.orEarth(moon, () -> true, () -> true));
        // NeoForge のサーバとの接続、機能を止めたときは、Ad Astra の扱いのまま
        assertNull(EarthPlanetData.orEarth(null, () -> false, () -> true));
        assertNull(EarthPlanetData.orEarth(null, () -> true, () -> false));
    }
}
