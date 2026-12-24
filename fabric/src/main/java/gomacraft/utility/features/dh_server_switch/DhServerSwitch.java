package gomacraft.utility.features.dh_server_switch;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import gomacraft.utility.features.dh_server_switch.client.BeforeNewLevel;
import java.util.List;

/**
 * クライアント: プロキシの中でサーバを移るとき、前のサーバの Distant Horizons の遠景が移り先に混ざるのを防ぐ(#214)。理由と
 * 直し方は {@link DhLevelKeys}。
 *
 * <p>fabric 版: 側の見分け({@code FeatureContext})だけが forge 版と違う。
 */
public final class DhServerSwitch implements Feature {
    public static final String ID = "dh_server_switch";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("distanthorizons"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public void init(FeatureContext context) throws Exception {
        if (context.client()) {
            BeforeNewLevel.init(DhLevelKeys.find());
        }
    }
}
