package gomacraft.utility.mixin.emi_ae_quick_craft;

import appeng.client.gui.me.crafting.CraftAmountScreen;
import appeng.client.gui.widgets.NumberEntryWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * AE2 の数の画面の入力欄(private)と、初めの数を入れ終えたか(private)を読む。確定せずに数の画面で止めるとき、
 * AE2 が初めの数を入れた後で、こちらの数を入れ直す(先に入れると、AE2 の初めの数で上書きされる)。
 */
@Mixin(CraftAmountScreen.class)
public interface CraftAmountScreenAccessor {
    @Accessor("amountToCraft")
    NumberEntryWidget gomacraftUtility$amountToCraft();

    @Accessor("amountInitialized")
    boolean gomacraftUtility$amountInitialized();
}
