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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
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
 *       選ぶ({@link Pool})。一覧の品は出来上がりの品からレシピを探し(先頭から {@link #MAX_RECIPES} 本まで)、EMI の欄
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
 * Ctrl を押している間も何もしない: レシピ移しは Ctrl を「足りない材料の自動クラフトを頼む」として送る
 * ({@code transferRecipe} が {@code hasControlDown} を読む)ので、判定の後に在庫が減ると自動クラフトを頼みうる。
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
    /** 1 回の操作で試すレシピの本数の上限(描画の糸で数えるので、レシピの多い品で止まらないように)。 */
    private static final int MAX_RECIPES = 32;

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
        if (Screen.hasControlDown()) {
            return false;
        }
        Optional<Pair<TerminalStorageTabIngredientComponentItemStackCraftingCommon,
                TerminalStorageTabIngredientComponentClient<ItemStack, Integer>>> tabs = RecipeTransferHelpers.getTabs(menu);
        if (tabs.isEmpty()) {
            return false;
        }
        TerminalStorageTabIngredientComponentItemStackCraftingCommon common = tabs.get().getLeft();
        List<EmiRecipe> candidates = new ArrayList<>();
        // EMI は欄の項目を、項目(EmiFavorite)そのままで渡す。木の一括の項目は除く(AE2 の側と同じ)
        if (hovered instanceof EmiFavorite favorite && !(favorite instanceof EmiFavorite.Synthetic)
                && favorite.getRecipe() != null && usable(favorite.getRecipe())) {
            candidates.add(favorite.getRecipe());
        }
        List<EmiStack> stacks = hovered.getEmiStacks();
        if (stacks.size() == 1 && !stacks.get(0).getItemStack().isEmpty()) {
            EmiStack wanted = stacks.get(0);
            for (EmiRecipe recipe : EmiApi.getRecipeManager().getRecipesByOutput(wanted)) {
                if (candidates.size() >= MAX_RECIPES) {
                    break;
                }
                // 成分(components)まで比べる(同じ item で成分の違う品のレシピを選ばない)
                if (usable(recipe) && !candidates.contains(recipe) && ItemStack.isSameItemSameComponents(
                        recipe.getOutputs().get(0).getItemStack(), wanted.getItemStack())) {
                    candidates.add(recipe);
                }
            }
        }
        if (candidates.isEmpty()) {
            return false;
        }
        Pool pool = Pool.of(menu, tabs.get().getRight(), common, Minecraft.getInstance());
        for (EmiRecipe recipe : candidates) {
            if (pool.covers(recipe)) {
                return fill(menu, common, recipe, recipe.getOutputs().get(0).getItemStack());
            }
        }
        return false;
    }

    /** Integrated Terminals のレシピ移しが扱える作業台のレシピか(EMI の「+」が出る形と同じ)。 */
    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && recipe.getCategory().equals(VanillaEmiRecipeCategories.CRAFTING)
                && !recipe.getOutputs().isEmpty() && !recipe.getOutputs().get(0).getItemStack().isEmpty();
    }

    /** 材料のそろったレシピで格子を詰めて(または作れないと分かって断って)true。 */
    private static boolean fill(ContainerTerminalStorageBase<?> menu,
            TerminalStorageTabIngredientComponentItemStackCraftingCommon common, EmiRecipe recipe, ItemStack output) {
        Minecraft mc = Minecraft.getInstance();
        boolean craft =
                ItQuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(ItQuickCraftSettings.GRID_ACTION));
        // 並べて作るとき、作れないと分かる形は詰める前に断る(詰めてから断ると、材料が格子に残るだけになる)
        if (craft && refuseCraft(menu, output)) {
            return true;
        }
        // Integrated Terminals の TerminalStorageEmiRecipeHandler と同じ並び: 出来上がり(材料ではない)、次に材料
        List<RecipeInputSlotEmiIngredient> slots = new ArrayList<>();
        for (EmiStack out : recipe.getOutputs()) {
            slots.add(new RecipeInputSlotEmiIngredient(out, false));
        }
        for (EmiIngredient in : recipe.getInputs()) {
            slots.add(new RecipeInputSlotEmiIngredient(in, true));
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

    /**
     * 材料の元の写し: ネットワーク(今のチャンネル)・格子・手持ち(36 枠)の品を、品ごとに数込みで持つ。サーバの詰め方
     * ({@code ...CraftingGridSetRecipe#actionServer})は、格子を空けてから手持ちかネットワークから取り直すので、格子の中身も
     * 元に数える。1 回の操作で 1 回だけ作り、レシピごとに {@link #covers} で数える。
     */
    private static final class Pool {
        private static final class Entry {
            final ItemStack prototype;
            long amount;

            Entry(ItemStack prototype, long amount) {
                this.prototype = prototype;
                this.amount = amount;
            }
        }

        private final Map<Item, List<Entry>> byItem;

        private Pool(Map<Item, List<Entry>> byItem) {
            this.byItem = byItem;
        }

        static Pool of(ContainerTerminalStorageBase<?> menu, TerminalStorageTabIngredientComponentClient<ItemStack, Integer> tab,
                TerminalStorageTabIngredientComponentItemStackCraftingCommon common, Minecraft mc) {
            Pool pool = new Pool(new HashMap<>());
            IIngredientMatcher<ItemStack, Integer> matcher = tab.getIngredientComponent().getMatcher();
            // ⚠ 写しへの差分は通信の糸で入る(onChange はタブの synchronized)。読む間は同じ錠を取る(ItStockBadges と同じ)
            synchronized (tab) {
                for (ItemStack stack : tab.getRawUnfilteredIngredientsView(menu.getSelectedChannel())) {
                    pool.add(stack, matcher.getQuantity(stack));
                }
            }
            CraftingContainer grid = common.getInventoryCrafting();
            for (int i = 0; i < grid.getContainerSize(); i++) {
                ItemStack stack = grid.getItem(i);
                pool.add(stack, stack.getCount());
            }
            Inventory inventory = mc.player.getInventory();
            for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
                ItemStack stack = inventory.getItem(i);
                pool.add(stack, stack.getCount());
            }
            return pool;
        }

        private void add(ItemStack stack, long amount) {
            if (stack.isEmpty() || amount <= 0) {
                return;
            }
            List<Entry> entries = byItem.computeIfAbsent(stack.getItem(), item -> new ArrayList<>());
            for (Entry entry : entries) {
                if (ItemStack.isSameItemSameComponents(entry.prototype, stack)) {
                    entry.amount += amount;
                    return;
                }
            }
            entries.add(new Entry(stack.copyWithCount(1), amount));
        }

        /**
         * レシピの材料を枠ごとに引けるか(写しそのものは減らさず、このレシピの中で使った分だけを数える)。全部の枠が引けたら
         * true。枠の候補は先頭から試す(候補の重なりで、引けるのに false になることはありうる —— そのときは並べず、知らせで
         * 止まる)。品の比べ方は Integrated Terminals のレシピ移しと同じ条件({@code getItemStackMatchCondition}。数は見ない)。
         */
        boolean covers(EmiRecipe recipe) {
            Map<Entry, Long> used = new IdentityHashMap<>();
            for (EmiIngredient ingredient : recipe.getInputs()) {
                if (ingredient.isEmpty()) {
                    continue;
                }
                long need = Math.max(1, ingredient.getAmount());
                if (!takeOne(ingredient, need, used)) {
                    return false;
                }
            }
            return true;
        }

        private boolean takeOne(EmiIngredient ingredient, long need, Map<Entry, Long> used) {
            for (EmiStack alternative : ingredient.getEmiStacks()) {
                ItemStack wanted = alternative.getItemStack();
                if (wanted.isEmpty()) {
                    continue;
                }
                int condition = EmiIntegratedTerminalsConfig.getItemStackMatchCondition(wanted) & ~ItemMatch.STACKSIZE;
                for (Entry entry : byItem.getOrDefault(wanted.getItem(), List.of())) {
                    long left = entry.amount - used.getOrDefault(entry, 0L);
                    if (left >= need && ItemMatch.areItemStacksEqual(wanted, entry.prototype, condition)) {
                        used.merge(entry, need, Long::sum);
                        return true;
                    }
                }
            }
            return false;
        }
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
