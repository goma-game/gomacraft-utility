package gomacraft.utility.emiqio.client;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import java.util.ArrayList;
import java.util.List;
import mekanism.common.content.qio.IQIOCraftingWindowHolder;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.inventory.container.slot.VirtualCraftingOutputSlot;
import mekanism.common.inventory.container.slot.VirtualInventoryContainerSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Mekanism の QIO の画面の作業台の窓で、出力の欄から取って作ったときに、そのレシピを EMI のクラフト履歴に足す(#121)。Ars
 * Nouveau の側({@code emiars.client.ArsCraftHistory})と同じ形。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄({@code ResultSlot})の {@code checkTakeAchievements} から。QIO の出力の欄
 * ({@code VirtualCraftingOutputSlot})は {@code ResultSlot} の子ではないので、EMI はどのクリックでも足さない(Mekanism 10.7.19
 * の jar で確かめた)。だからここでは、出力の欄から品を取るクリック(拾う・Shift + クリック・数字のキー・捨てる)のときに 1 回足す。
 *
 * <p>足さない形: 出力の欄が空・取れないとき(画面の側の出力の欄は、作れるときだけ品を見せ、取れるかもそれで決まる)、持っている
 * 品と重ねられないとき(出力の欄は一部だけを取らない)、数字のキーの先の欄が埋まっているとき(出力の欄へは置けないので入れ替わら
 * ない)、Shift + クリックで持ち物に入る所が 1 つも無いとき。レシピは同じ窓の 9 つの入力の欄から、レシピの一覧で引く。同じ
 * 格子のまま何度もクリックするときは、前に引けた ID を使い回す。
 *
 * <p>サーバがそのレシピを見せないとき({@code QIOCraftingWindow#canViewRecipe} が偽)は、Mekanism がその答えを出力の欄の
 * {@code canCraft} として画面の側へ送るので、出力の欄が空・取れない扱いになり、足さない(Mekanism 10.7.19 の jar で確かめた)。
 *
 * <p>既知の差: 作るかの最後の判定はサーバがするので、画面の側で分からない分は、作れなくても足す(通信の行き違いで出力の欄・
 * 持ち物の写しが古いとき)。
 */
public final class QioCraftHistory {
    private static AbstractContainerMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private QioCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiQioFeatures.CRAFT_HISTORY, QioCraftHistory::reset));
        Features.registry().onActiveChange(EmiQioFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /** {@code AbstractContainerScreen#slotClicked} の頭から呼ばれる(mixin)。 */
    public static void onSlotClicked(AbstractContainerMenu menu, Slot slot, int mouseButton, ClickType clickType) {
        if (!(menu instanceof QIOItemViewerContainer qio) || !(slot instanceof VirtualCraftingOutputSlot)) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        ItemStack output = slot.getItem();
        if (output.isEmpty() || !slot.mayPickup(player) || !takes(player, menu.getCarried(), output, mouseButton, clickType)) {
            return;
        }
        int window = windowOf(qio, slot);
        if (window < 0) {
            return;
        }
        ResourceLocation id = recipeId(qio, window);
        EmiRecipe recipe = id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    /** そのクリックで出力の欄から品を取るか(バニラの {@code AbstractContainerMenu#doClick} の分け方)。 */
    static boolean takes(Player player, ItemStack carried, ItemStack output, int mouseButton, ClickType clickType) {
        return switch (clickType) {
            case PICKUP -> carried.isEmpty() || (ItemStack.isSameItemSameComponents(carried, output)
                    && carried.getCount() + output.getCount() <= carried.getMaxStackSize());
            // Shift + クリックは持ち物(ホットバーと主の欄)へ入れる。入る所が 1 つも無ければ作らない
            case QUICK_MOVE -> player.getInventory().getFreeSlot() >= 0
                    || player.getInventory().getSlotWithRemainingSpace(output) >= 0;
            case THROW -> carried.isEmpty();
            case SWAP -> {
                // 数字のキー(0〜8)と持ち替えの手(40)。先の欄が空のときだけ取る
                ItemStack target = mouseButton >= 0 && mouseButton < player.getInventory().getContainerSize()
                        ? player.getInventory().getItem(mouseButton) : null;
                yield target != null && target.isEmpty();
            }
            default -> false;
        };
    }

    /** その出力の欄の窓の番号(見つからなければ -1)。窓の欄は、窓ごとに入力の 0〜8 と出力の 9。 */
    private static int windowOf(QIOItemViewerContainer menu, Slot slot) {
        for (byte w = 0; w < IQIOCraftingWindowHolder.MAX_CRAFTING_WINDOWS; w++) {
            if (menu.getCraftingWindowSlot(w, 9) == slot) {
                return w;
            }
        }
        return -1;
    }

    private static ResourceLocation recipeId(QIOItemViewerContainer menu, int window) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            VirtualInventoryContainerSlot input = menu.getCraftingWindowSlot((byte) window, i);
            if (input == null) {
                return null;
            }
            items.add(input.getItem().copy());
        }
        CraftingInput input = CraftingInput.of(3, 3, items);
        if (menu == lastMenu && input.equals(lastInput)) {
            return lastId;
        }
        RecipeHolder<CraftingRecipe> holder =
                level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
        if (holder == null) {
            return null;
        }
        // EMI の CraftingResultSlotMixin と同じく、EMI がそのレシピに付けた ID で引く(引けなければ覚えない)
        ResourceLocation id = EmiPort.getId(holder.value());
        if (id == null || EmiApi.getRecipeManager().getRecipe(id) == null) {
            return null;
        }
        lastMenu = menu;
        lastInput = input;
        lastId = id;
        return id;
    }
}
