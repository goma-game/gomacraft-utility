package gomacraft.utility.mixin.qio_english_search;

import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.emiqio.client.QioEnglishSearch;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mekanism の QIO の画面の名前の検索(前置きの無い語)の比べに、英語名の比べを足す(#121。中身は {@link QioEnglishSearch})。
 *
 * <p>当て先は {@code SearchQueryParser.QueryType} の名前の形(列挙の最初の値の本体のクラス {@code QueryType$1}。表示名で
 * 比べる —— Mekanism 10.7.19 の jar で確かめた)。Mod・ツールチップ・タグの形には触らない。元の比べが当たった品には何もしない。
 */
@Mixin(targets = "mekanism.common.content.qio.SearchQueryParser$QueryType$1")
public abstract class QioNameQueryEnglishMixin {
    @Group(name = "gomacraft_utility$qio_english_search$name_matches", min = 1)
    @Inject(method = "matches", at = @At("RETURN"), cancellable = true, require = 0)
    private void gomacraftUtility$addEnglishName(Level level, Player player, String key, ItemStack stack,
            CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            return;
        }
        if (Features.guard(EmiQioFeatures.ENGLISH_SEARCH, () -> QioEnglishSearch.matches(key, stack), false)) {
            cir.setReturnValue(true);
        }
    }
}
