package gomacraft.utility.mixin.rs_search_sync_toggle;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.refinedmods.refinedstorage.common.api.grid.GridSynchronizer;
import com.refinedmods.refinedstorage.common.grid.screen.AbstractGridScreen;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.RsSearchTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Refined Storage の格子が「EMI と同期」の synchronizer を引くところ(格子の語を外へ写す {@code trySynchronizeFromGrid} と、
 * 外の語を格子へ写す {@code trySynchronizeToGrid}。Refined Storage 2.0.9 の jar で確かめた)だけで、引いた値をその場だけ
 * 読み替える(中身は {@link RsSearchTerminal#synchronizer})。
 *
 * <p>⚠ menu の {@code getSynchronizer} そのものを読み替えない: 格子の同期のボタンがこの値を読んで次の synchronizer を選び、
 * 設定のファイルへ書くので、読み替えた値がファイルに残ってしまう。
 */
@Mixin(AbstractGridScreen.class)
public abstract class AbstractGridScreenSyncMixin {
    @Group(name = "gomacraft_utility$rs_search_sync_toggle$from_grid", min = 1)
    @ModifyExpressionValue(
            method = "trySynchronizeFromGrid(Ljava/lang/String;)V",
            at = @At(value = "INVOKE",
                    target = "Lcom/refinedmods/refinedstorage/common/grid/AbstractGridContainerMenu;"
                            + "getSynchronizer()Lcom/refinedmods/refinedstorage/common/api/grid/GridSynchronizer;"),
            require = 0)
    private GridSynchronizer gomacraftUtility$fromGrid(GridSynchronizer configured) {
        return Features.guard(SearchFeatures.RS_SEARCH_SYNC_TOGGLE,
                () -> RsSearchTerminal.synchronizer(configured), configured);
    }

    @Group(name = "gomacraft_utility$rs_search_sync_toggle$to_grid", min = 1)
    @ModifyExpressionValue(
            method = "trySynchronizeToGrid()V",
            at = @At(value = "INVOKE",
                    target = "Lcom/refinedmods/refinedstorage/common/grid/AbstractGridContainerMenu;"
                            + "getSynchronizer()Lcom/refinedmods/refinedstorage/common/api/grid/GridSynchronizer;"),
            require = 0)
    private GridSynchronizer gomacraftUtility$toGrid(GridSynchronizer configured) {
        return Features.guard(SearchFeatures.RS_SEARCH_SYNC_TOGGLE,
                () -> RsSearchTerminal.synchronizer(configured), configured);
    }
}
