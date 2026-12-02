package gomacraft.utility.mixin.vanilla_server_join;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.features.vanilla_server_join.ModRegistryFill;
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
 * (理由は {@code VanillaServerJoin}、足し方は {@link ModRegistryFill})。印は {@code ClientConfigurationRegistriesMixin}
 * が立てる。
 *
 * <p>⚠ 補いは、失敗しても入る処理を止めない: {@code Features.guard} を通さない(FAILED にすると、入る機能ごと止まる)。
 * 足した形の読み込みの例外は {@link ModRegistryFill} が受けて、狭めるか諦める。補い自身の不具合もここで受けて 1 行出す。
 * 足せなかったときは、元の読み込みを元の引数のまま回す(今までの動き)。元の引数の {@code original.call} は受けの外で呼び、
 * その例外は隠さない。
 */
@Mixin(targets = "net.minecraft.client.multiplayer.RegistryDataCollector$ContentsCollector")
public abstract class RegistryDataCollectorRegistriesMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$registries_append", min = 1)
    @WrapOperation(method = "loadRegistries(Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess;)Lnet/minecraft/core/RegistryAccess;",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/resources/RegistryDataLoader;load(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceProvider;Lnet/minecraft/core/RegistryAccess;Ljava/util/List;)Lnet/minecraft/core/RegistryAccess$Frozen;"),
            require = 0)
    private RegistryAccess.Frozen gomacraftUtility$appendModEntries(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, RegistryAccess access, List<RegistryDataLoader.RegistryData<?>> registries,
            Operation<RegistryAccess.Frozen> original) {
        if (ModRegistryFill.isWanted()) {
            RegistryAccess.Frozen filled = null;
            try {
                filled = ModRegistryFill.loadWithLocalData(elements, provider, registries,
                        (e, p, r) -> original.call(e, p, access, r));
            } catch (RuntimeException | LinkageError e) {
                ModRegistryFill.logGaveUp(e);
            }
            if (filled != null) {
                return filled;
            }
        }
        return original.call(elements, provider, access, registries);
    }
}
