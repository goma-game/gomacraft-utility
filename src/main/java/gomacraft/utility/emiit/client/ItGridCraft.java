package gomacraft.utility.emiit.client;

import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.ItQuickCraftSettings;
import gomacraft.utility.gridcraft.GridPlan;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.gridcraft.client.GridPool;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.apache.commons.lang3.tuple.Pair;
import org.cyclops.commoncapabilities.api.capability.itemhandler.ItemMatch;
import org.cyclops.commoncapabilities.api.ingredient.IIngredientMatcher;
import org.cyclops.integratedterminals.IntegratedTerminals;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentClient;
import org.cyclops.integratedterminals.core.terminalstorage.TerminalStorageTabIngredientComponentItemStackCraftingCommon;
import org.cyclops.integratedterminals.inventory.container.ContainerTerminalStorageBase;
import org.cyclops.integratedterminals.network.packet.TerminalStorageIngredientItemStackCraftingGridShiftClickOutput;
import org.cyclops.integratedterminalscompat.modcompat.common.RecipeTransferHelpers;
import org.cyclops.integratedterminalscompat.modcompat.emi.EmiIntegratedTerminalsConfig;
import org.cyclops.integratedterminalscompat.modcompat.emi.terminalstorage.RecipeInputSlotEmiIngredient;

/**
 * 在庫もクラフトの候補も無い品を、Integrated Terminals の作業台つきのタブの 3×3 の格子に、作業台のレシピの材料で並べる
 * (#106。{@link ItQuickCraft} の続き)。AE2 の側({@code emiae.client.GridCraft})と同じ動きで、設定
 * {@link ItQuickCraftSettings#GRID_ACTION} が「並べて作る」なら、作って持ち物へ入れるところまでする(既定は並べるだけ)。
 *
 * <ol>
 *   <li>EMI の作業台のレシピ({@code EmiCraftingRecipe})のうち、材料が全部、格子・手持ち・ネットワークに数まで足りるものを
 *       選ぶ({@link #pool})。一覧の品は出来上がりの品からレシピを探し(先頭から {@link GridCraftSupport#MAX_RECIPES} 本まで)、EMI の欄
 *       (クラフト履歴・お気に入りなど)のレシピの項目は、先にその項目のレシピで試す。AE2 の側と同じく自動クラフトは
 *       頼まない(作れば足りる材料は「在る」に数えない)。</li>
 *   <li>Integrated Terminals 自身のレシピ移し({@code RecipeTransferHelpers#transferRecipe} = EMI の「+」と同じ口。
 *       Integrated Terminals 1.11.1 の jar の {@code TerminalStorageEmiRecipeHandler#craft} と同じ引数)で格子を詰める。
 *       材料の運びと接続の確かめはサーバがする。詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能
 *       {@code emi_it_craft_history}。AE2 の側と同じ)。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら、Integrated Terminals 自身の出来上がりの Shift + クリックの通信
 *       ({@code ...CraftingGridShiftClickOutput})で作る。Alt + クリックは 1 回分({@code craftOnce})、Shift も押していれば
 *       1 スタックまで(2 回目からの材料は、作業台つきのタブの自動補充の設定に従ってサーバが格子へ足す。補充しない設定なら
 *       並べた 1 回分で止まる)。サーバは持ち物(手持ちの 36 枠)に 1 回分が丸ごと入らなければ作らない(1.11.1 の jar の
 *       {@code actionServer} で確かめた)。作れないと分かる形(持ち物に入らない)は、枠を詰める前と作る直前に断る。</li>
 * </ol>
 *
 * <p>作業台つきのタブを選んでいないときは何もしない(Integrated Terminals のレシピ移しも、選んでいるタブにだけ効く)。
 * Ctrl を押している間は並べず、Ctrl を名指す知らせを出して止まる: レシピ移しは Ctrl を「足りない材料の自動クラフトを
 * 頼む」として送る({@code transferRecipe} が {@code hasControlDown} を読む)ので、判定の後に在庫が減ると自動クラフトを
 * 頼みうる。
 *
 * <p>⚠ 材料の判定に Integrated Terminals の {@code getMissingItemsUncached} は使わない: 格子に在る品を数を見ずに「在る」と
 * 数え(サーバは格子を保管へ戻してから取り直すので、格子の 1 枚で 8 枚のレシピが「そろう」と出る)、呼ぶたびにチャンネルの
 * 表全体とクラフトの候補を写し直す。ここでは 1 回の操作で写しを 1 回だけ作り、レシピごとにその写しで数える。
 * ⚠ EMI の {@code EmiRecipeFiller#performFill} も使わない: Integrated Terminals の {@code canCraft} は常に真で材料の
 * 有無を見ず、履歴を機能の設定に依らずに足し、画面を開き直す。
 */
