package gomacraft.utility.emirs;

import gomacraft.utility.settings.ClientSettings;

/**
 * EMI のアイテムを Refined Storage のネットワークから取り出す・作る機能({@link EmiRsFeatures#QUICK_CRAFT})の手元の設定
 * (#89)。AE2 の側({@code emiae.QuickCraftSettings})と節を分けた、同じ並びの項目(skip_confirm の意味は AE2 の側とは違う)。Minecraft に依らない。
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

    /** {@link #GRID_ACTION} の値: 材料を格子に並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから作り、持ち物へ入れる。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /**
     * 在庫も自動クラフトも無い品を作業台のレシピで扱うとき({@link EmiRsFeatures#GRID_CRAFT})、並べるだけか、作るところまで
     * するか(#108)。AE2・Integrated Terminals の側と同じ値・同じ既定(並べるだけ)。並べるだけは Shift + Alt でも 1 回分、
     * 並べて作るは Alt で 1 回分・Shift + Alt で 1 スタックまでを持ち物へ。
     */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiRsFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, java.util.List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private RsQuickCraftSettings() {
    }
}
