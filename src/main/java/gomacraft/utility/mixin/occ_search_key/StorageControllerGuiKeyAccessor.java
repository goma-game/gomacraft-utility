package gomacraft.utility.mixin.occ_search_key;

import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Occultism の倉庫の端末の検索欄(画面の部品に入っていない protected の欄)と、一覧の品のうちマウスの下のもの(描くたびに
 * 端末が書く protected の欄。一覧の品の上でなければ空)を読む(#124)。F キーの機能が使う。
 */
@Mixin(StorageControllerGuiBase.class)
public interface StorageControllerGuiKeyAccessor {
    @Accessor("searchBar")
    EditBox gomacraftUtility$keySearchBar();

    @Accessor("stackUnderMouse")
    ItemStack gomacraftUtility$stackUnderMouse();
}
