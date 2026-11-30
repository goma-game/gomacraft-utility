package gomacraft.utility.emiars.client;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalMenu;
import com.hollingsworth.arsnouveau.client.container.StoredItemStack;
import com.hollingsworth.arsnouveau.client.emi.EmiLecternRecipeHandler;
import com.hollingsworth.arsnouveau.common.network.ClientTransferHandlerPacket;
import com.hollingsworth.arsnouveau.common.network.Networking;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiars.ArsGridCraftSettings;
import gomacraft.utility.emiars.EmiArsFeatures;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.gridcraft.client.GridPool;
import gomacraft.utility.gridcraft.client.ResultClickCraft;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 書見台に無い品を、Ars Nouveau の保管の書見台の作業台の格子に、作業台のレシピの材料で並べる(#108。{@link ArsQuickTake}
 * の続き)。AE2・Integrated Terminals・Refined Storage の側と同じ動きで、設定 {@link ArsGridCraftSettings#GRID_ACTION} が
 * 「並べて作る」なら、作って持ち物へ入れるところまでする(既定は並べるだけ)。
 *
 * <ol>
 *   <li>材料の判定は {@link GridPool}。サーバ({@code CraftingLecternTile#transferToGrid}。Ars Nouveau 5.13.5 の jar で
 *       確かめた)は、格子を書見台へ空けてから、枠ごとに、まず候補を順に手持ち(全部の枠。品が同じなら成分は見ない ——
 *       {@code isSameItem})から探し、無ければ書見台(選んでいるタブ。品と成分が同じもの)から 1 個取る。だから元を
 *       手持ち → 書見台(格子の中身を含む)の順に並べ、元ごとに見る順({@link GridPool.Order#SOURCE_FIRST})で数える。
 *       書見台の写しは、検索で絞る前の表({@code CraftingTerminalMenu#itemMap})から引く。</li>
 *   <li>運びは Ars Nouveau 自身のレシピ移しの通信({@code ClientTransferHandlerPacket}。EMI の「+」の
 *       {@code EmiLecternRecipeHandler#craft} が送るものと同じ形: 枠の順に、候補の品の一覧)。「+」の側は候補を、検索で絞った
 *       一覧({@code itemList})と画面の欄に在るものだけに絞るが、ここでは絞らずに送る(検索の文字で並べられる品が変わらない
 *       ように。在るかはサーバが確かめる)。詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能
 *       {@code emi_ars_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る(Shift + クリックは書見台が
 *       1 スタックまで作る —— {@code CraftingLecternTile#craftShift})。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(AE2・Integrated Terminals の側と同じ扱い。知らせを出して止まる)。
 */
public final class ArsGridCraft {
    private static final ResultClickCraft CRAFT = new ResultClickCraft();
    /** 作業台の欄と出来上がりの欄を引くためだけに使う(Ars Nouveau の EMI の統合の部品。状態を持たない)。 */
    private static final EmiLecternRecipeHandler<CraftingTerminalMenu> SLOTS = new EmiLecternRecipeHandler<>();

    private ArsGridCraft() {
    }

    public static void init() {
        Settings.client().register(ArsGridCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiArsFeatures.GRID_CRAFT, CRAFT::tick));
        Features.registry().onActiveChange(EmiArsFeatures.GRID_CRAFT, active -> CRAFT.reset());
    }

    /** 作った 1 回分を持ち物へ移している途中なら、知らせて true({@link ArsQuickTake} の操作の頭から呼ぶ)。 */
    static boolean refuseWhileMoving() {
        return CRAFT.refuseWhileMoving();
    }

    /** 詰めと出来上がりの待ちを捨てる({@link ArsQuickTake} が別の操作を始めるとき)。 */
    static void cancelPending() {
        CRAFT.cancelPending();
    }

    /** 作業台のレシピで並べられれば、枠を詰めて(または断って)true。並べられなければ何もせず false。 */
    static boolean tryStart(CraftingTerminalMenu menu, EmiIngredient hovered) {
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, ArsGridCraft::usable);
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

    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && GridCraftSupport.isCraftingRecipe(recipe)
                && recipe.getInputs().size() <= 9;
    }

    private static GridPool pool(CraftingTerminalMenu menu) {
        GridPool.Source player = new GridPool.Source(ItemStack::isSameItem)
                .addAll(Minecraft.getInstance().player.getInventory());
        GridPool.Source lectern = new GridPool.Source(ItemStack::isSameItemSameComponents);
        if (menu.itemMap != null) {
            for (StoredItemStack stored : menu.itemMap.values()) {
                if (stored != null && stored.getStack() != null) {
                    lectern.add(stored.getStack(), stored.getQuantity());
                }
            }
        }
        // 格子の中身は、サーバが先に書見台へ空けるので、書見台の側に数える
        for (Slot slot : SLOTS.getCraftingSlots(menu)) {
            lectern.add(slot.getItem(), slot.getItem().getCount());
        }
        return new GridPool(GridPool.Order.SOURCE_FIRST, List.of(player, lectern));
    }

    private static boolean fill(CraftingTerminalMenu menu, EmiRecipe recipe, ItemStack output) {
        boolean craft = ArsGridCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(ArsGridCraftSettings.GRID_ACTION));
        Slot result = SLOTS.getOutputSlot(menu);
        if (craft && (result == null || CRAFT.refuse(menu, output))) {
            return true;
        }
        List<List<ItemStack>> slots = new ArrayList<>(9);
        for (EmiIngredient ingredient : recipe.getInputs()) {
            List<ItemStack> alternatives = new ArrayList<>();
            for (EmiStack stack : ingredient.getEmiStacks()) {
                ItemStack item = stack.getItemStack();
                if (!item.isEmpty()) {
                    alternatives.add(item.copyWithCount(1));
                }
            }
            slots.add(alternatives);
        }
        Networking.sendToServer(new ClientTransferHandlerPacket(slots));
        Features.guard(EmiArsFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        CRAFT.reset();
        if (craft) {
            CRAFT.start(menu, result, output);
        }
        return true;
    }
}
