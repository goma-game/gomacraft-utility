package gomacraft.utility.gridcraft.client;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiFavorite;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * 端末の格子に作業台のレシピの材料を並べる機能(Integrated Terminals・Refined Storage・Ars Nouveau。#106・#108)の共通の部品。
 * レシピの候補の選び方・持ち物の空きの数え方・知らせは、AE2 の側({@code emiae.client.GridCraft})と同じ。
 */
public final class GridCraftSupport {
    /** 1 回の操作で試すレシピの本数の上限(描画の糸で数えるので、レシピの多い品で止まらないように)。 */
    public static final int MAX_RECIPES = 32;

    private GridCraftSupport() {
    }

    /** 作業台の(EMI の作業台の欄の)レシピで、出来上がりの品が 1 つ在るか。 */
    public static boolean isCraftingRecipe(EmiRecipe recipe) {
        return recipe.getCategory().equals(VanillaEmiRecipeCategories.CRAFTING) && !recipe.getOutputs().isEmpty()
                && !recipe.getOutputs().get(0).getItemStack().isEmpty();
    }

    /**
     * 押したものから試すレシピを選ぶ(先頭から {@link #MAX_RECIPES} 本まで)。EMI の欄(クラフト履歴・お気に入りなど)の
     * レシピの項目は、先にその項目のレシピ(木の一括の項目は除く —— AE2 の側と同じ)。次に、出来上がりの品(成分まで同じ)
     * からレシピを探す。
     */
    public static List<EmiRecipe> candidates(EmiIngredient hovered, Predicate<EmiRecipe> usable) {
        List<EmiRecipe> out = new ArrayList<>();
        if (hovered instanceof EmiFavorite favorite && !(favorite instanceof EmiFavorite.Synthetic)
                && favorite.getRecipe() != null && usable.test(favorite.getRecipe())) {
            out.add(favorite.getRecipe());
        }
        List<EmiStack> stacks = hovered.getEmiStacks();
        if (stacks.size() != 1 || stacks.get(0).getItemStack().isEmpty()) {
            return out;
        }
        EmiStack wanted = stacks.get(0);
        for (EmiRecipe recipe : EmiApi.getRecipeManager().getRecipesByOutput(wanted)) {
            if (out.size() >= MAX_RECIPES) {
                break;
            }
            if (usable.test(recipe) && !out.contains(recipe) && ItemStack.isSameItemSameComponents(
                    recipe.getOutputs().get(0).getItemStack(), wanted.getItemStack())) {
                out.add(recipe);
            }
        }
        return out;
    }

    /** 持ち物(手持ちの 36 枠)の枠か。 */
    public static boolean isInventorySlot(Slot slot, ItemStack stack) {
        return slot.container instanceof Inventory && slot.getContainerSlot() < Inventory.INVENTORY_SIZE
                && slot.mayPlace(stack);
    }

    /** 出来上がりの品の 1 スタック分(数は最大のスタックの数。1 回分がそれより多ければ 1 回分)。 */
    public static ItemStack oneStack(ItemStack output) {
        return output.copyWithCount(Math.max(output.getCount(), output.getMaxStackSize()));
    }

    /** 持ち物の枠の空きの合計に、{@code stack} が入るか。 */
    public static boolean roomFor(AbstractContainerMenu menu, ItemStack stack) {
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

    /**
     * {@code stack} が丸ごと入る持ち物の枠(同じ品で空きのある枠を先に、無ければ空の枠。持ち物の中の番号の順)。無ければ null。
     */
    public static Slot inventorySlotFor(AbstractContainerMenu menu, ItemStack stack) {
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

    /** 知らせ(行動の欄)。{@code %s} は品の名前。 */
    public static void say(String translationKey, ItemStack item) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(Component.translatable(translationKey, item.getHoverName()), true);
        }
    }

    /**
     * Ctrl を押したままの操作を断る知らせ(並べられるレシピは在るが、Ctrl を押していると端末が自動クラフトの依頼として
     * 扱いうる・扱いが分かれるため、並べない)。
     */
    public static void sayCtrlHeld(ItemStack item) {
        say("gomacraft_utility.grid_craft.ctrl_held", item);
    }
}
