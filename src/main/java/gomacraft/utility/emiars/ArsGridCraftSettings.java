package gomacraft.utility.emiars;

import gomacraft.utility.settings.ClientSettings;
import java.util.List;

/**
 * 書見台の格子に作業台のレシピの材料を並べる機能({@link EmiArsFeatures#GRID_CRAFT})の手元の設定(#108)。AE2・
 * Integrated Terminals・Refined Storage の側と同じ項目・同じ既定で、節だけを分ける。Minecraft に依らない。
 */
public final class ArsGridCraftSettings {
    /** {@link #GRID_ACTION} の値: 材料を格子に並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから作り、持ち物へ入れる。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /**
     * 書見台に無い品を作業台のレシピで扱うとき、並べるだけか、作るところまでするか(既定は並べるだけ)。並べるだけは
     * Shift + Alt でも 1 回分、並べて作るは Alt で 1 回分・Shift + Alt で 1 スタックまでを持ち物へ。
     */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiArsFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private ArsGridCraftSettings() {
    }
}
