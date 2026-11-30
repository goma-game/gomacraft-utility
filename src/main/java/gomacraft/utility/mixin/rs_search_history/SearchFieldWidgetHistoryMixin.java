package gomacraft.utility.mixin.rs_search_history;

import com.refinedmods.refinedstorage.common.support.widget.SearchFieldWidget;
import gomacraft.utility.Features;
import gomacraft.utility.search.SearchFeatures;
import gomacraft.utility.search.client.RsSearchTerminal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Refined Storage の格子の検索欄の、Refined Storage 自身の検索の履歴(↑↓で前の語を出す。
 * {@code SearchFieldWidget#historyRelatedKeyPressed}。Refined Storage 2.0.9 の jar で確かめた)を止め、この Mod の検索の
 * 履歴(欄の横のウィンドウ。AE2 の端末・EMI・ほかの端末と同じ帳)に置き換える(持ち主の決定 —— #116)。↑↓は履歴の
 * ウィンドウが受ける。
 *
 * <p>止めるのは格子の画面の欄だけ(この Mod の履歴のウィンドウを出す所)。Refined Storage のほかの画面の検索欄は、
 * Refined Storage 自身の履歴のまま。
 */
@Mixin(SearchFieldWidget.class)
public abstract class SearchFieldWidgetHistoryMixin {
    @Group(name = "gomacraft_utility$rs_search_history$own_history", min = 1)
    @Inject(method = "historyRelatedKeyPressed(I)Z", at = @At("HEAD"), cancellable = true, require = 0)
    private void gomacraftUtility$ownHistory(int key, CallbackInfoReturnable<Boolean> cir) {
        if (Features.guard(SearchFeatures.RS_SEARCH_HISTORY, RsSearchTerminal::replacesOwnHistory, false)) {
            cir.setReturnValue(false);
        }
    }
}
