package gomacraft.utility.emirft.client;

import dev.emi.emi.api.recipe.EmiCraftingRecipe;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiSidebars;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emirft.RftGridCraftSettings;
import gomacraft.utility.emirft.net.RftStockPayloads;
import gomacraft.utility.gridcraft.client.GridCraftSupport;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import mcjty.lib.typed.TypedMap;
import mcjty.lib.varia.ItemStackList;
import mcjty.rftoolsstorage.compat.jei.PacketSendRecipe;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerContainer;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerTileEntity;
import mcjty.rftoolsstorage.setup.CommandHandler;
import mcjty.rftoolsstorage.setup.RFToolsStorageMessages;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;

/**
 * 在庫にも「作れる」にも無い品を、RFTools Storage のスキャナーの作業台の格子に、作業台のレシピで並べる(#132。
 * {@link RftQuickTake} の続き)。ほかの端末の側と同じく、設定 {@link RftGridCraftSettings#GRID_ACTION} が「並べて作る」なら、
 * 作るところまでする(既定は並べるだけ)。
 *
 * <p>スキャナーの作業台の格子は見本の格子で、品を動かさない(作るときに、スキャナーが倉庫と持ち物から材料を集める)。だから
 * ほかの端末のような材料の割り当ての判定({@code GridPool})と出来上がりの欄の取り出しは要らない。
 *
 * <ul>
 *   <li>並べるのは、RFTools 自身の JEI の転送の口が送る通信 {@code PacketSendRecipe}(10 枠: 0 が出来上がり、1〜9 が材料。
 *       サーバは見本の格子の枠へそのまま入れる —— {@code StorageScannerTileEntity#setGridContents}。RFTools Storage
 *       1.21-6.0.5 の jar で確かめた)。EMI の recipe handler はもう 1 つ登録しない(元から有る転送に重ねない)。</li>
 *   <li>枠ごとの見本の品は、材料の候補のうち、持ち物に在るか在庫数の答えに在るものを先に選ぶ(無ければ最初の候補)。</li>
 *   <li>「並べて作る」のときは、続けてスキャナーの作業台の「作る」ボタンと同じ命令({@code craftFromGrid})を送る(Alt で
 *       1 回分、Shift + Alt で 1 スタック分。材料が足りなければ RFTools が作らない)。サーバはどちらの通信も届いた順に主の糸へ
 *       回す({@code enqueueWork})ので、作るのは並べた後の格子のレシピ(作るレシピは、そのときの格子の枠から作る ——
 *       {@code CraftingGrid#getActiveRecipe})。並べた時点で、そのレシピを EMI の
 *       クラフト履歴に足す(機能 {@code emi_rft_craft_history})。</li>
 * </ul>
 *
 * <p>Ctrl を押している間は並べない(ほかの側と同じ扱い。知らせを出して止まる)。
 */
public final class RftGridCraft {
    private static final int GRID = 9;

    private RftGridCraft() {
    }

    public static void init() {
        Settings.client().register(RftGridCraftSettings.GRID_ACTION);
    }

    /** 作業台のレシピで並べられれば、格子へ送って(または断って)true。並べられなければ何もせず false。 */
    static boolean tryStart(StorageScannerContainer menu, StorageScannerTileEntity scanner, EmiIngredient hovered) {
        List<EmiRecipe> candidates = GridCraftSupport.candidates(hovered, RftGridCraft::usable);
        for (EmiRecipe recipe : candidates) {
            List<ItemStack> chosen = choose(recipe);
            if (chosen == null) {
                continue;
            }
            ItemStack output = recipe.getOutputs().get(0).getItemStack();
            if (Screen.hasControlDown()) {
                GridCraftSupport.sayCtrlHeld(output);
                return true;
            }
            var level = Minecraft.getInstance().level;
            if (level == null || !level.dimension().equals(scanner.getDimension())) {
                // 別の次元のスキャナー(タブレットで開いた画面): RFTools の格子を埋める通信は、その人の居る次元の同じ位置を
                // 引く(PacketSendRecipe#handle)ので届かず、「並べて作る」だけが前の格子のレシピで作ってしまう。だから断る
                GridCraftSupport.say("gomacraft_utility.rft_grid_craft.other_dimension", output);
                return true;
            }
            fill(scanner, recipe, chosen, output);
            return true;
        }
        return false;
    }

