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
import gomacraft.utility.gridcraft.GridPlan;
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
 *   <li>材料の判定と枠ごとの品の選びは {@link GridPool}。元は Refined Storage 自身がレシピ移しの判定に出す一覧
 *       ({@code AbstractCraftingGridContainerMenu#getAvailableListForRecipeTransfer}: 格子の写し・格子・手持ち(41 枠)を
 *       数込みで足したもの)。サーバ({@code RecipeMatrixContainer#transferRecipe}。Refined Storage 2.0 の jar で確かめた)は、
 *       格子を保管へ空けてから、枠ごとに候補を(保管 + 手持ちの)在る数の多い順に並べ替え、候補ごとに保管・次に手持ち
 *       (品と成分が同じもの)から 1 個取る。並べ替えで数えた割り当てとずれないように、枠ごとに選んだ 1 品だけを送る
 *       (候補が 1 つなら並べ替えは効かない)。</li>
 *   <li>運びは Refined Storage 自身のレシピ移しの通信({@code C2SPackets#sendCraftingGridRecipeTransfer}。枠の順に、選んだ
 *       品 1 つ)。詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能 {@code emi_rs_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る(Shift + クリックは Refined
 *       Storage が 1 スタックまで作る —— {@code CraftingGridResultSlot#onQuickCraft})。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(AE2・Integrated Terminals の側と同じ扱い。知らせを出して止まる)。
 *
 * <p>既知の限界: サーバは格子の中身を保管(網が無ければ手持ち)へ空けられないと(保管や手持ちが満杯)、何も並べずに戻る
 * ({@code transferRecipe} の頭)。そのときは何も起きず、「並べて作る」は待ちの期限切れの知らせで止まる。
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
        return new GridPool(GridPlan.Order.ALTERNATIVE_FIRST, List.of(source));
    }

    private static boolean fill(AbstractCraftingGridContainerMenu menu, EmiRecipe recipe, List<ItemStack> chosen,
            ItemStack output) {
        boolean craft = RsQuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(RsQuickCraftSettings.GRID_ACTION));
        Slot result = resultSlot(menu);
        if (craft && result == null) {
            // 出来上がりの欄が見つからない(作業台の格子の形が変わった): 黙って止まらず、この画面では作れないと知らせる(材料はそろっている)
            GridCraftSupport.say("gomacraft_utility.grid_craft.no_output_slot", output);
            return true;
        }
        if (craft && CRAFT.refuse(menu, output)) {
            return true;
        }
        List<List<ItemResource>> slots = new ArrayList<>(9);
        for (ItemStack item : chosen) {
            slots.add(item.isEmpty() ? List.of() : List.of(ItemResource.ofItemStack(item)));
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
