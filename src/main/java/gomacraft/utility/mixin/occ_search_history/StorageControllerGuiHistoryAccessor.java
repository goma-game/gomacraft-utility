package gomacraft.utility.mixin.occ_search_history;

import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Occultism の倉庫の端末の検索欄(画面の部品に入っていない protected の欄)を読む(#124)。検索語の履歴の機能が使う
 * (F キー・同期の反転の機能と accessor を分けるのは、どれかを切って起動しても、ほかの機能が欄を引けるように)。
 */
@Mixin(StorageControllerGuiBase.class)
public interface StorageControllerGuiHistoryAccessor {
    @Accessor("searchBar")
    EditBox gomacraftUtility$historySearchBar();
}
