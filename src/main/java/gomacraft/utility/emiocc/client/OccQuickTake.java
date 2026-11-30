package gomacraft.utility.emiocc.client;

import com.klikli_dev.occultism.common.container.storage.StorageControllerContainerBase;
import com.klikli_dev.occultism.network.Networking;
import com.klikli_dev.occultism.network.messages.MessageTakeItem;
import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧の品を、Occultism の倉庫の端末を開いたまま、1 回の操作で端末から持ち物へ取り出す(#124)。操作のキーは
 * AE2・Refined Storage・Ars Nouveau の側と共有する({@link QuickCraftKeys}。既定は Alt + 左クリック)。どれが動くかは
 * 開いている画面で決まる(Occultism の端末なら、ここ)。
 *
 * <p>取り出しは、端末の一覧の品を Shift + クリックしたのと同じ(Occultism 自身の通信 {@code MessageTakeItem} を、
 * 左クリック・Shift・Ctrl なしで送る。サーバは 1 スタックまでを持ち物へ渡し、入らない分は足元へ落とす —— 1.227.0 の
 * {@code MessageTakeItem#onServerReceived})。サーバの側の確かめ(端末を開いているか)は Occultism がする。送る品は、
 * 端末の画面がそうするのと同じく、画面の側の写しの品の実物(サーバは品と付加のデータで比べる)。
 * 端末に無い品で、作業台のレシピの材料がそろうなら、端末の作業台の格子へ並べる({@link OccGridCraft})。それも無理なら
 * その旨を知らせて止める(EMI には渡さない)。数を決めて作る操作(中クリック)は扱わず、EMI に渡す。
 *
 * <p>既知の限界: 端末に在るかは品と付加のデータの完全一致で探す(EMI の品は付加のデータを持たないことが多いので、
 * 名前を付けた品・中身を持つ品は、EMI の一覧からは取り出せず、格子へ並べる側か「無い」の知らせへ回る)。
 */
public final class OccQuickTake {
    private OccQuickTake() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiOccFeatures.QUICK_TAKE, () -> QuickCraftKeys.register(event)));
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
        StorageControllerContainerBase menu = OccStockBadges.openMenu();
        if (mc.player == null || menu == null) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        EmiStack stack = OccStockBadges.singleStack(hovered.getStack());
        if (stack == null || !(stack.getKey() instanceof Item)) {
            return false;
        }
        ItemStack wanted = stack.getItemStack();
        if (wanted.isEmpty()) {
            return false;
        }
        // 作業台のレシピで作った 1 回分を持ち物へ移している途中は、次の操作を断る。出来上がりの待ちは捨てる
        if (Features.guard(EmiOccFeatures.GRID_CRAFT, OccGridCraft::refuseWhileMoving, false)) {
            return true;
        }
        Features.guard(EmiOccFeatures.GRID_CRAFT, OccGridCraft::cancelPending);
        ItemStack stored = find(OccStockBadges.stacks(menu), wanted);
        if (stored == null) {
            // 端末に無いが、作業台のレシピで材料がそろうなら、端末の作業台の格子に並べる(OccGridCraft)
            if (Features.guard(EmiOccFeatures.GRID_CRAFT, () -> OccGridCraft.tryStart(menu, hovered.getStack()), false)) {
                return true;
            }
            mc.player.displayClientMessage(
                    Component.translatable("gomacraft_utility.occ_quick_take.not_stored", stack.getName()), true);
            return true;
        }
        // 端末の一覧の品を Shift + 左クリックしたのと同じ通信(端末の画面の mouseClicked と同じ形)
        Networking.sendToServer(new MessageTakeItem(stored, 0, true, false));
        return true;
    }

    /** 端末の写しの中の、その品(品と付加のデータで比べる)。無ければ null。 */
    private static ItemStack find(List<ItemStack> items, ItemStack wanted) {
        if (items == null) {
            return null;
        }
        for (ItemStack stored : items) {
            if (stored != null && !stored.isEmpty() && ItemStack.isSameItemSameComponents(stored, wanted)) {
                return stored;
            }
        }
        return null;
    }
}
