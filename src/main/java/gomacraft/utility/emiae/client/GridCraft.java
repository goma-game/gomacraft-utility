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
 *       {@code CraftingTermMenu#findMissingIngredients}。端末の手元の写しを読むだけ)。</li>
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
 *             持ち主の品まで動かしてしまう —— だから作らない)。</li>
 *       </ul>
 *   </li>
 * </ol>
 *
 * <p>⚠ EMI の手持ち・「作れるレシピ」は使わない。レシピは押したときに 1 回だけ引く。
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
            RecipeHolder<?> holder = recipe.getBackingRecipe();
            if (holder == null) {
                // 実体の無い(EMI が合成した)レシピは、AE2 へ渡す形を作れないので飛ばす
                continue;
            }
            Map<Integer, Ingredient> slots = EmiUseCraftingRecipeHandler.getGuiSlotToIngredientMap(holder.value());
            if (slots.isEmpty() || slots.keySet().stream().anyMatch(s -> s < 0 || s >= 9)) {
                continue;
            }
            if (menu.findMissingIngredients(slots).anyMissingOrCraftable()) {
                continue;
            }
            CraftingHelper.performTransfer(menu, holder.id(), holder.value(), false);
            CraftHistory.onGridFilled(recipe);
            // 前の操作の待ちは、どちらの動きでも捨てる(残すと、並べるだけの操作の後で前の操作が作ってしまう)
            pending = null;
            if (QuickCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(QuickCraftSettings.GRID_ACTION))) {
                Step step = Screen.hasShiftDown() ? Step.CRAFT_STACK : Step.CRAFT_ONE;
                pending = new Pending(menu, output.copy(), step, System.currentTimeMillis() + PENDING_MS);
            }
            return true;
        }
        return false;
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
            if (p.step() != Step.MOVE_TO_INVENTORY) {
                // 黙って止まらない: 枠は詰めたが出来上がりが出なかった(材料は枠に残る)
                say(mc, "gomacraft_utility.ae_grid_craft.timeout", p.output());
            }
            // カーソルへ作った品が届かなかった: サーバが作らなかったか、まだ届いていない(届いたらカーソルに残る)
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
            }
            // 置く枠が無くなった(届くまでの間に持ち物が埋まった): カーソルに残す(落とさない)
            return;
        }
        for (Slot slot : p.menu().slots) {
            if (!(slot instanceof CraftingTermSlot) || !ItemStack.isSameItemSameComponents(slot.getItem(), p.output())) {
                continue;
            }
            pending = null;
            if (p.step() == Step.CRAFT_STACK) {
                PacketDistributor.sendToServer(new InventoryActionPacket(InventoryAction.CRAFT_SHIFT, slot.index, 0));
                return;
            }
            ItemStack made = slot.getItem();
            if (!p.menu().getCarried().isEmpty()) {
                say(mc, "gomacraft_utility.ae_grid_craft.cursor_busy", made);
                return;
            }
            if (inventorySlotFor(p.menu(), made) == null) {
                say(mc, "gomacraft_utility.ae_grid_craft.no_room", made);
                return;
            }
            PacketDistributor.sendToServer(new InventoryActionPacket(InventoryAction.CRAFT_ITEM, slot.index, 0));
            pending = new Pending(p.menu(), made.copy(), Step.MOVE_TO_INVENTORY,
                    System.currentTimeMillis() + PENDING_MS);
            return;
        }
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
            if (!(slot.container instanceof Inventory) || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE
                    || !slot.mayPlace(stack)) {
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