public final class ItGridCraft {
    /** 枠を詰めてから出来上がりが出るまで待つ時間。 */
    private static final long PENDING_MS = 3000;

    private record Pending(ContainerTerminalStorageBase<?> menu, String tab, int channel, ItemStack output,
            boolean craftOnce, long deadline) {
    }

    private static Pending pending;

    private ItGridCraft() {
    }

    public static void init() {
        Settings.client().register(ItQuickCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiItFeatures.GRID_CRAFT, ItGridCraft::tick));
        // 設定の画面で止めた・動かし直した: 出来上がりの待ちを捨てる(古い画面を持ち続けず、期限切れの知らせも出さない)
        Features.registry().onActiveChange(EmiItFeatures.GRID_CRAFT, active -> pending = null);
    }

    /** 前の操作の待ちを捨てる({@link ItQuickCraft} が別の操作を始めるとき)。 */
    static void cancelPending() {
        pending = null;
    }

    /**
     * 作業台のレシピで並べられれば、枠を詰めて(または作れないと分かって断って)true。並べられなければ何もせず false
     * (呼び手が「在庫もクラフトもできない」と知らせる)。
     *
     * @param hovered EMI の一覧・欄で押したもの
     */
    static boolean tryStart(ContainerTerminalStorageBase<?> menu, EmiIngredient hovered) {
        Optional<Pair<TerminalStorageTabIngredientComponentItemStackCraftingCommon,
                TerminalStorageTabIngredientComponentClient<ItemStack, Integer>>> tabs = RecipeTransferHelpers.getTabs(menu);
        if (tabs.isEmpty()) {
            return false;
        }
        TerminalStorageTabIngredientComponentItemStackCraftingCommon common = tabs.get().getLeft();
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, ItGridCraft::usable);
        if (candidates.isEmpty()) {
            return false;
        }
        GridPool pool = pool(menu, tabs.get().getRight(), common);
        for (EmiRecipe recipe : candidates) {
            List<ItemStack> chosen = pool.plan(recipe);
            if (chosen == null) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            // Ctrl を押している間は並べない(レシピ移しが Ctrl を自動クラフトの依頼として送るため)。黙って「作れない」に
            // 落とさず、Ctrl を名指して止まる
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(output);
                return true;
            }
            return fill(menu, common, recipe, chosen, output);
        }
        return false;
    }

    /** Integrated Terminals のレシピ移しが扱える作業台のレシピか(EMI の「+」が出る形と同じ)。 */
    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && GridCraftSupport.isCraftingRecipe(recipe);
    }

    /** 材料のそろったレシピで格子を詰めて(または作れないと分かって断って)true。 */
    private static boolean fill(ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentItemStackCraftingCommon common, EmiRecipe recipe, List<ItemStack> chosen,
            ItemStack output) {
        Minecraft mc = Minecraft.getInstance();
        boolean craft =
                ItQuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(ItQuickCraftSettings.GRID_ACTION));
        // 並べて作るとき、作れないと分かる形は詰める前に断る(詰めてから断ると、材料が格子に残るだけになる)
        if (craft && refuseCraft(menu, output, Screen.hasShiftDown())) {
            return true;
        }
        // Integrated Terminals の TerminalStorageEmiRecipeHandler と同じ並び: 出来上がり(材料ではない)、次に材料。
        // 材料の枠には、数えたときに選んだ 1 品だけを置く(候補を全部渡すと、数えた割り当てとずれうる —— GridPlan)
        List<RecipeInputSlotEmiIngredient> slots = new ArrayList<>();
        for (EmiStack out : recipe.getOutputs()) {
            slots.add(new RecipeInputSlotEmiIngredient(out, false));
        }
        for (ItemStack in : chosen) {
            slots.add(new RecipeInputSlotEmiIngredient(in.isEmpty() ? EmiStack.EMPTY : EmiStack.of(in), true));
        }
        RecipeTransferHelpers.transferRecipe(menu, slots, mc.player, common,
                EmiIntegratedTerminalsConfig::getItemStackMatchCondition, false);
        Features.guard(EmiItFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        pending = null;
        if (craft) {
            pending = new Pending(menu, menu.getSelectedTab(), menu.getSelectedChannel(), output.copy(),
                    !Screen.hasShiftDown(), Util.getMillis() + PENDING_MS);
        }
        return true;
    }

    /**
     * 枠を詰めた後の続き(「並べて作る」のときだけ)。端末を閉じた・タブかチャンネルを替えた・時間切れなら諦める
     * (材料は枠に残る)。
     */
    private static void tick() {
        Pending p = pending;
        if (p == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu != p.menu() || !p.tab().equals(p.menu().getSelectedTab())
                || p.channel() != p.menu().getSelectedChannel()) {
            pending = null;
            return;
        }
        if (Util.getMillis() > p.deadline()) {
            pending = null;
            say(mc, "gomacraft_utility.ae_grid_craft.timeout", p.output());
            return;
        }
        Optional<Pair<TerminalStorageTabIngredientComponentItemStackCraftingCommon,
                TerminalStorageTabIngredientComponentClient<ItemStack, Integer>>> tabs =
                RecipeTransferHelpers.getTabs(p.menu());
        if (tabs.isEmpty()) {
            pending = null;
            return;
        }
        ResultSlot result = tabs.get().getLeft().getSlotCrafting();
        if (result == null || !ItemStack.isSameItemSameComponents(result.getItem(), p.output())) {
            return;
        }
        pending = null;
        if (refuseCraft(p.menu(), result.getItem(), !p.craftOnce())) {
            return;
        }
        IntegratedTerminals._instance.getPacketHandler().sendToServer(
                new TerminalStorageIngredientItemStackCraftingGridShiftClickOutput(p.tab(), p.channel(), p.craftOnce()));
    }

    /**
     * 材料の元の写し({@link GridPool})。サーバの詰め方に合わせて、元を手持ち → ネットワークの順に並べ、元ごとに見る
     * ({@link GridPool.Order#SOURCE_FIRST})。Integrated Terminals のレシピ移し({@code transferRecipe})は、枠ごとに、まず
     * 候補を順に手持ち(全部の枠)から探して在ればそれを取り、無ければネットワークの候補の一覧を送る。サーバ
     * ({@code ...CraftingGridSetRecipe#actionServer})は、格子をネットワークへ空けてから取り直すので、格子の中身は
     * ネットワークの側に数える。品の比べ方はどちらも {@code getItemStackMatchCondition}(数は見ない)。
     */
    private static GridPool pool(ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentClient<ItemStack, Integer> tab,
            TerminalStorageTabIngredientComponentItemStackCraftingCommon common) {
        GridPool.Source player = new GridPool.Source(ItGridCraft::matches)
                .addAll(Minecraft.getInstance().player.getInventory());
        GridPool.Source network = new GridPool.Source(ItGridCraft::matches);
        IIngredientMatcher<ItemStack, Integer> matcher = tab.getIngredientComponent().getMatcher();
        // ⚠ 写しへの差分は通信の糸で入る(onChange はタブの synchronized)。読む間は同じ錠を取る(ItStockBadges と同じ)
        synchronized (tab) {
            for (ItemStack stack : tab.getRawUnfilteredIngredientsView(menu.getSelectedChannel())) {
                network.add(stack, matcher.getQuantity(stack));
            }
        }
        network.addAll(common.getInventoryCrafting());
        return new GridPool(GridPlan.Order.SOURCE_FIRST, List.of(player, network));
    }

    private static boolean matches(ItemStack wanted, ItemStack stored) {
        int condition = EmiIntegratedTerminalsConfig.getItemStackMatchCondition(wanted) & ~ItemMatch.STACKSIZE;
        return ItemMatch.areItemStacksEqual(wanted, stored, condition);
    }

    /** 持ち物に 1 回分が入らないなら、知らせて true(サーバも、1 回分が丸ごと入らなければ作らない)。 */
    private static boolean refuseCraft(ContainerTerminalStorageBase<?> menu, ItemStack output, boolean stack) {
        // 1 スタック分を作るときは、1 スタックが丸ごと入ること(設定の文の「入りきらないときは作りません」。AE2・RS・Ars と同じ)
        if (roomFor(menu, stack ? output.copyWithCount(Math.max(output.getCount(), output.getMaxStackSize())) : output)) {
            return false;
        }
        say(Minecraft.getInstance(), "gomacraft_utility.ae_grid_craft.no_room", output);
        return true;
    }

    /** 持ち物(手持ちの 36 枠)の空きの合計に、{@code stack} が入るか。 */
    private static boolean roomFor(ContainerTerminalStorageBase<?> menu, ItemStack stack) {
        int room = 0;
        for (Slot slot : menu.slots) {
            if (!(slot.container instanceof Inventory) || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE) {
                continue;
            }
            ItemStack in = slot.getItem();
            int max = Math.min(slot.getMaxStackSize(stack), stack.getMaxStackSize());
            if (in.isEmpty()) {
                room += max;
            } else if (ItemStack.isSameItemSameComponents(in, stack)) {
                room += Math.max(0, max - in.getCount());
            }
            if (room >= stack.getCount()) {
                return true;
            }
        }
        return false;
    }

    private static void say(Minecraft mc, String translationKey, ItemStack item) {
        mc.player.displayClientMessage(Component.translatable(translationKey, item.getHoverName()), true);
    }
}
