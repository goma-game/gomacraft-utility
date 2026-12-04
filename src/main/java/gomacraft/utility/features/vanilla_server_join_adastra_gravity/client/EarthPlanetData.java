package gomacraft.utility.features.vanilla_server_join_adastra_gravity.client;

import earth.terrarium.adastra.api.systems.PlanetData;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.client.VanillaBlockStateIds;
import gomacraft.utility.features.vanilla_server_join_adastra_gravity.VanillaServerJoinAdAstraGravity;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Ad Astra の手元の惑星のデータが無いときに代わりに返す、地球のデータ(範囲と理由は
 * {@code VanillaServerJoinAdAstraGravity})。
 */
public final class EarthPlanetData {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    /** 地球の温度(Ad Astra の地上の値)。重力の手当てには効かず、宇宙服の表示などが読む。 */
    private static final short EARTH_TEMPERATURE = 15;
    private static final AtomicBoolean WARNED_USE = new AtomicBoolean();
    private static final AtomicBoolean WARNED_JUDGE = new AtomicBoolean();

    private EarthPlanetData() {
    }

    /** 返す値。データが在ればそのまま、無くて NeoForge でないサーバとつないでいる間で機能が有効なら地球。投げない。 */
    public static PlanetData orEarth(PlanetData data) {
        return orEarth(data, VanillaBlockStateIds::vanillaSession,
                () -> Features.registry().isOn(VanillaServerJoinAdAstraGravity.ID));
    }

    static PlanetData orEarth(PlanetData data, BooleanSupplier vanillaSession, BooleanSupplier isOn) {
        if (data != null) {
            return data;
        }
        try {
            if (!vanillaSession.getAsBoolean() || !isOn.getAsBoolean()) {
                return null;
            }
            if (WARNED_USE.compareAndSet(false, true)) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinAdAstraGravity.ID + ": NeoForge でないサーバは Ad Astra の"
                        + "惑星のデータを送らないので、地球のデータ(重力 1.0)を使う");
            }
            // 呼び手が書き換えうる(setGravity など)ので、毎回作る
            return new PlanetData(true, EARTH_TEMPERATURE, 1.0f);
        } catch (RuntimeException e) {
            // 判定が落ちたら、Ad Astra の扱いのまま(これまでどおり)
            if (WARNED_JUDGE.compareAndSet(false, true)) {
                LOGGER.warn("gomacraft_utility: " + VanillaServerJoinAdAstraGravity.ID + ": 地球のデータを使うかの判定が落ちた", e);
            }
            return null;
        }
    }
}
