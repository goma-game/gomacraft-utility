package gomacraft.utility.mixin.occ_search_sync_toggle;

import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.OccSearchTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Occultism の倉庫の端末が「EMI(と JEI)と同期する」設定({@code JeiSettings#isJeiSearchSynced})を、検索語を写すところで
 * 読んだ値だけを、その場で反転する(中身は {@link OccSearchTerminal#synced})。写すところは 3 つ(1.227.0 の jar で
 * 確かめた): 開いたとき({@code init}。EMI の検索語を端末の欄へ)・キーを押したとき({@code keyPressed})・文字を打った
 * とき({@code charTyped})(どちらも端末の欄の語を EMI へ)。
 *
 * <p>⚠ ボタンの絵と説明({@code initButtons}・{@code drawTooltips})の読みは変えない(設定そのものは変えないので、ボタンは
 * 設定のままを見せる)。injector は写すところごとに分ける(group を共有すると、1 つが当て損ねても気付かない)。
 */
@Mixin(StorageControllerGuiBase.class)
public abstract class StorageControllerGuiSyncMixin {
    @Group(name = "gomacraft_utility$occ_search_sync_toggle$init", min = 1)
    @ModifyExpressionValue(method = "init()V", at = @At(value = "INVOKE",
            target = "Lcom/klikli_dev/occultism/integration/jei/JeiSettings;isJeiSearchSynced()Z"), require = 0)
    private boolean gomacraftUtility$syncedOnInit(boolean configured) {
        return Features.guard(SearchFeatures.OCC_SEARCH_SYNC_TOGGLE, () -> OccSearchTerminal.synced(configured),
                configured);
    }

    @Group(name = "gomacraft_utility$occ_search_sync_toggle$key_pressed", min = 1)
    @ModifyExpressionValue(method = "keyPressed", at = @At(value = "INVOKE",
            target = "Lcom/klikli_dev/occultism/integration/jei/JeiSettings;isJeiSearchSynced()Z"), require = 0)
    private boolean gomacraftUtility$syncedOnKey(boolean configured) {
        return Features.guard(SearchFeatures.OCC_SEARCH_SYNC_TOGGLE, () -> OccSearchTerminal.synced(configured),
                configured);
    }

    @Group(name = "gomacraft_utility$occ_search_sync_toggle$char_typed", min = 1)
    @ModifyExpressionValue(method = "charTyped", at = @At(value = "INVOKE",
            target = "Lcom/klikli_dev/occultism/integration/jei/JeiSettings;isJeiSearchSynced()Z"), require = 0)
    private boolean gomacraftUtility$syncedOnChar(boolean configured) {
        return Features.guard(SearchFeatures.OCC_SEARCH_SYNC_TOGGLE, () -> OccSearchTerminal.synced(configured),
                configured);
    }
}
