package gomacraft.utility.emiocc.client;

import com.klikli_dev.occultism.common.container.storage.StorageControllerContainerBase;
import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiocc.EmiOccFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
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
 * Occultism の倉庫の端末の作業台で、出力の欄から取って作ったときに、そのレシピを EMI のクラフト履歴に足す(#124)。
 * Mekanism の QIO の側({@code emiqio.client.QioCraftHistory})と同じ形。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄の {@code checkTakeAchievements} から。端末の出力の欄
 * ({@code StorageControllerSlot})はバニラの {@code ResultSlot} の子だが、{@code onTake} を書き直し、画面の側では親を呼ばずに
 * 返る。Shift + クリックも、端末の {@code quickMoveStack} がサーバの側でだけ作る({@code craftShift})。だから画面の側では
 * どのクリックでも EMI は足さない(1.227.0 の jar で確かめた)。ここでは、出力の欄から品を取るクリック(拾う・Shift +
 * クリック・数字のキー・捨てる)のときに 1 回足す(足さない形は {@link #takes})。
 *
 * <p>レシピは作業台の 9 つの欄から、レシピの一覧で引く。同じ格子のまま何度もクリックするときは、前に引けた ID を使い回す。
 */
public final class OccCraftHistory {
    private static AbstractContainerMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private OccCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiOccFeatures.CRAFT_HISTORY, OccCraftHistory::reset));
        Features.registry().onActiveChange(EmiOccFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /** {@code AbstractContainerScreen#slotClicked} の頭から呼ばれる(mixin)。 */
    public static void onSlotClicked(AbstractContainerMenu menu, Slot slot, int mouseButton, ClickType clickType) {
        if (!(menu instanceof StorageControllerContainerBase terminal) || !(slot instanceof ResultSlot)
                || !slot.isActive() || slot.getItem().isEmpty()) {
            return;
        }
        Player player = Minecraft.getInstance().player;
        if (player == null || !slot.mayPickup(player) || !takes(player, menu.getCarried(), slot.getItem(), mouseButton,
                clickType)) {
            return;
        }
        ResourceLocation id = recipeId(terminal);
        EmiRecipe recipe = id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    /**
     * そのクリックで出力の欄から品を取るか(バニラの {@code AbstractContainerMenu#doClick} の分け方。QIO の側の
     * {@code emiqio.client.QioCraftHistory#takes} と同じ)。
     */
    static boolean takes(Player player, ItemStack carried, ItemStack output, int mouseButton, ClickType clickType) {
        return switch (clickType) {
            case PICKUP -> carried.isEmpty() || (ItemStack.isSameItemSameComponents(carried, output)
                    && carried.getCount() + output.getCount() <= carried.getMaxStackSize());
            // Shift + クリックは持ち物の主の欄へ入れる(craftShift。入る所が 1 つも無ければ作らない)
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

    private static ResourceLocation recipeId(StorageControllerContainerBase menu) {
        Level level = Minecraft.getInstance().level;
        CraftingContainer matrix = menu.getCraftMatrix();
        if (level == null || matrix == null || matrix.getContainerSize() != 9) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            items.add(matrix.getItem(i).copy());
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
