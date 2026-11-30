package gomacraft.utility.emiit;

import gomacraft.utility.settings.ClientSettings;
import java.util.List;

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

    /** {@link #GRID_ACTION} の値: 材料を格子に並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから作り、持ち物へ入れる。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /**
     * 在庫もクラフトの候補も無い品を作業台のレシピで扱うとき({@link EmiItFeatures#GRID_CRAFT})、並べるだけか、作る
     * ところまでするか(#106)。AE2 の側({@code emiae.QuickCraftSettings#GRID_ACTION})と同じ値・同じ既定(並べるだけ)。
     *
     * <ul>
     *   <li>並べるだけ: Alt + クリックも Shift + Alt + クリックも 1 回分を並べる(AE2 の側と同じ)。</li>
     *   <li>並べて作る: Alt + クリックは 1 回分、Shift + Alt + クリックは 1 スタック分を作って持ち物へ。持ち物に入りきらない
     *       ときは作らない。</li>
     * </ul>
     */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiItFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private ItQuickCraftSettings() {
    }
}
