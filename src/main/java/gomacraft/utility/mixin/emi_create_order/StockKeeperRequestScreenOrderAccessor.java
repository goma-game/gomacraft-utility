package gomacraft.utility.mixin.emi_create_order;

import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Stock Keeper の画面の列の数(package-private。注文の欄に並べられる品の種類の上限 —— Create の画面の左クリックと同じ)。 */
@Mixin(StockKeeperRequestScreen.class)
public interface StockKeeperRequestScreenOrderAccessor {
    @Accessor("cols")
    int gomacraftUtility$cols();
}
