package gomacraft.utility.mixin.vanilla_server_join;

import gomacraft.utility.features.vanilla_server_join.ModRegistryTags;
import net.minecraft.client.multiplayer.TagCollector;
import net.minecraft.core.RegistryAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * サーバのタグを当てた直後(NeoForge の {@code TagsUpdatedEvent} を出す前)に、補いが読んでおいた Mod の登録のタグを付ける
 * (#164。中身は {@link ModRegistryTags})。付ける前のタグは、補いで項目を足して読めたときだけ、設定の段の終わりの間に
 * 在る({@code ClientConfigurationRegistriesMixin} が抜けるときに捨てる)。遊びの段のタグの更新では何も無いので何もしない。
 *
 * <p>⚠ 補いと同じく {@code Features.guard} を通さない(付けられなくても入る処理を止めない。付ける前のタグは、機能が
 * 有効なときにしか作られない)。{@link ModRegistryTags#applyPending} は投げない。
 */
@Mixin(TagCollector.class)
public abstract class TagCollectorVanillaJoinMixin {
    @Group(name = "gomacraft_utility$vanilla_server_join$mod_registry_tags", min = 1)
    @Inject(method = "updateTags(Lnet/minecraft/core/RegistryAccess;Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/neoforged/bus/api/IEventBus;post(Lnet/neoforged/bus/api/Event;)Lnet/neoforged/bus/api/Event;"),
            require = 0)
    private void gomacraftUtility$bindModRegistryTags(RegistryAccess access, boolean memoryConnection, CallbackInfo ci) {
        ModRegistryTags.applyPending();
    }
}
