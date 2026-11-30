package gomacraft.utility.emiit.client;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.emiit.ItQuickCraftSettings;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 *   <li>EMI の作業台のレシピ({@code EmiCraftingRecipe})のうち、材料が全部、格子・手持ち・ネットワークに在るものを選ぶ。
 *       見方は Integrated Terminals 自身が EMI の「+」の色に使うもの({@code RecipeTransferHelpers#getMissingItemsUncached}。
 *       端末の画面の側の写しを読むだけ)で、足りない材料も「作れば足りる」材料も無いレシピだけを使う(AE2 の側と同じく、
 *       自動クラフトは頼まない)。一覧の品は出来上がりの品からレシピを探し、EMI の欄(クラフト履歴・お気に入りなど)の
 *       レシピの項目は、先にその項目のレシピで試す。</li>
 *   <li>Integrated Terminals 自身のレシピ移し({@code RecipeTransferHelpers#transferRecipe} = EMI の「+」と同じ口。
 *       Integrated Terminals 1.11.1 の jar の {@code TerminalStorageEmiRecipeHandler#craft} と同じ引数)で格子を詰める。
 *       格子に前から在った品はサーバが端末へ戻し、各枠に 1 個ずつ置く(1 回分)。材料の運びと接続の確かめはサーバがする。
 *       詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能 {@code emi_it_craft_history}。AE2 の側と同じ)。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら、Integrated Terminals 自身の出来上がりの Shift + クリックの通信
 *       ({@code ...CraftingGridShiftClickOutput})で作る。Alt + クリックは 1 回分({@code craftOnce})、Shift も押していれば
 *       1 スタックまで。サーバは持ち物(手持ちの 36 枠)に 1 回分が丸ごと入らなければ作らない(1.11.1 の jar の
 *       {@code actionServer} で確かめた)。作れないと分かる形(持ち物に入らない)は、枠を詰める前と作る直前に断る。</li>
 * </ol>
 *
 * <p>作業台つきのタブを選んでいないときは何もしない(Integrated Terminals のレシピ移しも、選んでいるタブにだけ効く)。
 * ⚠ EMI の {@code EmiRecipeFiller#performFill} は使わない: Integrated Terminals の {@code canCraft} は常に真で材料の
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
        // EMI は欄の項目を、項目(EmiFavorite)そのままで渡す。木の一括の項目は除く(AE2 の側と同じ)
        if (hovered instanceof EmiFavorite favorite && !(favorite instanceof EmiFavorite.Synthetic)
                && favorite.getRecipe() != null) {
            EmiRecipe recipe = favorite.getRecipe();
            if (usable(recipe) && fill(menu, common, recipe, recipe.getOutputs().get(0).getItemStack())) {
                return true;
            }
        }
        List<EmiStack> stacks = hovered.getEmiStacks();
        if (stacks.size() != 1 || stacks.get(0).getItemStack().isEmpty()) {
            return false;
        }
        EmiStack wanted = stacks.get(0);
        for (EmiRecipe recipe : EmiApi.getRecipeManager().getRecipesByOutput(wanted)) {
            if (!usable(recipe)) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            // 成分(components)まで比べる(同じ item で成分の違う品のレシピを選ばない)
            if (!ItemStack.isSameItemSameComponents(output, wanted.getItemStack())) {
                continue;
            }
            if (fill(menu, common, recipe, output)) {
                return true;
            }
        }
        return false;
    }

    /** Integrated Terminals のレシピ移しが扱える作業台のレシピか(EMI の「+」が出る形と同じ)。 */
    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && recipe.getCategory().equals(VanillaEmiRecipeCategories.CRAFTING)
                && !recipe.getOutputs().isEmpty() && !recipe.getOutputs().get(0).getItemStack().isEmpty();
    }

    /** そのレシピの材料が全部そろっていれば詰めて(または作れないと分かって断って)true。そろわなければ何もせず false。 */
    private static boolean fill(ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentItemStackCraftingCommon common, EmiRecipe recipe, ItemStack output) {
        Minecraft mc = Minecraft.getInstance();
        // Integrated Terminals の TerminalStorageEmiRecipeHandler と同じ並び: 出来上がり(材料ではない)、次に材料
        List<RecipeInputSlotEmiIngredient> slots = new ArrayList<>();
        for (EmiStack out : recipe.getOutputs()) {
            slots.add(new RecipeInputSlotEmiIngredient(out, false));
        }
        for (EmiIngredient in : recipe.getInputs()) {
            slots.add(new RecipeInputSlotEmiIngredient(in, true));
        }
        // 空 = 足りない材料も「作れば足りる」材料も無い(1.11.1 の jar の getMissingItemsUncached)
        if (RecipeTransferHelpers.getMissingItemsUncached(menu, slots, mc.player, common,
                EmiIntegratedTerminalsConfig::getItemStackMatchCondition, changeId -> { }).isPresent()) {
            return false;
        }
        boolean craft =
                ItQuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(ItQuickCraftSettings.GRID_ACTION));
        // 並べて作るとき、作れないと分かる形は詰める前に断る(詰めてから断ると、材料が格子に残るだけになる)
        if (craft && refuseCraft(menu, output)) {
            return true;
        }
        RecipeTransferHelpers.transferRecipe(menu, slots, mc.player, common,
                EmiIntegratedTerminalsConfig::getItemStackMatchCondition, false);
        Features.guard(EmiItFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        pending = null;
        if (craft) {
            pending = new Pending(menu, menu.getSelectedTab(), menu.getSelectedChannel(), output.copy(),
                    !Screen.hasShiftDown(), System.currentTimeMillis() + PENDING_MS);
        }
        return true;
    }

    /** 枠を詰めた後の続き(「並べて作る」のときだけ)。端末を閉じた・タブを替えた・時間切れなら諦める(材料は枠に残る)。 */
    private static void tick() {
        Pending p = pending;
        if (p == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu != p.menu() || !p.tab().equals(p.menu().getSelectedTab())) {
            pending = null;
            return;
        }
        if (System.currentTimeMillis() > p.deadline()) {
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
        if (refuseCraft(p.menu(), result.getItem())) {
            return;
        }
        IntegratedTerminals._instance.getPacketHandler().sendToServer(
                new TerminalStorageIngredientItemStackCraftingGridShiftClickOutput(p.tab(), p.channel(), p.craftOnce()));
    }

    /** 持ち物に 1 回分が入らないなら、知らせて true(サーバも、1 回分が丸ごと入らなければ作らない)。 */
    private static boolean refuseCraft(ContainerTerminalStorageBase<?> menu, ItemStack output) {
        if (roomFor(menu, output)) {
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
