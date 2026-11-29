package gomacraft.utility.mixin.rs_english_search;

import com.refinedmods.refinedstorage.common.api.grid.view.GridResourceAttributeKey;
import com.refinedmods.refinedstorage.common.grid.view.ItemGridResource;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.search.client.EnglishNames;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Refined Storage の格子の品の、検索で引く名前に英語名を足す(#89)。
 *
 * <p>Refined Storage の名前の検索は、品の {@code getSearchableNames()} の各語に検索語が含まれるかを見る
 * ({@code GridQueryParser}。語も検索語も同じ形に揃えてから比べる)。語の集合は品の作成のときに 1 回だけ作られ
 * ({@code ItemGridResource} の作成。表示名と既定の名前)、品は格子の写しの中で使い回される。だから作成の最後に、英語名を
 * 1 つ足すだけにする(検索のたびには何もしない)。集合は Refined Storage の中で書き換えられる {@code HashSet}(2.0.9 の jar で
 * 確かめた)。⚠ 言語を切り替えた後は、作り直された品から新しい英語名になる。
 */
@Mixin(ItemGridResource.class)
public abstract class ItemGridResourceEnglishMixin {
    @Group(name = "gomacraft_utility$rs_english_search$add_english_name", min = 1)
    @Inject(method = "<init>", at = @At("TAIL"), require = 0)
    private void gomacraftUtility$addEnglishName(ItemResource resource, ItemStack stack, String name, String itemName,
            Function<GridResourceAttributeKey, Set<String>> attributes, CallbackInfo ci) {
        Features.guard(EmiRsFeatures.ENGLISH_SEARCH, () -> {
            String english = EnglishNames.lowerCase(stack.getHoverName());
            if (english != null && !english.isEmpty()) {
                ((ItemGridResource) (Object) this).getSearchableNames().add(english);
            }
        });
    }
}
