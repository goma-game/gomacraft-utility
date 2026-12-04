package gomacraft.utility.mixin.vanilla_server_join_adastra_gravity;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import earth.terrarium.adastra.api.systems.PlanetData;
import earth.terrarium.adastra.client.utils.ClientData;
import gomacraft.utility.features.vanilla_server_join_adastra_gravity.client.EarthPlanetData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Ad Astra の手元の惑星のデータ({@code ClientData#getLocalData})が無いとき、NeoForge でないサーバとつないでいる間だけ
 * 地球のデータを返す(範囲と理由は {@code VanillaServerJoinAdAstraGravity})。
 *
 * <p>当てるのは Ad Astra の公開の読み口の戻り値。重力の式を持つ Ad Astra の {@code travel} の手当て(mixin の中の
 * メソッド)には当てない(mixin の手当ての名前は Mixin が付け直すので当て先として固くない)。読み口の戻り値を替えるので、
 * 同じデータを読むほかの所(宇宙服の表示など)も、地上の値を読む。データが在るとき(Ad Astra を積んだサーバ)は
 * 手を付けない。判定は読み口のたびに機能の有効を問い、投げない。
 */
@Mixin(ClientData.class)
public abstract class ClientDataEarthMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join_adastra_gravity$local_data", min = 1)
    @ModifyReturnValue(method = "getLocalData", at = @At("RETURN"), require = 0)
    private static PlanetData gomacraftUtility$orEarth(PlanetData data) {
        return EarthPlanetData.orEarth(data);
    }
}
