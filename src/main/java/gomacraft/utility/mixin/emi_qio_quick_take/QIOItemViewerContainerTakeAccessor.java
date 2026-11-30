package gomacraft.utility.mixin.emi_qio_quick_take;

import java.util.Map;
import java.util.UUID;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * QIO の画面の写しの全部の品(#121。取り出す品の UUID を引く)。在庫の数の機能({@code emi_qio_stock})の accessor とは分ける
 * (あちらを切っても、取り出しが止まらないように)。{@code getQIOItemList} は検索欄で絞った一覧なので使わない。
 */
@Mixin(QIOItemViewerContainer.class)
public interface QIOItemViewerContainerTakeAccessor {
    @Accessor("cachedInventory")
    Map<UUID, QIOItemViewerContainer.ItemSlotData> gomacraftUtility$takeInventory();
}
