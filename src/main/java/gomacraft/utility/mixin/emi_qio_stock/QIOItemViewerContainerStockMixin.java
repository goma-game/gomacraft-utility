package gomacraft.utility.mixin.emi_qio_stock;

import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.emiqio.client.QioStockBadges;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.lib.inventory.HashedItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * QIO の画面の写しが変わったら、在庫の数の表を作り直す印を付ける(#121)。写しは Mekanism が同じ地図・同じ一覧の中で書き換える
 * ので、実体が替わったかでは分からない(品が 1 つ減って別の品が 1 つ増えると、種類の数も変わらない)。
 *
 * <p>差分は Mekanism の通信 {@code PacketUpdateItemViewer} から入る。NeoForge の既定どおり主の糸で扱われる(Mekanism 10.7.19 の
 * 登録は糸を指定しない)ので、描画と同じ糸で読む。見るだけで、写しの処理は変えない。
 */
@Mixin(QIOItemViewerContainer.class)
public abstract class QIOItemViewerContainerStockMixin {
    @Group(name = "gomacraft_utility$emi_qio_stock$handle_update", min = 1)
    @Inject(method = "handleUpdate", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$qioStockChanged(Object2LongMap<HashedItem.UUIDAwareHashedItem> itemMap,
            long countCapacity, int typeCapacity, CallbackInfo ci) {
        Features.guard(EmiQioFeatures.STOCK, QioStockBadges::markChanged);
    }

    @Group(name = "gomacraft_utility$emi_qio_stock$handle_kill", min = 1)
    @Inject(method = "handleKill", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$qioStockKilled(CallbackInfo ci) {
        Features.guard(EmiQioFeatures.STOCK, QioStockBadges::markChanged);
    }
}
