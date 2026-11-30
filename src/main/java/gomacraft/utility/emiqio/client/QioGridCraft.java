package gomacraft.utility.emiqio.client;

import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.handler.EmiCraftContext;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.emiqio.QioGridCraftSettings;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.gridcraft.client.ResultClickCraft;
import gomacraft.utility.settings.Settings;
import java.util.List;
import mekanism.client.recipe_viewer.emi.transfer.EmiQIOCraftingTransferHandler;
import mekanism.common.inventory.container.QIOItemViewerContainer;
import mekanism.common.inventory.container.slot.VirtualInventoryContainerSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * QIO に無い品を、QIO の画面の選んでいる作業台の窓へ、作業台のレシピの材料で並べる(#121。{@link QioQuickTake} の続き)。
 * RS・Integrated Terminals・Ars Nouveau の側と同じ動きで、設定 {@link QioGridCraftSettings#GRID_ACTION} が「並べて作る」なら、
 * 作って持ち物へ入れるところまでする(既定は並べるだけ)。
 *
 * <ol>
 *   <li>並べる中身は、Mekanism 自身の EMI の転送({@code EmiQIOCraftingTransferHandler}。EMI のレシピの「+」が呼ぶもの)に
 *       任せる。材料が足りるか({@code canCraft}。持ち物と QIO の写しで数える)を見て、足りるレシピで {@code craft} を呼ぶ。
 *       中で Mekanism 自身の通信 {@code PacketQIOFillCraftingWindow} を送る(Mekanism 10.7.19 の jar で確かめた)。この Mod は
 *       材料の割り当てを持たない(Mekanism の割り当てと、ずれないように)。</li>
 *   <li>並べる先は、画面の写しが選んでいる窓({@code getSelectedCraftingGrid}。画面で開いている作業台の窓)。開いていなければ、
 *       QIO に無いことと、窓を開けば並べられることを知らせて止める。</li>
 *   <li>詰めた時点で、そのレシピを EMI のクラフト履歴に足す(機能 {@code emi_qio_craft_history})。</li>
 *   <li>「並べて作る」のときだけ、出来上がりの欄に品が出たら {@link ResultClickCraft} で作る。</li>
 * </ol>
 *
 * <p>Ctrl を押している間は並べない(ほかの側と同じ扱い。知らせを出して止まる)。
 *
 * <p>既知の差: Mekanism の {@code craft} は、終わりに今の画面を開き直す({@code Minecraft#setScreen}。EMI のレシピの画面から
 * 呼ばれる前提の作り)。EMI の「作れるもの」の欄から「+」で並べたときと同じ動きで、QIO の画面はそのまま残る。
 */
public final class QioGridCraft {
    private static final ResultClickCraft CRAFT = new ResultClickCraft();
    /** Mekanism の EMI の転送(状態を持たない。EMI が登録したものと同じ型の、別の実体)。 */
    private static final EmiQIOCraftingTransferHandler<QIOItemViewerContainer> HANDLER =
            new EmiQIOCraftingTransferHandler<>();
    /** 作業台の窓の出来上がりの欄の番号(窓ごとに入力の 0〜8 と出来上がりの 9)。 */
    private static final int OUTPUT_SLOT = 9;

    private QioGridCraft() {
    }

    public static void init() {
        Settings.client().register(QioGridCraftSettings.GRID_ACTION);
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(EmiQioFeatures.GRID_CRAFT, CRAFT::tick));
        Features.registry().onActiveChange(EmiQioFeatures.GRID_CRAFT, active -> CRAFT.reset());
    }

    /** 作った 1 回分を持ち物へ移している途中なら、知らせて true({@link QioQuickTake} の操作の頭から呼ぶ)。 */
    static boolean refuseWhileMoving() {
        return CRAFT.refuseWhileMoving();
    }

    /** 詰めと出来上がりの待ちを捨てる({@link QioQuickTake} が別の操作を始めるとき)。 */
    static void cancelPending() {
        CRAFT.cancelPending();
    }

    /** 作業台のレシピで並べられれば、窓を詰めて(または断って)true。並べられなければ何もせず false。 */
    @SuppressWarnings("unchecked")
    static boolean tryStart(QIOItemViewerContainer menu, EmiIngredient hovered) {
        if (!(Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> raw) || raw.getMenu() != menu) {
            return false;
        }
        AbstractContainerScreen<QIOItemViewerContainer> screen = (AbstractContainerScreen<QIOItemViewerContainer>) raw;
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, QioGridCraft::usable);
        if (candidates.isEmpty()) {
            return false;
        }
        byte window = menu.getSelectedCraftingGrid();
        VirtualInventoryContainerSlot result = window < 0 ? null : menu.getCraftingWindowSlot(window, OUTPUT_SLOT);
        if (result == null) {
            // 作業台の窓を開いていない(並べる先が無く、Mekanism の転送も材料を数えない)。Ctrl なら Ctrl の知らせを先に。
            // そうでなければ、QIO に無いことと、窓を開けば並べられることの両方を知らせる
            ItemStack first = candidates.get(0).getOutputs().get(0).getItemStack();
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(first);
            } else {
                GridCraftSupport.say("gomacraft_utility.qio_grid_craft.no_window", first);
            }
            return true;
        }
        EmiCraftContext<QIOItemViewerContainer> context = new EmiCraftContext<>(screen, HANDLER.getInventory(screen),
                EmiCraftContext.Type.FILL_BUTTON, EmiCraftContext.Destination.NONE, 1);
        for (EmiRecipe recipe : candidates) {
            if (!HANDLER.canCraft(recipe, context)) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(output);
                return true;
            }
            if (fill(menu, recipe, context, result, output)) {
                return true;
            }
            // Mekanism の転送が断った(材料の数えの行き違いなど): 次の候補へ
        }
        return false;
    }

    /** 並べる候補のレシピ(RS・Ars の側と同じ絞りに、Mekanism の転送が扱うかを足す。出力の無いレシピは外す)。 */
    private static boolean usable(EmiRecipe recipe) {
        return GridCraftSupport.isCraftingRecipe(recipe) && recipe.getInputs().size() <= 9
                && !recipe.getOutputs().isEmpty() && HANDLER.supportsRecipe(recipe);
    }

    private static boolean fill(QIOItemViewerContainer menu, EmiRecipe recipe,
            EmiCraftContext<QIOItemViewerContainer> context, VirtualInventoryContainerSlot result, ItemStack output) {
        boolean craft = QioGridCraftSettings.GRID_ACTION_CRAFT.equals(
                Settings.client().get(QioGridCraftSettings.GRID_ACTION));
        if (craft && CRAFT.refuse(menu, output)) {
            return true;
        }
        if (!HANDLER.craft(recipe, context)) {
            return false;
        }
        Features.guard(EmiQioFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        CRAFT.reset();
        if (craft) {
            CRAFT.start(menu, result, output);
        }
        return true;
    }
}
