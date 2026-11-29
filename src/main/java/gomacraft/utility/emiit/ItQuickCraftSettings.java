package gomacraft.utility.emiit;

import gomacraft.utility.settings.ClientSettings;

/**
 * EMI のアイテムを Integrated Terminals の端末から取り出す・作る機能({@link EmiItFeatures#QUICK_CRAFT})の手元の設定
 * (#94)。AE2・Refined Storage の側と同じ項目・同じ既定で、節だけを分ける。Minecraft に依らない。
 *
 * <p>確認の画面を飛ばす設定は持たない: Integrated Terminals は、計画の画面を経ずに作り始める口を端末の側に持たない
 * (計画の画面が足りない材料も見せる)。
 */
public final class ItQuickCraftSettings {
    /** Alt + クリック・Alt + Shift + クリックを使うか(既定は入)。切のあいだは、その操作を EMI へそのまま通す。 */
    public static final ClientSettings.Bool ALT_CLICK =
            new ClientSettings.Bool(EmiItFeatures.QUICK_CRAFT, "alt_click", true);

    private ItQuickCraftSettings() {
    }
}
