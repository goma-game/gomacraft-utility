package gomacraft.utility.emirft;

import gomacraft.utility.settings.ClientSettings;
import java.util.List;

/** {@link EmiRftFeatures#GRID_CRAFT} の設定(ほかの端末の「並べるだけ / 並べて作る」と同じ選び方)。 */
public final class RftGridCraftSettings {
    /** {@link #GRID_ACTION} の値: レシピを格子に並べるだけ。 */
    public static final String GRID_ACTION_FILL = "fill";
    /** {@link #GRID_ACTION} の値: 並べてから、スキャナーの「作る」と同じ通信で 1 回分を作る。 */
    public static final String GRID_ACTION_CRAFT = "craft";

    /** 在庫に無い品を作業台のレシピで扱うとき、並べるだけか、作るところまでするか(既定は並べるだけ)。 */
    public static final ClientSettings.Choice GRID_ACTION = new ClientSettings.Choice(
            EmiRftFeatures.GRID_CRAFT, "action", GRID_ACTION_FILL, List.of(GRID_ACTION_FILL, GRID_ACTION_CRAFT));

    private RftGridCraftSettings() {
    }
}
