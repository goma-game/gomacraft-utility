package gomacraft.utility.features.dh_server_switch.client;

import gomacraft.utility.features.dh_server_switch.DhLevelKeys;

/** 新しい世界が見える直前に、DH に前のサーバの名札を忘れさせる({@link DhLevelKeys})。呼ぶのは {@code mixin/dh_server_switch}。 */
public final class BeforeNewLevel {
    private static DhLevelKeys keys;

    private BeforeNewLevel() {
    }

    public static void init(DhLevelKeys found) {
        keys = found;
    }

    public static void run() {
        keys.forget();
    }
}
