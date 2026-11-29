package gomacraft.utility.emiit.client;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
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
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentItemStackCraftingCommon;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentItemStackCraftingClient;

/**
 * Integrated Terminals の作業台つきのタブの出力の欄を Shift + クリックしたときに、そのレシピを EMI のクラフト履歴に足す
 * (#94)。AE2・Refined Storage の側({@code emiae.client.CraftHistory}・{@code emirs.client.RsCraftHistory})と同じ形。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄の {@code checkTakeAchievements} から(EMI の {@code CraftingResultSlotMixin})。
 * Integrated Terminals の出力の欄({@code SlotCraftingAutoRefill})は {@code ResultSlot} の子で、画面の側では元の
 * {@code onTake} を呼ぶので、ふつうのクリックは EMI が自分で足す。足さないのは Shift + クリックだけ: 端末はこれを自分の通信
 * ({@code TerminalStorageIngredientItemStackCraftingGridShiftClickOutput})でサーバへ送り、画面の側の出力の欄を通さない
 * (Integrated Terminals 1.11.1 の jar で確かめた)。だからここでは、そのクリックのときだけ 1 回足す。
 *
 * <p>足さない形: 出力の欄が空のとき(何も取らない)と、品を持ったままのとき。品を持ったままの Shift + クリックは、端末の画面が
 * バニラの出力の欄の操作にも回し(EMI が足しうる)、ボタンを離したときにこのタブへも渡す(1.11.1 の jar の
 * {@code ContainerScreenTerminalStorage} で確かめた)ので、二重に足さないよう足さない。品を持っていない Shift + クリックは、
 * 押したときに 1 回だけこのタブへ渡る(離したときには渡らない)。レシピは格子の 9 つの欄(出力の欄の次の 9 つ)から、
 * レシピの一覧で引く。
 */
public final class ItCraftHistory {
    private static AbstractContainerMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private ItCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiItFeatures.CRAFT_HISTORY, ItCraftHistory::reset));
        Features.registry().onActiveChange(EmiItFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /** 作業台つきのタブの {@code handleClick} の頭から呼ばれる(mixin)。見るだけで、クリックの処理は変えない。 */
    public static void onHandleClick(TerminalStorageTabIngredientComponentItemStackCraftingClient tab,
            AbstractContainerMenu menu, int hoveredContainerSlot) {
        if (!Screen.hasShiftDown()) {
            return;
        }
        int resultIndex = TerminalStorageTabIngredientComponentItemStackCraftingCommon.getCraftingResultSlotIndex(menu,
                tab.getName());
        if (hoveredContainerSlot != resultIndex || resultIndex < 0 || resultIndex + 9 >= menu.slots.size()) {
            return;
        }
        Slot result = menu.getSlot(resultIndex);
        if (!(result instanceof ResultSlot) || result.getItem().isEmpty() || !menu.getCarried().isEmpty()) {
            return;
        }
        EmiRecipe recipe = recipeOf(menu, resultIndex);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    private static EmiRecipe recipeOf(AbstractContainerMenu menu, int resultIndex) {
        ResourceLocation id = recipeId(menu, resultIndex);
        return id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
    }

    private static ResourceLocation recipeId(AbstractContainerMenu menu, int resultIndex) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (int i = 1; i <= 9; i++) {
            items.add(menu.getSlot(resultIndex + i).getItem().copy());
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
