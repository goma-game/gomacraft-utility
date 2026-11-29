package gomacraft.utility.mixin.emi_search_tooltip_cache;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.search.EmiSearch;
import gomacraft.utility.Features;
import gomacraft.utility.features.emi_search_tooltip_cache.EmiSearchTooltipCache;
import gomacraft.utility.features.emi_search_tooltip_cache.client.TooltipCacheClient;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * EMI の検索の焼き付け({@code EmiSearch.bake})の中の、品ごとのツールチップの文の作り({@code getTooltipText()})を、
 * 作り置きが在ればそれで代える(理由と形は {@code EmiSearchTooltipCache})。頭で鍵と保存を読み、終わりで保存か突き合わせを始める。
 *
 * <p>⚠ 元の処理({@code original.call})を {@code Features.guard} の中に入れない(guard が例外を飲み、品のツールチップの例外まで
 * 隠す —— 元は EMI が品ごとに拾ってログに出す)。機能が有効でないときは、元の処理だけを呼ぶ。
 */
@Mixin(EmiSearch.class)
public abstract class EmiSearchBakeMixin {
    @Group(name = "gomacraft_utility$emi_search_tooltip_cache$begin", min = 1)
    @Inject(method = "bake()V", at = @At("HEAD"), require = 0)
    private static void gomacraftUtility$begin(CallbackInfo ci) {
        Features.guard(EmiSearchTooltipCache.ID, TooltipCacheClient::begin);
    }

    @Group(name = "gomacraft_utility$emi_search_tooltip_cache$tooltip", min = 1)
    @WrapOperation(method = "bake()V",
            at = @At(value = "INVOKE", target = "Ldev/emi/emi/api/stack/EmiStack;getTooltipText()Ljava/util/List;"),
            require = 0)
    private static List<Component> gomacraftUtility$tooltip(EmiStack stack, Operation<List<Component>> original) {
        if (!Features.registry().isOn(EmiSearchTooltipCache.ID)) {
            return original.call(stack);
        }
        List<Component> cached = Features.guard(EmiSearchTooltipCache.ID, () -> TooltipCacheClient.lookup(stack), null);
        if (cached != null) {
            return cached;
        }
        List<Component> fresh = original.call(stack);
        Features.guard(EmiSearchTooltipCache.ID, () -> TooltipCacheClient.record(stack, fresh));
        return fresh;
    }

    @Group(name = "gomacraft_utility$emi_search_tooltip_cache$finish", min = 1)
    @Inject(method = "bake()V", at = @At("RETURN"), require = 0)
    private static void gomacraftUtility$finish(CallbackInfo ci) {
        Features.guard(EmiSearchTooltipCache.ID, TooltipCacheClient::finish);
    }
}
