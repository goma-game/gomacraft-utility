package gomacraft.utility.emirs;

import gomacraft.utility.settings.ClientSettings;

/**
 * EMI のアイテムを Refined Storage のネットワークから取り出す・作る機能({@link EmiRsFeatures#QUICK_CRAFT})の手元の設定
 * (#89)。AE2 の側({@code emiae.QuickCraftSettings})と同じ項目・同じ既定で、節だけを分ける。Minecraft に依らない。
 */
public final class RsQuickCraftSettings {
    /** Alt + クリック・Alt + Shift + クリックを使うか(既定は入)。切のあいだは、その操作を EMI へそのまま通す。 */
    public static final ClientSettings.Bool ALT_CLICK =
            new ClientSettings.Bool(EmiRsFeatures.QUICK_CRAFT, "alt_click", true);

    /**
     * Alt + クリックで作るとき、自動クラフトの画面を飛ばして作り始めるか(既定は切)。材料が足りず始められなければ、
     * 自動クラフトの画面を開く(AE2 の側で計画の画面が残るのと同じ)。
     */
    public static final ClientSettings.Bool SKIP_CONFIRM =
            new ClientSettings.Bool(EmiRsFeatures.QUICK_CRAFT, "skip_confirm", false);

    private RsQuickCraftSettings() {
    }
}
