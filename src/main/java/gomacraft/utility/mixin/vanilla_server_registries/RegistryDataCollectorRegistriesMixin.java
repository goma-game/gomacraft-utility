package gomacraft.utility.mixin.vanilla_server_registries;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.features.vanilla_server_registries.ModRegistryFill;
import gomacraft.utility.features.vanilla_server_registries.VanillaServerRegistries;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * サーバから受け取った同期される登録を読むとき、相手が NeoForge でない接続なら、手元の Mod の項目を後ろに足して読む
 * (理由は {@code VanillaServerRegistries}、足し方は {@link ModRegistryFill})。印は {@code ClientConfigurationRegistriesMixin}
 * が立てる。
 *
 * <p>⚠ 足して読めなかったとき(と、機能が有効でない・FAILED のとき)は、元の読み込みを元の引数のまま回す(今までの動き)。
 * 元の読み込み({@code original.call} の元の引数の形)は guard の外で呼び、その例外を隠さない。足した形の読み込みの例外は
 * {@link ModRegistryFill} が受けて 1 行出す。
 */
@Mixin(targets = "net.minecraft.client.multiplayer.RegistryDataCollector$ContentsCollector")
public abstract class RegistryDataCollectorRegistriesMixin {
    @Group(name = "gomacraft_utility$vanilla_server_registries$append_mod_entries", min = 1)
    @WrapOperation(method = "loadRegistries(Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess;)Lnet/minecraft/core/RegistryAccess;",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/resources/RegistryDataLoader;load(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess;Ljava/util/List;)Lnet/minecraft/core/RegistryAccess$Frozen;"),
            require = 0)
    private RegistryAccess.Frozen gomacraftUtility$appendModEntries(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, RegistryAccess access, List<RegistryDataLoader.RegistryData<?>> registries,
            Operation<RegistryAccess.Frozen> original) {
        if (ModRegistryFill.isWanted()) {
            RegistryAccess.Frozen filled = Features.guard(VanillaServerRegistries.ID,
                    () -> ModRegistryFill.loadWithLocalData(elements, provider, registries,
                            (e, p, r) -> original.call(e, p, access, r)),
                    null);
            if (filled != null) {
                return filled;
            }
        }
        return original.call(elements, provider, access, registries);
    }
}
