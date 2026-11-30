package gomacraft.utility.emiae;

import gomacraft.utility.settings.ClientSettings;

/**
 * EMI の「作れるもの」にネットワークの在庫を数える機能({@link EmiAeFeatures#CRAFTABLES})の手元の設定。Minecraft に依らない
 * (設定の画面の訳の試験が、宣言した項目をここから読む)。
 */
public final class CraftablesSettings {
    /**
     * 端末を開いていないときも、今つながるワイヤレスの端末を持っていれば、その網の在庫を数えるか(#93。既定は入 —— 持ち主の
     * 決定)。サーバへの問いは、各仕組みの「端末の外でも在庫を表示」の通信の機能を通る(それを切ってあれば、その仕組みの網は
     * 数えない)。
     */
    public static final ClientSettings.Bool WIRELESS =
            new ClientSettings.Bool(EmiAeFeatures.CRAFTABLES, "wireless", true);

    private CraftablesSettings() {
    }
}
