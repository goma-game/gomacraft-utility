package gomacraft.utility.emiocc.client;

import com.klikli_dev.occultism.common.container.storage.StorageControllerContainerBase;
import com.klikli_dev.occultism.common.misc.StorageControllerSlot;
import com.klikli_dev.occultism.network.Networking;
import com.klikli_dev.occultism.network.messages.MessageSetRecipeByTemplate;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.emiocc.OccGridCraftSettings;
import gomacraft.utility.gridcraft.GridPlan;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.gridcraft.client.GridPool;
import gomacraft.utility.gridcraft.client.ResultClickCraft;
import gomacraft.utility.settings.Settings;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 端末に無い品を、Occultism の倉庫の端末の作業台の格子に、作業台のレシピの材料で並べる(#124。{@link OccQuickTake} の
 * 続き)。AE2・Integrated Terminals・Refined Storage・Ars Nouveau の側と同じ動きで、設定
 * {@link OccGridCraftSettings#GRID_ACTION} が「並べて作る」なら、作って持ち物へ入れるところまでする(既定は並べるだけ)。
 *
 * <p>⚠ EMI の recipe handler はもう 1 つ登録しない(Occultism 自身の handler が EMI の「+」を持つ)。ここが送るのは、
 * Occultism 自身の「格子を埋める」通信 {@code MessageSetRecipeByTemplate}(EMI の「+」の handler が送るものと同じ通信。
 * 1.227.0 の {@code StorageControllerEMIRecipeHandler#performTransfer})だけ。
 *
 * <ol>
 *   <li>材料の判定と枠ごとの品の選びは {@link GridPool}。サーバ({@code MessageSetRecipeByTemplate#onServerReceived}。
 *       1.227.0 の jar で確かめた)は、格子を倉庫へ空けてから、枠ごとに、送った見本の品で作った材料({@code Ingredient.of}。
 *       品だけを見て、付加のデータは見ない)を、まず持ち物から、無ければ倉庫から 1 個取る。だから元を持ち物 → 倉庫(格子の
 *       中身を含む)の順に並べ、品だけで比べる({@link GridPlan.Order#SOURCE_FIRST})。</li>
 *   <li>見本は枠の順に 9 つ(材料の要らない枠は空)。レシピの ID は送らない(null。サーバは見本だけで材料を作る —— EMI の
 *       「+」と違い、どの品を使うかはこちらが決める)。詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能
 *       {@code emi_occ_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る(Shift + クリックは端末が
 *       1 スタックまで作る —— {@code StorageControllerContainerBase#craftShift})。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(ほかの側と同じ扱い。知らせを出して止まる)。
 *
 * <p>既知の限界: 格子の前の中身を倉庫へ空けるとき、倉庫が満杯で入らない分は持ち物へ、それも入らなければ足元へ落ちる
 * ({@code StorageUtil#clearOpenCraftingMatrix})。その分は判定では倉庫に数えているので、材料がそろわず並べ切れないことが
 * ある。
 */
public final class OccGridCraft {
    private static final ResultClickCraft CRAFT = new ResultClickCraft();
    private static final int GRID = 9;

    private OccGridCraft() {
    }

    public static void init() {
        Settings.client().register(OccGridCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiOccFeatures.GRID_CRAFT, CRAFT::tick));
        Features.registry().onActiveChange(EmiOccFeatures.GRID_CRAFT, active -> CRAFT.reset());
    }

    /** 作った 1 回分を持ち物へ移している途中なら、知らせて true({@link OccQuickTake} の操作の頭から呼ぶ)。 */
    static boolean refuseWhileMoving() {
        return CRAFT.refuseWhileMoving();
    }

    /** 詰めと出来上がりの待ちを捨てる({@link OccQuickTake} が別の操作を始めるとき)。 */
    static void cancelPending() {
        CRAFT.cancelPending();
    }

    /** 作業台のレシピで並べられれば、枠を詰めて(または断って)true。並べられなければ何もせず false。 */
    static boolean tryStart(StorageControllerContainerBase menu, EmiIngredient hovered) {
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, OccGridCraft::usable);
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
                && recipe.getInputs().size() <= GRID;
    }

    private static GridPool pool(StorageControllerContainerBase menu) {
        // サーバが材料を取るのは持ち物の主の 36 枠だけ(PlayerMainInvWrapper。防具と左手の枠は見ない)
        GridPool.Source player = new GridPool.Source(ItemStack::isSameItem);
        for (ItemStack stack : Minecraft.getInstance().player.getInventory().items) {
            player.add(stack, stack.getCount());
        }
        GridPool.Source storage = new GridPool.Source(ItemStack::isSameItem);
        List<ItemStack> stacks = OccStockBadges.stacks(menu);
        if (stacks != null) {
            for (ItemStack stack : stacks) {
                if (stack != null && !stack.isEmpty()) {
                    storage.add(stack, stack.getCount());
                }
            }
        }
        // 格子の中身は、サーバが先に倉庫へ空けるので、倉庫の側に数える
        CraftingContainer matrix = menu.getCraftMatrix();
        if (matrix != null) {
            for (int i = 0; i < matrix.getContainerSize(); i++) {
                ItemStack item = matrix.getItem(i);
                storage.add(item, item.getCount());
            }
        }
        return new GridPool(GridPlan.Order.SOURCE_FIRST, List.of(player, storage));
    }

    /** 端末の作業台の出来上がりの欄(見つからなければ null)。 */
    private static Slot resultSlot(StorageControllerContainerBase menu) {
        for (Slot slot : menu.slots) {
            if (slot instanceof StorageControllerSlot) {
                return slot;
            }
        }
        return null;
    }

    private static boolean fill(StorageControllerContainerBase menu, EmiRecipe recipe, List<ItemStack> chosen,
            ItemStack output) {
        boolean craft = OccGridCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(OccGridCraftSettings.GRID_ACTION));
        Slot result = resultSlot(menu);
        if (craft && result == null) {
            // 出来上がりの欄が見つからない(端末の画面の形が変わった): 黙って止まらず、この画面では作れないと知らせる
            GridCraftSupport.say("gomacraft_utility.grid_craft.no_output_slot", output);
            return true;
        }
        if (craft && CRAFT.refuse(menu, output)) {
            return true;
        }
        NonNullList<ItemStack> templates = NonNullList.withSize(GRID, ItemStack.EMPTY);
        for (int i = 0; i < chosen.size() && i < GRID; i++) {
            ItemStack item = chosen.get(i);
            templates.set(i, item.isEmpty() ? ItemStack.EMPTY : item.copyWithCount(1));
        }
        Networking.sendToServer(new MessageSetRecipeByTemplate(null, templates, 1));
        Features.guard(EmiOccFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        CRAFT.reset();
        if (craft) {
            CRAFT.start(menu, result, output);
        }
        return true;
    }
}
