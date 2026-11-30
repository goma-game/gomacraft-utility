package gomacraft.utility.mixin.occ_search_sync_toggle;

import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Occultism の倉庫の端末の検索欄(画面の部品に入っていない protected の欄)を読む(#124)。同期の反転の機能が使う。 */
@Mixin(StorageControllerGuiBase.class)
public interface StorageControllerGuiSyncAccessor {
    @Accessor("searchBar")
    EditBox gomacraftUtility$syncSearchBar();
}
