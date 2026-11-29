package gomacraft.utility.emiae.client;

import appeng.api.stacks.GenericStack;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.me.items.CraftingTermMenu;
import appeng.menu.slot.CraftingTermSlot;
import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * AE2 のクラフトターミナルの出力の欄をクリックしたときに、そのレシピを EMI のクラフト履歴に足す。
 *
 * <p>EMI が履歴に足すのは、バニラの出力の欄({@code ResultSlot})から取り出したとき(EMI の
 * {@code CraftingResultSlotMixin}: 格子からレシピを引き、EMI のレシピの ID で引き直して {@code EmiSidebars.craft})と、
 * EMI の画面から材料を並べたときだけ。AE2 の出力の欄({@code CraftingTermSlot})は {@code ResultSlot} ではないので、
 * ここで同じことをする。
 *
 * <p>⚠ 当てる先は画面のクリック({@code AEBaseScreen#slotClicked})。AE2 の出力の欄の取り出し
 * ({@code CraftingTermSlot#doClick})はサーバでだけ走り(画面の側では {@code isRemote} で何もしない)、画面の側は
 * クリックを {@code InventoryActionPacket} にしてサーバへ送るだけなので、取り出しの処理に当てても画面の側では
 * 呼ばれない(AE2 19.2.18 の jar で確かめた)。履歴は画面の側のものなので、1 回のクリックで 1 回足す
 * (Shift クリックでまとめて作るのも 1 回のクリック)。
 *
 * <p>レシピの引き方は AE2 の {@code CraftingTermSlot#findRecipe} と同じ: 端末が覚えている今のレシピが格子に合えば
 * それを、合わなければレシピの一覧から引く。同じ格子のまま何度もクリックするときは、前に引いた ID を使い回す。
 */
public final class CraftHistory {
    /** 前に引いた格子と、そのレシピの EMI の ID(レシピが無ければ null)。端末を開き直したら捨てる。 */
    private static AEBaseMenu lastMenu;
    private static CraftingInput lastInput;
    private static ResourceLocation lastId;

    private CraftHistory() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiAeFeatures.CRAFT_HISTORY, CraftHistory::reset));
        Features.registry().onActiveChange(EmiAeFeatures.CRAFT_HISTORY, active -> reset());
    }

    private static void reset() {
        lastMenu = null;
        lastInput = null;
        lastId = null;
    }

    /**
     * {@code AEBaseScreen#slotClicked} の頭から呼ばれる(mixin)。AE2 がそのクリックを出力の欄の取り出し
     * ({@code CRAFT_*} の操作)としてサーバへ送るときだけ、履歴に足す。
     */
    public static void onSlotClicked(AEBaseMenu menu, Slot slot, ClickType clickType) {
        if (!(slot instanceof CraftingTermSlot) || !(menu instanceof CraftingTermMenu term)) {
            return;
        }
        ItemStack output = slot.getItem();
        if (output.isEmpty()) {
            // サーバの取り出しも、出力が空なら何もしない
            return;
        }
        // AE2 の slotClicked が送らずに返す形(出力の欄では起きないはずだが、AE2 と同じ順で見る)
        if (menu.isClientSideSlot(slot) || (clickType == ClickType.CLONE && GenericStack.isWrapped(output))) {
            return;
        }
        ResourceLocation id = recipeId(term);
        if (id == null) {
            return;
        }
        EmiRecipe recipe = EmiApi.getRecipeManager().getRecipe(id);
        if (recipe != null) {
            // 履歴の先頭が同じレシピなら、EMI は何もしない(続けてクリックしても保存し直さない)
            EmiSidebars.craft(recipe);
        }
    }

    private static ResourceLocation recipeId(CraftingTermMenu term) {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            return null;
        }
        // 格子は画面に出ている欄から読む(サーバから同期された中身。AE2 が格子の欄に付ける印 CRAFTING_GRID で引く)
        List<Slot> grid = term.getSlots(SlotSemantics.CRAFTING_GRID);
        if (grid.size() != 9) {
            return null;
        }
        List<ItemStack> items = new ArrayList<>(9);
        for (Slot gridSlot : grid) {
            items.add(gridSlot.getItem().copy());
        }
        CraftingInput input = CraftingInput.of(3, 3, items);
        if (term == lastMenu && input.equals(lastInput)) {
            return lastId;
        }
        RecipeHolder<CraftingRecipe> holder = term.getCurrentRecipe();
        if (holder == null || !holder.value().matches(input, level)) {
            holder = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElse(null);
        }
        ResourceLocation id = null;
        if (holder != null) {
            // EMI の CraftingResultSlotMixin と同じく、EMI がそのレシピに付けた ID で引く
            id = EmiPort.getId(holder.value());
            if (id == null) {
                id = holder.id();
            }
        }
        lastMenu = term;
        lastInput = input;
        lastId = id;
        return id;
    }
}
