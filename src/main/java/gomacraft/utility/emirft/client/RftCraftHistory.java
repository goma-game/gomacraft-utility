package gomacraft.utility.emirft.client;

import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emirft.EmiRftFeatures;
import java.util.ArrayList;
import java.util.List;
import mcjty.rftoolsstorage.craftinggrid.CraftingGridInventory;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerContainer;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * RFTools Storage のスキャナーの作業台で「作る」ボタン(1・4・8・*)を押したときに、そのレシピを EMI のクラフト履歴に足す
 * (#132)。ほかの端末の側({@code emiocc.client.OccCraftHistory})と同じ引き方。
 *
 * <p>スキャナーの作業台には出来上がりの欄が無い(見本の格子で、「作る」ボタンがサーバへ命令を送り、サーバが倉庫から材料を
 * 集めて作る —— {@code GuiCraftingGrid#craft}。RFTools Storage 1.21-6.0.5 の jar で確かめた)ので、EMI は履歴に足さない。
 * ここでは、その送る口の頭で 1 回足す(材料が足りずに作られなかったときも足す —— 押した操作を記す)。
 *
 * <p>レシピは見本の格子の材料の 9 枠(格子の枠 1〜9)から、レシピの一覧で引く。同じ格子のまま何度も押すときは、前に引けた
 * ID を使い回す。
 */
public final class RftCraftHistory {
    /** スキャナーの画面の、作業台の見本の格子の入れ物の名前({@code StorageScannerContainer#CONTAINER_GRID})。 */
    private static final String GRID = StorageScannerContainer.CONTAINER_GRID;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private RftCraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiRftFeatures.CRAFT_HISTORY, RftCraftHistory::reset));
        Features.registry().onActiveChange(EmiRftFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastInput = null;
        lastId = null;
    }

    /** {@code GuiCraftingGrid#craft} の頭から呼ばれる(mixin)。スキャナーの画面のときだけ足す。 */
    public static void onCraft() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof StorageScannerContainer menu)) {
            return;
        }
        IItemHandler grid = menu.getInventory(GRID);
        ResourceLocation id = grid == null ? null : recipeId(grid);
        EmiRecipe recipe = id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
        if (recipe != null) {
            EmiSidebars.craft(recipe);
        }
    }

    private static ResourceLocation recipeId(IItemHandler grid) {
        Level level = Minecraft.getInstance().level;
        int first = CraftingGridInventory.SLOT_GHOSTINPUT;
        if (level == null || grid.getSlots() < first + 9) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        boolean any = false;
        for (int i = 0; i < 9; i++) {
            ItemStack item = grid.getStackInSlot(first + i).copy();
            any |= !item.isEmpty();
            items.add(item);
        }
        if (!any) {
            return null;
        }
        CraftingInput input = CraftingInput.of(3, 3, items);
        if (input.equals(lastInput)) {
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
        lastInput = input;
        lastId = id;
        return id;
    }
}
