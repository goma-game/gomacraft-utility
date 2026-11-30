package gomacraft.utility.emiae.client;

import appeng.core.network.serverbound.InventoryActionPacket;
import appeng.helpers.InventoryAction;
import appeng.integration.modules.emi.EmiUseCraftingRecipeHandler;
import appeng.integration.modules.itemlists.CraftingHelper;
import appeng.menu.me.items.CraftingTermMenu;
import appeng.menu.slot.CraftingTermSlot;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.QuickCraftSettings;
import gomacraft.utility.settings.Settings;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * パターンは無いが、ネットワーク(と手持ち)の材料で作業台のレシピから作れる品を、クラフト端末の 3×3 の枠に並べる
 * ({@link QuickCraft} の続き。在庫も自動クラフトも無いときに試す)。設定 {@link QuickCraftSettings#GRID_ACTION} が
 * 「並べて作る」なら、作って持ち物へ入れるところまでする(既定は並べるだけ —— 持ち主の決定)。
 *
 * <ol>
 *   <li>EMI の作業台のレシピのうち、材料が全部ネットワークか手持ちに在るものを選ぶ(AE2 自身の
 *       {@code CraftingTermMenu#findMissingIngredients}。端末の手元の写しを読むだけ)。一覧の品は出来上がりの品から
 *       レシピを探し({@link #tryStart})、EMI の欄(クラフト履歴・作れるもの・お気に入り)の項目は、先にその項目の
 *       レシピで試す({@link #tryRecipe}。機能 {@code emi_ae_sidebar_craft})。</li>
 *   <li>AE2 自身のレシピ移し({@code CraftingHelper#performTransfer} = {@code FillCraftingGridFromRecipePacket})で枠へ
 *       材料を詰める。材料の運びと権限・接続の確かめは AE2 のサーバがする。枠に前から在った品は、AE2 がネットワークへ戻す
 *       (EMI の「+」で移すときと同じ)。詰めた時点で、そのレシピを EMI のクラフト履歴に足す({@link CraftHistory})。
 *       ⚠ AE2 のサーバは 1 つの枠に 1 個しか置かない(ネットワークからの取り出しも手持ちからの取り出しも 1 個ずつで、
 *       既に品の在る枠は飛ばす —— AE2 19.2.18 の jar の {@code FillCraftingGridFromRecipePacket#handleOnServer} で
 *       確かめた)ので、並べられるのは 1 回分だけ。Shift を押しても 1 回分を並べる。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの枠に品が出たら AE2 自身の操作({@code InventoryActionPacket})で作る。
 *       <ul>
 *         <li>Shift も押していれば 1 スタック分を持ち物へ({@code CRAFT_SHIFT})。入りきらない分は作らない(AE2 の
 *             {@code CraftingTermSlot#doClick} が、持ち物に 1 回分が入りきらなくなった時点で止める)。</li>
 *         <li>Alt + クリックは 1 回分を持ち物へ。1 回分を持ち物へ入れる AE2 の操作は無い({@code CRAFT_ITEM} は
 *             カーソルへ、{@code CRAFT_SHIFT} はまとめて)ので、{@code CRAFT_SHIFT} と同じ線で組み立てる: 持ち物
 *             (手持ちの 36 枠。AE2 の {@code PlayerInternalInventory} と同じ範囲)に 1 回分が丸ごと入らなければ作らない。
 *             カーソルが空のときだけ {@code CRAFT_ITEM} でカーソルへ作り、それがカーソルに届いたら、丸ごと入る持ち物の
 *             枠をバニラの左クリックで押して置く(カーソルに品を持っていると、{@code CRAFT_ITEM} はそこへ足すので、
 *             持ち主の品まで動かしてしまう —— だから作らない)。移している間の次の Alt + クリックは断る。</li>
 *         <li>作れないと分かる形(カーソルに品・持ち物に入らない)は、枠を詰める前に断る(作る直前にも確かめ直す)。</li>
 *       </ul>
 *   </li>
 * </ol>
 *
 * <p>⚠ EMI の手持ち・「作れるレシピ」の答えは使わない(作れるかは押したときに AE2 の写しで確かめ直す)。レシピは
 * 押したときに 1 回だけ引く。
 */
public final class GridCraft {
    /** 枠を詰めてから出来上がりが出るまで・作った品がカーソルに届くまで待つ時間。 */
    private static final long PENDING_MS = 3000;

    private enum Step {
        /** 出来上がりの枠に出たら 1 スタック分を持ち物へ作る({@code CRAFT_SHIFT})。 */
        CRAFT_STACK,
        /** 出来上がりの枠に出たら 1 回分をカーソルへ作る({@code CRAFT_ITEM})。 */
        CRAFT_ONE,
        /** 1 回分がカーソルに届いたら持ち物の枠へ置く。 */
        MOVE_TO_INVENTORY
    }

    private record Pending(CraftingTermMenu menu, ItemStack output, Step step, long deadline) {
    }

    private static Pending pending;

    private GridCraft() {
    }

    public static void init(IEventBus modBus) {
        Settings.client().register(QuickCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiAeFeatures.GRID_CRAFT, GridCraft::tick));
        // 設定の画面で止めた・動かし直した: 出来上がりの待ちを捨てる(古い画面を持ち続けず、期限切れの知らせも出さない)
        Features.registry().onActiveChange(EmiAeFeatures.GRID_CRAFT, active -> pending = null);
    }

    /**
     * 作業台のレシピで作れるなら、枠を詰めて true。作れなければ何もせず false。
     *
     * @param hovered EMI の一覧で押した品
     */
    static boolean tryStart(CraftingTermMenu menu, EmiIngredient hovered) {
        if (refuseWhileMoving()) {
            return true;
        }
        List<EmiStack> stacks = hovered.getEmiStacks();
        if (stacks.size() != 1 || stacks.get(0).getItemStack().isEmpty()) {
            return false;
        }
        EmiStack wanted = stacks.get(0);
        for (EmiRecipe recipe : EmiApi.getRecipeManager().getRecipesByOutput(wanted)) {
            if (!recipe.getCategory().equals(VanillaEmiRecipeCategories.CRAFTING) || recipe.getOutputs().isEmpty()) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            // 成分(components)まで比べる(同じ item で成分の違う品 —— 色・中身・エンチャントなど —— のレシピを選ばない)
            if (!ItemStack.isSameItemSameComponents(output, wanted.getItemStack())) {
                continue;
            }
            if (fill(menu, recipe, output)) {
                return true;
            }
        }
        return false;
    }

    /**
     * EMI の欄(クラフト履歴・作れるもの・お気に入り)の項目のレシピで、枠を詰める({@code emi_ae_sidebar_craft})。
     * 作業台のレシピで、材料がネットワークか手持ちにそろっていれば詰めて true。詰められなければ何もせず false
     * (呼び手は一覧と同じ動きへ戻る)。
     */
    static boolean tryRecipe(CraftingTermMenu menu, EmiRecipe recipe) {
        if (refuseWhileMoving()) {
            return true;
        }
        if (!recipe.getCategory().equals(VanillaEmiRecipeCategories.CRAFTING) || recipe.getOutputs().isEmpty()) {
            return false;
        }
        ItemStack output = recipe.getOutputs().get(0).getItemStack();
        return !output.isEmpty() && fill(menu, recipe, output);
    }

    /** そのレシピで枠を詰められれば詰めて(または作れないと分かって断って)true。使えないレシピなら何もせず false。 */
    private static boolean fill(CraftingTermMenu menu, EmiRecipe recipe, ItemStack output) {
        RecipeHolder<?> holder = recipe.getBackingRecipe();
        if (holder == null) {
            // 実体の無い(EMI が合成した)レシピは、AE2 へ渡す形を作れないので飛ばす
            return false;
        }
        Map<Integer, Ingredient> slots = EmiUseCraftingRecipeHandler.getGuiSlotToIngredientMap(holder.value());
        if (slots.isEmpty() || slots.keySet().stream().anyMatch(s -> s < 0 || s >= 9)) {
            return false;
        }
        if (menu.findMissingIngredients(slots).anyMissingOrCraftable()) {
            return false;
        }
        boolean craft =
                QuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(QuickCraftSettings.GRID_ACTION));
        Step step = Screen.hasShiftDown() ? Step.CRAFT_STACK : Step.CRAFT_ONE;
        // 並べて作るとき、作れないと分かる形は詰める前に断る(詰めてから断ると、材料が格子に残るだけになる)。
        // 作る直前({@link #tick})にも同じことを確かめ直す(待つ間に持ち物が変わり得る)
        if (craft && refuseCraft(menu, output, step)) {
            return true;
        }
        CraftingHelper.performTransfer(menu, holder.id(), holder.value(), false);
        CraftHistory.onGridFilled(recipe);
        // 前の操作の待ちは、どちらの動きでも捨てる(残すと、並べるだけの操作の後で前の操作が作ってしまう)
        pending = null;
        if (craft) {
            pending = new Pending(menu, output.copy(), step, System.currentTimeMillis() + PENDING_MS);
        }
        return true;
    }

    /** 枠を詰めた後の続き(「並べて作る」のときだけ)。端末を閉じた・時間切れなら諦める(材料は枠に残る)。 */
    private static void tick() {
        Pending p = pending;
        if (p == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.gameMode == null || mc.player.containerMenu != p.menu()) {
            pending = null;
            return;
        }
        if (System.currentTimeMillis() > p.deadline()) {
            pending = null;
            // 黙って止まらない。出来上がりを待っていた: 枠は詰めたが出来上がりが出なかった(材料は枠に残る)。
            // カーソルへ作った品を待っていた: サーバが作らなかったか、まだ届いていない(届いたらカーソルに残る)
            say(mc, p.step() == Step.MOVE_TO_INVENTORY ? "gomacraft_utility.ae_grid_craft.left_on_cursor"
                    : "gomacraft_utility.ae_grid_craft.timeout", p.output());
            return;
        }
        if (p.step() == Step.MOVE_TO_INVENTORY) {
            ItemStack carried = p.menu().getCarried();
            if (carried.isEmpty() || !ItemStack.isSameItemSameComponents(carried, p.output())) {
                return;
            }
            pending = null;
            Slot target = inventorySlotFor(p.menu(), carried);
            if (target != null) {
                mc.gameMode.handleInventoryMouseClick(p.menu().containerId, target.index, 0, ClickType.PICKUP,
                        mc.player);
            } else {
                // 置く枠が無くなった(届くまでの間に持ち物が埋まった): カーソルに残す(落とさない)
                say(mc, "gomacraft_utility.ae_grid_craft.left_on_cursor", carried);
            }
            return;
        }
        for (Slot slot : p.menu().slots) {
            if (!(slot instanceof CraftingTermSlot) || !ItemStack.isSameItemSameComponents(slot.getItem(), p.output())) {
                continue;
            }
            pending = null;
            ItemStack made = slot.getItem();
            if (refuseCraft(p.menu(), made, p.step())) {
                return;
            }
            if (p.step() == Step.CRAFT_STACK) {
                PacketDistributor.sendToServer(new InventoryActionPacket(InventoryAction.CRAFT_SHIFT, slot.index, 0));
                return;
            }
            PacketDistributor.sendToServer(new InventoryActionPacket(InventoryAction.CRAFT_ITEM, slot.index, 0));
            pending = new Pending(p.menu(), made.copy(), Step.MOVE_TO_INVENTORY,
                    System.currentTimeMillis() + PENDING_MS);
            return;
        }
    }

    /**
     * 作った 1 回分を持ち物へ移している途中なら、知らせて true(その間の Alt + クリックは断る —— 次の操作で待ちを
     * 捨てると、作った品がカーソルに残る)。{@link QuickCraft} の操作の頭からも呼ぶ。
     */
    static boolean refuseWhileMoving() {
        Pending p = pending;
        Minecraft mc = Minecraft.getInstance();
        if (p == null || p.step() != Step.MOVE_TO_INVENTORY || mc.player == null
                || mc.player.containerMenu != p.menu() || System.currentTimeMillis() > p.deadline()) {
            return false;
        }
        say(mc, "gomacraft_utility.ae_grid_craft.moving", p.output());
        return true;
    }

    /** 枠の詰めと出来上がりの待ちを捨てる({@link QuickCraft} が別の操作を始めるとき。移している途中の待ちは残す)。 */
    static void cancelPending() {
        Pending p = pending;
        if (p != null && p.step() != Step.MOVE_TO_INVENTORY) {
            pending = null;
        }
    }

    /**
     * 作れないと分かる形なら、知らせて true。1 回分を作るときは、カーソルが空で、1 回分が丸ごと入る持ち物の枠が在ること
     * (カーソルへ作ってから置くので)。1 スタック分を作るときは、1 スタックが丸ごと持ち物に入ること(設定の文の
     * 「入りきらないときは作りません」。Integrated Terminals・Refined Storage・Ars Nouveau の側と揃える —— #108。AE2 の
     * Shift + クリック自体は入らなくなった時点で止まる。枠をまたいで入れるので、空きの合計で見る)。
     */
    private static boolean refuseCraft(CraftingTermMenu menu, ItemStack output, Step step) {
        Minecraft mc = Minecraft.getInstance();
        if (step == Step.CRAFT_ONE && !menu.getCarried().isEmpty()) {
            say(mc, "gomacraft_utility.ae_grid_craft.cursor_busy", output);
            return true;
        }
        boolean fits = step == Step.CRAFT_ONE ? inventorySlotFor(menu, output) != null
                : roomFor(menu, output.copyWithCount(Math.max(output.getCount(), output.getMaxStackSize())));
        if (!fits) {
            say(mc, "gomacraft_utility.ae_grid_craft.no_room", output);
            return true;
        }
        return false;
    }

    /** 持ち物の枠の空きの合計に、{@code stack} が入るか(枠の選び方は {@link #inventorySlotFor} と同じ)。 */
    private static boolean roomFor(CraftingTermMenu menu, ItemStack stack) {
        int room = 0;
        for (Slot slot : menu.slots) {
            if (!isInventorySlot(slot, stack)) {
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

    private static boolean isInventorySlot(Slot slot, ItemStack stack) {
        return slot.container instanceof Inventory && slot.getContainerSlot() < Inventory.INVENTORY_SIZE
                && slot.mayPlace(stack);
    }

    /**
     * {@code stack} が丸ごと入る持ち物の枠(同じ品で空きのある枠を先に、無ければ空の枠。持ち物の中の番号の順)。無ければ
     * null。持ち物は手持ちの 36 枠(防具・左手は除く)で、置けない枠(AE2 が手に持った端末の枠に置く {@code DisabledSlot}
     * など)は除く。
     */
    private static Slot inventorySlotFor(CraftingTermMenu menu, ItemStack stack) {
        Slot empty = null;
        Slot merge = null;
        for (Slot slot : menu.slots) {
            if (!isInventorySlot(slot, stack)) {
                continue;
            }
            ItemStack in = slot.getItem();
            if (in.isEmpty()) {
                if (empty == null || slot.getContainerSlot() < empty.getContainerSlot()) {
                    empty = slot;
                }
            } else if (ItemStack.isSameItemSameComponents(in, stack)
                    && in.getCount() + stack.getCount() <= Math.min(slot.getMaxStackSize(stack), in.getMaxStackSize())) {
                if (merge == null || slot.getContainerSlot() < merge.getContainerSlot()) {
                    merge = slot;
                }
            }
        }
        return merge != null ? merge : empty;
    }

    private static void say(Minecraft mc, String translationKey, ItemStack item) {
        mc.player.displayClientMessage(Component.translatable(translationKey, item.getHoverName()), true);
    }
}