    private static boolean usable(EmiRecipe recipe) {
        return recipe instanceof EmiCraftingRecipe && GridCraftSupport.isCraftingRecipe(recipe)
                && recipe.getInputs().size() <= GRID;
    }

    /** 枠ごとの見本の品(EMI の並び = 格子の枠の順。材料の要らない枠は空)。品で表せない材料が在れば null。 */
    private static List<ItemStack> choose(EmiRecipe recipe) {
        long now = Util.getMillis();
        List<ItemStack> out = new ArrayList<>(GRID);
        for (EmiIngredient ingredient : recipe.getInputs()) {
            if (ingredient.isEmpty()) {
                out.add(ItemStack.EMPTY);
                continue;
            }
            ItemStack first = ItemStack.EMPTY;
            ItemStack held = ItemStack.EMPTY;
            for (EmiStack alternative : ingredient.getEmiStacks()) {
                ItemStack stack = alternative.getItemStack();
                if (stack.isEmpty()) {
                    continue;
                }
                if (first.isEmpty()) {
                    first = stack.copyWithCount(1);
                }
                if (have(stack, now)) {
                    held = stack.copyWithCount(1);
                    break;
                }
            }
            if (first.isEmpty()) {
                // 品で表せない材料(液体など)の枠は、作業台の格子では埋められない
                return null;
            }
            out.add(held.isEmpty() ? first : held);
        }
        return out;
    }

    /** 持ち物に在るか、在庫数の答えで在ると分かっているか。 */
    private static boolean have(ItemStack stack, long now) {
        var player = Minecraft.getInstance().player;
        if (player != null) {
            for (ItemStack item : player.getInventory().items) {
                if (ItemStack.isSameItemSameComponents(item, stack)) {
                    return true;
                }
            }
        }
        RftStockPayloads.Key key = RftStockPayloads.Key.of(stack);
        StockIndex.Stock stock = key == null || !RftRemoteStock.answered(key, now) ? null : RftRemoteStock.get(key, now);
        return stock != null && stock.stored() > 0;
    }

    private static void fill(StorageScannerTileEntity scanner, EmiRecipe recipe, List<ItemStack> chosen, ItemStack output) {
        ItemStackList stacks = ItemStackList.create(GRID + 1);
        stacks.set(0, output.copy());
        for (int i = 0; i < chosen.size() && i < GRID; i++) {
            stacks.set(i + 1, chosen.get(i));
        }
        // JEI の転送の口と同じ宛先(画面が持つスキャナーの位置。タブレットの画面は RFTools が手の品で見分ける)
        RFToolsStorageMessages.sendToServer(PacketSendRecipe.create(stacks, scanner.getCraftingGridContainerPos()));
        Features.guard(EmiRftFeatures.CRAFT_HISTORY, () -> EmiSidebars.craft(recipe));
        if (RftGridCraftSettings.GRID_ACTION_CRAFT.equals(Settings.client().get(RftGridCraftSettings.GRID_ACTION))) {
            // スキャナーの作業台の「作る」ボタン(1 回分)・「*」ボタン(1 スタック)と同じ命令
            int count = Screen.hasShiftDown() ? -1 : 1;
            RFToolsStorageMessages.sendToServer(CommandHandler.CMD_CRAFT_FROM_GRID, TypedMap.builder()
                    .put(CommandHandler.PARAM_COUNT, count)
                    .put(CommandHandler.PARAM_TEST, false)
                    .put(CommandHandler.PARAM_POS, scanner.getCraftingGridContainerPos())
                    .put(CommandHandler.PARAM_DIMENSION, scanner.getDimension()));
        }
    }
}
