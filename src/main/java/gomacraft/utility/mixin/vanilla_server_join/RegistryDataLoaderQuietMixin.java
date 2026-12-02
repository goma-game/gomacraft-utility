package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.features.vanilla_server_join.ModRegistryFill;
import java.util.Map;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * 登録の補い({@link ModRegistryFill})が、狭める途中で読み直すとき、バニラの読み込みが通らない項目ごとに出すエラーの塊を
 * ログに出さない(読み直すたびに同じ塊が並び、本当のエラーを埋める)。何を外したかは、補いが最後に 1 行にまとめる。
 *
 * <p>⚠ 黙らせるのは、補いが立てた thread ごとの印({@link ModRegistryFill#isQuiet})の間だけ(補いの 1 回目の読み込みの
 * エラーは、手がかりとしてそのまま出す)。ほかの読み込み(シングルプレイ・NeoForge のサーバの接続)は何も変わらない。
 * 元の処理({@code original.call})は印の外ではそのまま呼ぶ。
 */
@Mixin(RegistryDataLoader.class)
public abstract class RegistryDataLoaderQuietMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$registries_quiet", min = 1)
    @WrapOperation(method = "load(Lnet/minecraft/resources/RegistryDataLoader$LoadingFunction;Lnet/minecraft/core/RegistryAccess;Ljava/util/List;)Lnet/minecraft/core/RegistryAccess$Frozen;",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/resources/RegistryDataLoader;logErrors(Ljava/util/Map;)V"),
            require = 0)
    private static void gomacraftUtility$quietTrialErrors(Map<ResourceKey<?>, Exception> errors, Operation<Void> original) {
        if (ModRegistryFill.isQuiet()) {
            return;
        }
        original.call(errors);
    }
}
