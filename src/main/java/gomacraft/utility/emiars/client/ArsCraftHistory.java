package gomacraft.utility.emiars.client;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalMenu;
import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiars.EmiArsFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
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
 * Ars Nouveau の保管の書見台の作業台で、出力の欄を Shift + クリックして作ったときに、そのレシピを EMI のクラフト履歴に足す
 * (#97)。Refined Storage の側({@code emirs.client.RsCraftHistory})と同じ形。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄の {@code checkTakeAchievements} から。書見台の出力の欄はバニラの
 * {@code ResultSlot} の子で、普通のクリック(拾う・捨てる・持ち物の欄と入れ替える)では画面の側でもそれが呼ばれ、EMI が足す。
 * ところが Shift + クリックは、書見台の {@code quickMoveStack} がサーバの側でだけ作り({@code craftShift})、
 * 画面の側では何もしない(Ars Nouveau 5.13.5 の jar で確かめた)ので、EMI は足さない。ここでは
 * その Shift + クリックだけを、画面のクリックの時点で 1 回足す(ほかのクリックは EMI に任せ、2 回足さない)。
 *
 * <p>レシピは作業台の 9 つの欄から、レシピの一覧で引く。同じ格子のまま何度もクリックするときは、前に引けた ID を使い回す。
 */
public final class ArsCraftHistory {
    private static AbstractContainerMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private ArsCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiArsFeatures.CRAFT_HISTORY, ArsCraftHistory::reset));
        Features.registry().onActiveChange(EmiArsFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /** {@code AbstractContainerScreen#slotClicked} の頭から呼ばれる(mixin)。 */
    public static void onSlotClicked(AbstractContainerMenu menu, Slot slot, ClickType clickType) {
        if (!(menu instanceof CraftingTerminalMenu terminal) || !(slot instanceof ResultSlot)
                || clickType != ClickType.QUICK_MOVE || !slot.isActive() || slot.getItem().isEmpty()) {
            return;
        }
        ResourceLocation id = recipeId(terminal);
        EmiRecipe recipe = id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    private static ResourceLocation recipeId(CraftingTerminalMenu menu) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (Slot s : menu.slots) {
            if (s instanceof CraftingTerminalMenu.SlotCrafting) {
                items.add(s.getItem().copy());
            }
        }
        if (items.size() != 9) {
            return null;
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
