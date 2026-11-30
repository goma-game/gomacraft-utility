package gomacraft.utility.mixin.emi_qio_stock;

import java.util.Map;
import java.util.UUID;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * QIO の画面の写しの全部の品(#121)。{@code getQIOItemList} は検索欄に字があると絞った一覧を返すので、在庫の数には使えない
 * (検索で外れた品の数が消える)。品の UUID → 品と数(数は Mekanism が同じ実体の中で書き換える —— Mekanism 10.7.19 の jar で
 * 確かめた)。
 */
@Mixin(QIOItemViewerContainer.class)
public interface QIOItemViewerContainerStockAccessor {
    @Accessor("cachedInventory")
    Map<UUID, QIOItemViewerContainer.ItemSlotData> gomacraftUtility$cachedInventory();
}
