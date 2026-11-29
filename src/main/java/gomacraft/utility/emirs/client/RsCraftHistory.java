package gomacraft.utility.emirs.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.refinedmods.refinedstorage.common.grid.AbstractCraftingGridContainerMenu;
import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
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
 * Refined Storage の作業台の格子の出力の欄をクリックしたときに、そのレシピを EMI のクラフト履歴に足す(#89)。AE2 の側
 * ({@code emiae.client.CraftHistory})と同じ形。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄の {@code checkTakeAchievements} から(EMI の {@code CraftingResultSlotMixin})。
 * Refined Storage の出力の欄({@code CraftingGridResultSlot})は {@code ResultSlot} の子だが、取り出し({@code onTake})を
 * 自分で書き直していて {@code checkTakeAchievements} を呼ばない(Refined Storage 2.0.9 の jar で確かめた)ので、EMI は足さない。
 * ここでは画面のクリック({@code AbstractContainerScreen#slotClicked}。Refined Storage の画面は書き直していない)の時点で、
 * 1 回のクリックで 1 回足す。取り出せないと分かる形(手持ちへ取るのに、手持ちが別の品か一杯)だけは足さない。
 *
 * <p>レシピは格子の 9 つの欄から、レシピの一覧で引く。同じ格子のまま何度もクリックするときは、前に引けた ID を使い回す。
 */
public final class RsCraftHistory {
    private static AbstractContainerMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private RsCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiRsFeatures.CRAFT_HISTORY, RsCraftHistory::reset));
        Features.registry().onActiveChange(EmiRsFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /** {@code AbstractContainerScreen#slotClicked} の頭から呼ばれる(mixin)。 */
    public static void onSlotClicked(AbstractContainerMenu menu, Slot slot, ClickType clickType) {
        if (!(menu instanceof AbstractCraftingGridContainerMenu grid) || !(slot instanceof ResultSlot)) {
            return;
        }
        // 出力の欄から取り出す操作だけ(拾う・Shift で持ち物へ・捨てる・持ち物の欄と入れ替える)
        if (clickType != ClickType.PICKUP && clickType != ClickType.QUICK_MOVE && clickType != ClickType.THROW
                && clickType != ClickType.SWAP) {
            return;
        }
        ItemStack output = slot.getItem();
        if (output.isEmpty() || !grid.isActive()) {
            return;
        }
        if (clickType == ClickType.PICKUP && !acceptsIntoCarried(menu.getCarried(), output)) {
            return;
        }
        EmiRecipe recipe = recipeOf(grid);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    /** 手持ちへ取るとき、手持ちに入りきるか(入りきらなければバニラの出力の欄は取らない)。 */
    private static boolean acceptsIntoCarried(ItemStack carried, ItemStack output) {
        if (carried.isEmpty() || Screen.hasShiftDown()
                || InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), InputConstants.KEY_SPACE)) {
            return true;
        }
        return ItemStack.isSameItemSameComponents(carried, output)
                && carried.getCount() + output.getCount() <= carried.getMaxStackSize();
    }

    private static EmiRecipe recipeOf(AbstractCraftingGridContainerMenu grid) {
        ResourceLocation id = recipeId(grid);
        return id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
    }

    private static ResourceLocation recipeId(AbstractCraftingGridContainerMenu grid) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        List<Slot> matrix = grid.getCraftingMatrixSlots();
        if (matrix.size() != 9) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (Slot s : matrix) {
            items.add(s.getItem().copy());
        }
        CraftingInput input = CraftingInput.of(3, 3, items);
        if (grid == lastMenu && input.equals(lastInput)) {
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
        lastMenu = grid;
        lastInput = input;
        lastId = id;
        return id;
    }
}
