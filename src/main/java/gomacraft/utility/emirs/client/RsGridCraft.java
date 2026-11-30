package gomacraft.utility.emirs.client;

import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.api.resource.list.MutableResourceList;
import com.refinedmods.refinedstorage.common.grid.AbstractCraftingGridContainerMenu;
import com.refinedmods.refinedstorage.common.support.packet.c2s.C2SPackets;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.emirs.RsQuickCraftSettings;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.gridcraft.client.GridPool;
import gomacraft.utility.gridcraft.client.ResultClickCraft;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 在庫も自動クラフトも無い品を、Refined Storage の作業台の格子(Crafting Grid)の 3×3 の格子に、作業台のレシピの材料で並べる
 * (#108。{@link RsQuickCraft} の続き)。AE2・Integrated Terminals の側と同じ動きで、設定
 * {@link RsQuickCraftSettings#GRID_ACTION} が「並べて作る」なら、作って持ち物へ入れるところまでする(既定は並べるだけ)。
 *
 * <ol>
 *   <li>材料の判定は {@link GridPool}。元は Refined Storage 自身がレシピ移しの判定に出す一覧
 *       ({@code AbstractCraftingGridContainerMenu#getAvailableListForRecipeTransfer}: 格子の写し・格子・手持ちを数込みで
 *       足したもの)。サーバ({@code RecipeMatrixContainer#transferRecipe}。Refined Storage 2.0 の jar で確かめた)は、格子を
 *       保管へ空けてから、枠ごとに候補を在る数の多い順に並べ、候補ごとに保管・次に手持ち(品と成分が同じもの)から 1 個取る
 *       ので、候補ごとに見る順({@link GridPool.Order#ALTERNATIVE_FIRST})で数える。</li>
 *   <li>運びは Refined Storage 自身のレシピ移しの通信({@code C2SPackets#sendCraftingGridRecipeTransfer}。枠の順に、候補の
 *       品の一覧)。詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能 {@code emi_rs_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る(Shift + クリックは Refined
 *       Storage が 1 スタックまで作る —— {@code CraftingGridResultSlot#onQuickCraft})。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(AE2・Integrated Terminals の側と同じ扱い。知らせを出して止まる)。
 */
public final class RsGridCraft {
    private static final ResultClickCraft CRAFT = new ResultClickCraft();

    private RsGridCraft() {
    }

    public static void init() {
        Settings.client().register(RsQuickCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiRsFeatures.GRID_CRAFT, CRAFT::tick));
        Features.registry().onActiveChange(EmiRsFeatures.GRID_CRAFT, active -> CRAFT.reset());
    }

    /** 作った 1 回分を持ち物へ移している途中なら、知らせて true({@link RsQuickCraft} の操作の頭から呼ぶ)。 */
    static boolean refuseWhileMoving() {
        return CRAFT.refuseWhileMoving();
    }

    /** 詰めと出来上がりの待ちを捨てる({@link RsQuickCraft} が別の操作を始めるとき)。 */
    static void cancelPending() {
        CRAFT.cancelPending();
    }

    /**
     * 作業台のレシピで並べられれば、枠を詰めて(または作れないと分かって断って)true。並べられなければ何もせず false。
     */
    static boolean tryStart(AbstractCraftingGridContainerMenu menu, EmiIngredient hovered) {
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, RsGridCraft::usable);
        if (candidates.isEmpty()) {
            return false;
        }
        GridPool pool = pool(menu);
        for (EmiRecipe recipe : candidates) {
            if (!pool.covers(recipe)) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(output);
                return true;
            }
            return fill(menu, recipe, output);
        }
        return false;
    }

    /** 枠の順に材料を置く作業台のレシピ(EMI の作業台のレシピは、形のあるものを 3×3 に詰めて持つ)。 */
    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && GridCraftSupport.isCraftingRecipe(recipe)
                && recipe.getInputs().size() <= 9;
    }

    private static GridPool pool(AbstractCraftingGridContainerMenu menu) {
        // 品と成分が同じもので取る(保管の取り出しは鍵で、手持ちは isSameItemSameComponents で比べる)
        GridPool.Source source = new GridPool.Source(ItemStack::isSameItemSameComponents);
        MutableResourceList available = menu.getAvailableListForRecipeTransfer();
        for (ResourceKey key : available.getAll()) {
            if (key instanceof ItemResource item) {
                source.add(item.toItemStack(), available.get(key));
            }
        }
        return new GridPool(GridPool.Order.ALTERNATIVE_FIRST, List.of(source));
    }

    private static boolean fill(AbstractCraftingGridContainerMenu menu, EmiRecipe recipe, ItemStack output) {
        boolean craft = RsQuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(RsQuickCraftSettings.GRID_ACTION));
        Slot result = resultSlot(menu);
        if (craft && (result == null || CRAFT.refuse(menu, output))) {
            return true;
        }
        List<List<ItemResource>> slots = new ArrayList<>(9);
        for (EmiIngredient ingredient : recipe.getInputs()) {
            List<ItemResource> alternatives = new ArrayList<>();
            for (EmiStack stack : ingredient.getEmiStacks()) {
                ItemStack item = stack.getItemStack();
                if (!item.isEmpty()) {
                    alternatives.add(ItemResource.ofItemStack(item));
                }
            }
            slots.add(alternatives);
        }
        C2SPackets.sendCraftingGridRecipeTransfer(slots);
        Features.guard(EmiRsFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        CRAFT.reset();
        if (craft) {
            CRAFT.start(menu, result, output);
        }
        return true;
    }

    /** 作業台の出来上がりの欄(Refined Storage の {@code CraftingGridResultSlot} は {@code ResultSlot} の子)。 */
    private static Slot resultSlot(AbstractCraftingGridContainerMenu menu) {
        for (Slot slot : menu.slots) {
            if (slot instanceof ResultSlot) {
                return slot;
            }
        }
        return null;
    }
}
