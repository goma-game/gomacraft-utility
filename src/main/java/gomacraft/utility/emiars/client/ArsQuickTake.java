package gomacraft.utility.emiars.client;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalMenu;
import com.hollingsworth.arsnouveau.client.container.StoredItemStack;
import com.hollingsworth.arsnouveau.common.network.ClientSlotClick;
import com.hollingsworth.arsnouveau.common.network.Networking;
import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.EmiStackInteraction;
import dev.emi.emi.runtime.EmiFavorite;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.client.QuickCraftKeys;
import gomacraft.utility.emiars.EmiArsFeatures;
import gomacraft.utility.search.client.SearchHistoryOverlay;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;

/**
 * EMI の一覧の品を、Ars Nouveau の保管の書見台を開いたまま、1 回の操作で書見台から持ち物へ取り出す(#97)。操作のキーは
 * AE2・Refined Storage の側と共有する({@link QuickCraftKeys}。既定は Alt + 左クリック)。どちらが動くかは開いている画面で
 * 決まる(書見台なら、ここ)。
 *
 * <p>取り出しは、書見台の中の品を Shift + クリックしたのと同じ(Ars Nouveau 自身の通信 {@code ClientSlotClick} の
 * {@code SHIFT_PULL}。1 スタックを持ち物へ、入らない分は書見台へ戻す)。サーバの側の確かめ(書見台を開いているか・届くか)は
 * Ars Nouveau がする。書見台の選んでいるタブに無い品は、その旨を知らせて止める(EMI には渡さない。Refined Storage の側と
 * 同じ)。書見台には自動クラフトが無いので、数を決めて作る操作(中クリック)は扱わず、EMI に渡す。
 * 書見台に無い品で、作業台のレシピの材料がそろうなら、書見台の作業台の格子へ並べる({@link ArsGridCraft}。#108。EMI の
 * レシピの「+」は、Ars Nouveau の EMI の統合のまま使える)。
 */
public final class ArsQuickTake {
    private ArsQuickTake() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class,
                event -> Features.guard(EmiArsFeatures.QUICK_TAKE, () -> QuickCraftKeys.register(event)));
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
        if (mc.player == null || !(mc.player.containerMenu instanceof CraftingTerminalMenu menu)) {
            return false;
        }
        if (hovered == null || hovered.isEmpty()) {
            return false;
        }
        EmiStack stack = singleStack(hovered.getStack());
        if (stack == null || !(stack.getKey() instanceof Item)) {
            return false;
        }
        ItemStack wanted = stack.getItemStack();
        if (wanted.isEmpty()) {
            return false;
        }
        // 作業台のレシピで作った 1 回分を持ち物へ移している途中は、次の操作を断る。出来上がりの待ちは捨てる
        if (Features.guard(EmiArsFeatures.GRID_CRAFT, ArsGridCraft::refuseWhileMoving, false)) {
            return true;
        }
        Features.guard(EmiArsFeatures.GRID_CRAFT, ArsGridCraft::cancelPending);
        StoredItemStack stored = find(menu.itemList, wanted);
        if (stored == null) {
            // 書見台に無いが、作業台のレシピで材料がそろうなら、書見台の作業台の格子に並べる(ArsGridCraft。#108)
            if (Features.guard(EmiArsFeatures.GRID_CRAFT, () -> ArsGridCraft.tryStart(menu, hovered.getStack()), false)) {
                return true;
            }
            mc.player.displayClientMessage(
                    Component.translatable("gomacraft_utility.ars_quick_take.not_stored", stack.getName()), true);
            return true;
        }
        // 書見台の中の品を Shift + クリックしたのと同じ通信(書見台の画面の storageSlotClick と同じ形)
        Networking.sendToServer(new ClientSlotClick(false, Optional.of(stored), CraftingTerminalMenu.SlotAction.SHIFT_PULL));
        return true;
    }

    /** 書見台の写しの中の、その品(品と付加のデータで比べる。書見台の比べ方と同じ)。無ければ null。 */
    private static StoredItemStack find(List<StoredItemStack> items, ItemStack wanted) {
        if (items == null) {
            return null;
        }
        for (StoredItemStack stored : items) {
            if (stored != null && stored.getQuantity() > 0 && stored.getStack() != null
                    && ItemStack.isSameItemSameComponents(stored.getStack(), wanted)) {
                return stored;
            }
        }
        return null;
    }

    /** 一覧の 1 枠の品(1 つだけの枠。タグなど複数の品の枠は null)。 */
    private static EmiStack singleStack(EmiIngredient ingredient) {
        if (ingredient instanceof EmiFavorite favorite) {
            ingredient = favorite.getStack();
        }
        if (ingredient == null) {
            return null;
        }
        List<EmiStack> stacks = ingredient.getEmiStacks();
        return stacks.size() == 1 ? stacks.get(0) : null;
    }
}
