package gomacraft.utility.emiae.client;

import appeng.api.stacks.GenericStack;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import appeng.menu.me.items.CraftingTermMenu;
import appeng.menu.slot.CraftingTermSlot;
import com.mojang.blaze3d.platform.InputConstants;
import dev.emi.emi.EmiPort;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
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
 * 呼ばれない(AE2 19.2.18 の jar で確かめた)。履歴は画面の側のものなので、クリックの時点で、1 回のクリックで
 * 1 回足す(Shift クリックでまとめて作るのも 1 回のクリック)。サーバが取り出せたかは画面の側では分からないので、
 * 取り出せないと分かる形(手持ちへ取るのに、手持ちが別の品か一杯)だけは足さない。
 *
 * <p>レシピの引き方は AE2 の {@code CraftingTermSlot#findRecipe} と同じ: 端末が覚えている今のレシピが格子に合えば
 * それを、合わなければレシピの一覧から引く。同じ格子のまま何度もクリックするときは、前に引けた ID を使い回す
 * (引けなかったときは覚えない —— EMI の読み込み中に引いても、次のクリックで引き直す)。
 */
public final class CraftHistory {
    /** 前に引けた格子と、そのレシピの EMI の ID。端末を開き直したら捨てる。 */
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
        if (!acceptsIntoCarried(menu.getCarried(), output)) {
            return;
        }
        EmiRecipe recipe = recipeOf(term);
        if (recipe != null) {
            // 履歴の先頭が同じレシピなら、EMI は何もしない(続けてクリックしても保存し直さない)
            EmiSidebars.craft(recipe);
        }
    }

    /**
     * Alt + クリックで作業台のレシピを格子に並べたときに呼ぶ({@link GridCraft})。EMI の「+」で並べたとき
     * ({@code EmiRecipeFiller})と同じく、並べた時点で足す。並べた後の作る操作は画面のクリックを通らない
     * (AE2 の操作を直に送る)ので、{@link #onSlotClicked} とは重ならない。
     *
     * <p>レシピは EMI のレシピの一覧から引いたもの(EMI の ID で引き直したのと同じもの)なので、そのまま足す。
     * この機能が切・FAILED なら何もしない({@code guard} が毎回問う)。
     */
    static void onGridFilled(EmiRecipe recipe) {
        Features.guard(EmiAeFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
    }

    /**
     * サーバが取り出しを断らないか。AE2 の {@code AEBaseScreen#slotClicked} は、Shift(またはスペース)を押していれば
     * 持ち物へ({@code CRAFT_SHIFT}・{@code CRAFT_ALL})、押していなければ手持ちへ({@code CRAFT_ITEM}・{@code CRAFT_STACK})
     * 取る操作を送る。手持ちへ取るとき、{@code CraftingTermSlot#doClick} は手持ちに出力が入りきらなければ
     * ({@code simulateAdd} が余る —— 別の品か、一杯)何もしない。
     */
    private static boolean acceptsIntoCarried(ItemStack carried, ItemStack output) {
        if (carried.isEmpty() || Screen.hasShiftDown()
                || InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), InputConstants.KEY_SPACE)) {
            return true;
        }
        return ItemStack.isSameItemSameComponents(carried, output)
                && carried.getCount() + output.getCount() <= carried.getMaxStackSize();
    }

    private static EmiRecipe recipeOf(CraftingTermMenu term) {
        ResourceLocation id = recipeId(term);
        return id == null ? null : EmiApi.getRecipeManager().getRecipe(id);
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
        if (holder == null) {
            return null;
        }
        // EMI の CraftingResultSlotMixin と同じく、EMI がそのレシピに付けた ID で引く。EMI がまだレシピを
        // 読み込んでいなければ(ID が無い・EMI のレシピが無い)覚えずに返し、次のクリックで引き直す
        ResourceLocation id = EmiPort.getId(holder.value());
        if (id == null || EmiApi.getRecipeManager().getRecipe(id) == null) {
            return null;
        }
        lastMenu = term;
        lastInput = input;
        lastId = id;
        return id;
    }
}
