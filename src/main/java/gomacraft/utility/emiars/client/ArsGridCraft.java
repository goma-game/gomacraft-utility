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
import gomacraft.utility.gridcraft.GridPlan;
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
 *   <li>材料の判定と枠ごとの品の選びは {@link GridPool}。サーバ({@code CraftingLecternTile#transferToGrid}。Ars Nouveau
 *       5.13.5 の jar で確かめた)は、格子を書見台へ空けてから、枠ごとに、まず候補を送った順に手持ち(41 枠。品が同じなら
 *       成分は見ない —— {@code isSameItem})から探し、無ければ候補を書見台の数の多い順に並べ替えて、書見台(選んでいる
 *       タブ。品と成分が同じもの)から 1 個取る。だから元を手持ち → 書見台(格子の中身を含む)の順に並べ、元ごとに見る
 *       ({@link GridPlan.Order#SOURCE_FIRST})。書見台の段の並べ替えで数えた割り当てとずれないように、枠ごとに選んだ 1 品
 *       だけを送る。書見台の写しは、画面の側の表({@code CraftingTerminalMenu#itemMap}。選んでいるタブの全部)から引く。</li>
 *   <li>運びは Ars Nouveau 自身のレシピ移しの通信({@code ClientTransferHandlerPacket}。EMI の「+」の
 *       {@code EmiLecternRecipeHandler#craft} が送るものと同じ形: 枠の順に、品の一覧)。「+」の側は、枠の候補を書見台の
 *       写しの一覧({@code itemList})と画面の欄に在るものに絞って全部送るが、ここでは選んだ 1 品だけを送る。詰めた時点で、
 *       そのレシピを EMI のクラフト履歴に足す(機能 {@code emi_ars_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る(Shift + クリックは書見台が
 *       1 スタックまで作る —— {@code CraftingLecternTile#craftShift})。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(AE2・Integrated Terminals の側と同じ扱い。知らせを出して止まる)。
 *
 * <p>既知の限界: 格子の前の中身を書見台へ空けるとき、書見台に入らない分はサーバが手持ちへ、入らなければ足元へ落とす
 * ({@code CraftingLecternTile#clear})。Shift + クリックで作った品も、持ち物に入らない分は書見台へ、それも入らなければ
 * 足元へ落ちる({@code craftShift})ので、「並べて作る」の 1 スタック分は、1 スタックが持ち物に入るときだけ作る。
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
            List<ItemStack> chosen = pool.plan(recipe);
            if (chosen == null) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(output);
                return true;
            }
            return fill(menu, recipe, chosen, output);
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
        return new GridPool(GridPlan.Order.SOURCE_FIRST, List.of(player, lectern));
    }

    private static boolean fill(CraftingTerminalMenu menu, EmiRecipe recipe, List<ItemStack> chosen, ItemStack output) {
        boolean craft = ArsGridCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(ArsGridCraftSettings.GRID_ACTION));
        Slot result = SLOTS.getOutputSlot(menu);
        if (craft && result == null) {
            // 出来上がりの欄が見つからない(書見台の画面の形が変わった): 黙って止まらず、この画面では作れないと知らせる(材料はそろっている)
            GridCraftSupport.say("gomacraft_utility.grid_craft.no_output_slot", output);
            return true;
        }
        if (craft && CRAFT.refuse(menu, output)) {
            return true;
        }
        List<List<ItemStack>> slots = new ArrayList<>(9);
        for (ItemStack item : chosen) {
            slots.add(item.isEmpty() ? List.of() : List.of(item.copyWithCount(1)));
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
