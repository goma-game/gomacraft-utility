package gomacraft.utility.emiae;

import gomacraft.utility.settings.ClientSettings;
import java.util.List;

/**
 * EMI のアイテムを取り出す・作る機能({@link EmiAeFeatures#QUICK_CRAFT})の手元の設定。Minecraft に依らない
 * (設定の画面の訳の試験が、宣言した項目をここから読む —— 画面のクラスの {@code QuickCraft} は KeyMapping を持つので読めない)。
 */
public final class QuickCraftSettings {
    /**
     * Alt + クリック・Alt + Shift + クリックを使うか(既定は入 —— 実機の確かめで一度切にしたが、持ち主が
     * 入に戻すと決めた。ファイルに書かれた値はそのまま使う)。切のあいだは、その操作を EMI へそのまま通す。パターンの無いアイテムを作業台のレシピで作る
     * のもこの操作からなので、切のあいだは動かない。中クリックはこの設定に依らない。
     */
    public static final ClientSettings.Bool ALT_CLICK =
            new ClientSettings.Bool(EmiAeFeatures.QUICK_CRAFT, "alt_click", true);

    /**
     * Alt + クリックで作るとき、数の画面も計画の画面も飛ばして一気に作るか(既定は切)。切のときは、数の画面を開き、
     * 1 個(Shift で 1 スタック)を入れて止める(入力欄の文字は選ばれていて、そのまま打ち替えて Enter で計画の画面へ進める)。
     */
    public static final ClientSettings.Bool SKIP_CONFIRM =
            new ClientSettings.Bool(EmiAeFeatures.QUICK_CRAFT, "skip_confirm", false);

    /** {@link #GRID_ACTION} の値: 材料をグリッドに並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから作り、持ち物へ入れる。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /**
     * パターンの無い品を作業台のレシピで扱うとき({@link EmiAeFeatures#GRID_CRAFT})、並べるだけか、作るところまでするか
     * (既定は並べるだけ —— 持ち主の決定)。
     *
     * <ul>
     *   <li>並べるだけ: Alt + クリックも Shift + Alt + クリックも 1 回分を並べる。AE2 の格子の詰め方は 1 つの枠に 1 個しか
     *       置かない(AE2 19.2.18 の jar で確かめた)ので、1 スタック分は並べられない。</li>
     *   <li>並べて作る: Alt + クリックは 1 回分、Shift + Alt + クリックは 1 スタック分を作って持ち物へ。持ち物に入りきらない
     *       ときは作らない(AE2 の Shift + クリックと同じ)。</li>
     * </ul>
     */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiAeFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private QuickCraftSettings() {
    }
}
