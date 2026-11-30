package gomacraft.utility.emiqio.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.mixin.emi_qio_quick_take.QIOItemViewerContainerTakeAccessor;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import java.util.Map;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.network.PacketUtils;
import mekanism.common.network.to_server.qio.PacketQIOItemViewerSlotShiftTake;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧の品を、Mekanism の QIO の画面(QIO ダッシュボード・携帯の QIO)を開いたまま、1 回の操作で QIO から持ち物へ取り出す
 * (#121)。操作のキーはほかの仕組みと共有する({@link QuickCraftKeys}。既定は Alt + 左クリック)。どれが動くかは開いている画面で
 * 決まる(QIO の画面なら、ここ)。
 *
 * <p>取り出しは、QIO の画面の品を Shift + クリックしたのと同じ(Mekanism 自身の通信 {@code PacketQIOItemViewerSlotShiftTake}。
 * 1 スタックを持ち物へ、入らない分は QIO へ戻す —— Mekanism 10.7.19 の jar の {@code QIOItemViewerContainer#onClick} と同じ形)。
 * サーバの側の確かめ(QIO の画面を開いているか)は Mekanism がする。画面を閉じている間は取り出さない。
 *
 * <p>QIO に無い品は、その旨を知らせて止める(EMI には渡さない。Ars Nouveau の側と同じ)。QIO には自動クラフトが無いので、数を
 * 決めて作る操作(中クリック)は扱わず、EMI に渡す。QIO に無い品で、作業台のレシピの材料がそろうなら、選んでいる作業台の窓へ
 * 並べる({@link QioGridCraft}。中身は Mekanism 自身の EMI の転送)。
 */
public final class QioQuickTake {
    private QioQuickTake() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiQioFeatures.QUICK_TAKE, () -> QuickCraftKeys.register(event)));
    }

    /** EMI がクリックを扱う前に呼ばれる(mixin)。扱ったら true(EMI には渡さない)。 */
    public static boolean onMouseClicked(double mouseX, double mouseY, int button) {
        if (SearchHistoryOverlay.isOverShownWindow(mouseX, mouseY)
                || !QuickCraftKeys.KEY.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(button))) {
            return false;
        }
        return handle(EmiApi.getHoveredStack((int) mouseX, (int) mouseY, false));
    }

    /** EMI がキーを扱う前に呼ばれる(mixin)。キーボードに割り当て直したとき用。 */
    public static boolean onKeyPressed(int keyCode, int scanCode) {
        if (SearchHistoryOverlay.isMouseOverShownWindow()
                || !QuickCraftKeys.KEY.isActiveAndMatches(InputConstants.getKey(keyCode, scanCode))) {
            return false;
        }
        return handle(EmiApi.getHoveredStack(false));
    }

    private static boolean handle(EmiStackInteraction hovered) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof QIOItemViewerContainer menu)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        EmiStack stack = QioStockBadges.singleStack(hovered.getStack());
        if (stack == null || !(stack.getKey() instanceof Item)) {
            return false;
        }
        ItemStack wanted = stack.getItemStack();
        if (wanted.isEmpty()) {
            return false;
        }
        // 作業台のレシピで作った 1 回分を持ち物へ移している途中は、次の操作を断る。出来上がりの待ちは捨てる
        if (Features.guard(EmiQioFeatures.GRID_CRAFT, QioGridCraft::refuseWhileMoving, false)) {
            return true;
        }
        Features.guard(EmiQioFeatures.GRID_CRAFT, QioGridCraft::cancelPending);
        QIOItemViewerContainer.ItemSlotData row = find(menu, wanted);
        if (row == null) {
            // QIO に無いが、作業台のレシピで材料がそろうなら、選んでいる作業台の窓に並べる(QioGridCraft)
            if (Features.guard(EmiQioFeatures.GRID_CRAFT, () -> QioGridCraft.tryStart(menu, hovered.getStack()), false)) {
                return true;
            }
            mc.player.displayClientMessage(
                    Component.translatable("gomacraft_utility.qio_quick_take.not_stored", stack.getName()), true);
            return true;
        }
        // QIO の画面の品を Shift + クリックしたのと同じ通信
        PacketUtils.sendToServer(new PacketQIOItemViewerSlotShiftTake(row.itemUUID()));
        return true;
    }

    /** 画面の写しの中の、その品(品と付加のデータで比べる。Mekanism の比べ方と同じ)。無い・数が 0 なら null。 */
    private static QIOItemViewerContainer.ItemSlotData find(QIOItemViewerContainer menu, ItemStack wanted) {
        Map<?, QIOItemViewerContainer.ItemSlotData> rows =
                ((QIOItemViewerContainerTakeAccessor) menu).gomacraftUtility$takeInventory();
        if (rows == null) {
            return null;
        }
        for (QIOItemViewerContainer.ItemSlotData row : rows.values()) {
            if (row != null && row.count() > 0 && ItemStack.isSameItemSameComponents(row.getInternalStack(), wanted)) {
                return row;
            }
        }
        return null;
    }
}
