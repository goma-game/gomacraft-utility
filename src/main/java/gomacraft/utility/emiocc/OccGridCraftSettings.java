package gomacraft.utility.emiocc;

import gomacraft.utility.settings.ClientSettings;
import java.util.List;

/**
 * Occultism の端末の格子に作業台のレシピの材料を並べる機能({@link EmiOccFeatures#GRID_CRAFT})の手元の設定(#124)。AE2・
 * Integrated Terminals・Refined Storage・Ars Nouveau の側と同じ項目・同じ既定で、節だけを分ける。Minecraft に依らない。
 */
public final class OccGridCraftSettings {
    /** {@link #GRID_ACTION} の値: 材料を格子に並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから作り、持ち物へ入れる。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /**
     * 端末に無い品を作業台のレシピで扱うとき、並べるだけか、作るところまでするか(既定は並べるだけ)。並べるだけは
     * Shift + Alt でも 1 回分、並べて作るは Alt で 1 回分・Shift + Alt で 1 スタックまでを持ち物へ。
     */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiOccFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private OccGridCraftSettings() {
    }
}
