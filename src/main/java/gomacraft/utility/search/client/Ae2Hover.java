package gomacraft.utility.search.client;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.RepoSlot;
import appeng.client.gui.me.patternaccess.PatternSlot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** AE2 の端末で、マウスの下の品から検索語を作る。 */
final class Ae2Hover {
    private Ae2Hover() {
    }

    /**
     * 端末の一覧・持ち物の枠の品を先に見て、無ければ EMI の一覧の品を見る。パターンアクセスターミナル(ExtendedAE の拡張版も
     * AE2 の {@link PatternSlot} を使う)のパターンは、パターンの主な出力の名前にする(パターンそのものの名前
     * 「エンコード済みパターン」では引けない)。
     *
     * @param modId true なら {@code @<名前空間>}(AE2 の Mod の検索)、false なら今の言語の表示名
     * @return 検索語(マウスの下に品が無ければ null)
     */
    static String hoveredSearchText(AbstractContainerScreen<?> screen, boolean modId) {
        AEKey key = hoveredKey(screen);
        if (key != null) {
            return modId ? "@" + key.getModId() : key.getDisplayName().getString();
        }
        if (ModList.get().isLoaded("emi")) {
            return EmiBridge.hoveredSearchText(modId);
        }
        return null;
    }

    /** 端末そのものの品の欄の枠か(AE2 の端末の一覧・パターンアクセスターミナルのパターン)。 */
    static boolean isTerminalListSlot(Slot slot) {
        return slot instanceof RepoSlot || slot instanceof PatternSlot;
    }

    private static AEKey hoveredKey(AbstractContainerScreen<?> screen) {
        if (screen instanceof MEStorageScreen<?> storage) {
            double[] mouse = Ae2SearchKey.mouse();
            var under = storage.getStackUnderMouse(mouse[0], mouse[1]);
            return under != null && under.stack() != null ? under.stack().what() : null;
        }
        Slot slot = screen.getSlotUnderMouse();
        if (slot == null || !slot.hasItem()) {
            return null;
        }
        ItemStack stack = slot.getItem();
        if (slot instanceof PatternSlot) {
            return patternOutput(stack);
        }
        return AEItemKey.of(stack);
    }

    /** パターンの主な出力(読めなければ null)。 */
    private static AEKey patternOutput(ItemStack pattern) {
        Minecraft minecraft = Minecraft.getInstance();
        if (pattern.isEmpty() || minecraft.level == null) {
            return null;
        }
        var details = PatternDetailsHelper.decodePattern(pattern, minecraft.level);
        if (details == null) {
            return null;
        }
        var output = details.getPrimaryOutput();
        return output == null ? null : output.what();
    }
}
