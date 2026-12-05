package gomacraft.utility.features.server_switch_logout.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.server_switch_logout.ServerSwitchLogout;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.ClientHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** プロキシの中で移るときにログアウトの event を出す(理由は {@link ServerSwitchLogout})。 */
public final class SwitchLogout {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private SwitchLogout() {
    }

    /**
     * main の thread で、ワールドを外す前に呼ぶ。プレイヤーがまだ無ければ(ログインの前に移る形)何もしない。
     * Mod の listener の例外は投げ直す(呼び手の guard が受けて、この機能を FAILED にする)。
     */
    public static void fire() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        ClientHooks.firePlayerLogout(minecraft.gameMode, minecraft.player);
        LOGGER.info("gomacraft_utility: " + ServerSwitchLogout.ID + ": プロキシの中でサーバを移るので、ログアウトの event を出した");
    }
}
