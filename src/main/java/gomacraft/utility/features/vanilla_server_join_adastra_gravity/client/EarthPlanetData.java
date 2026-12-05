package gomacraft.utility.features.vanilla_server_join_adastra_gravity.client;

import earth.terrarium.adastra.api.systems.PlanetData;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import gomacraft.utility.features.vanilla_server_join_adastra_gravity.VanillaServerJoinAdAstraGravity;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとつないでいる間、Ad Astra の手元の惑星のデータの代わりに返す、地球のデータ(範囲と理由は
 * {@code VanillaServerJoinAdAstraGravity})。
 */
public final class EarthPlanetData {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    /** 地球の温度(Ad Astra の地上の値)。重力の手当てには効かず、宇宙服の表示などが読む。 */
    private static final short EARTH_TEMPERATURE = 15;
    private static final AtomicBoolean WARNED_USE = new AtomicBoolean();

    private EarthPlanetData() {
    }

    /**
     * 返す値。NeoForge でないサーバとつないでいる間は、データの有無によらず地球。ほかはそのまま。機能の有効と例外は
     * 呼び手の {@code Features.guard} が持つ。
     */
    public static PlanetData forSession(PlanetData data) {
        return forSession(data, VanillaBlockStateIds.vanillaSession());
    }

    static PlanetData forSession(PlanetData data, boolean vanillaSession) {
        if (!vanillaSession) {
            return data;
        }
        if (WARNED_USE.compareAndSet(false, true)) {
            LOGGER.warn("gomacraft_utility: " + VanillaServerJoinAdAstraGravity.ID + ": NeoForge でないサーバとつないでいる間は、"
                    + "Ad Astra の惑星のデータ(届かないか、前のサーバの古いもの)を使わず、地球のデータ(重力 1.0)を使う");
        }
        // 呼び手が書き換えうる(setGravity など)ので、毎回作る
        return new PlanetData(true, EARTH_TEMPERATURE, 1.0f);
    }
}
