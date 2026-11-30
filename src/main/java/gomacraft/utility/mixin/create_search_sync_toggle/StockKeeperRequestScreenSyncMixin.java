package gomacraft.utility.mixin.create_search_sync_toggle;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.CreateSearchTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Create の Stock Keeper の画面が同期の設定({@code syncRecipeViewerSearch})を読むところ({@code syncJEI} の中。Create 6.0.10
 * の jar で確かめた)だけで、読んだ値をその場だけ反転する(中身は {@link CreateSearchTerminal#syncMode})。
 *
 * <p>⚠ 設定そのものを変えない: 同期のボタン(絵とツールチップ)と、ボタンでの切り替えがこの設定を読む。
 */
@Mixin(StockKeeperRequestScreen.class)
public abstract class StockKeeperRequestScreenSyncMixin {
    @Group(name = "gomacraft_utility$create_search_sync_toggle$sync_mode", min = 1)
    @ModifyExpressionValue(
            method = "syncJEI",
            at = @At(value = "INVOKE",
                    target = "Lnet/createmod/catnip/config/ConfigBase$ConfigEnum;get()Ljava/lang/Object;"),
            require = 0)
    private Object gomacraftUtility$syncMode(Object configured) {
        return Features.guard(SearchFeatures.CREATE_SEARCH_SYNC_TOGGLE,
                () -> CreateSearchTerminal.syncMode(configured), configured);
    }
}
