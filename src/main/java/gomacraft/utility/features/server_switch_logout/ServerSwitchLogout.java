package gomacraft.utility.features.server_switch_logout;

import gomacraft.utility.feature.Feature;

/**
 * プロキシの中でサーバを移るとき(設定の段のやり直し)、NeoForge のログアウトの event を出す。
 *
 * <p>なぜ要るか: NeoForge のクライアントは、ログインの event({@code ClientPlayerNetworkEvent.LoggingIn})を
 * {@code ClientPacketListener#handleLogin} で出す。プロキシの中で移ると、移った先のサーバでもう一度 {@code handleLogin}
 * を通るので、ログインの event はサーバごとに出る。ところが、ログアウトの event({@code LoggingOut})は
 * {@code Minecraft#disconnect} だけが出し、移るとき({@code handleConfigurationStart})には出ない。だから Mod には
 * 「ログイン、ログイン、…」と届き、前のサーバについて覚えたこと(サーバ側に自分の Mod が在るか、など)を、ログアウトで
 * 捨てる Mod が捨てないまま次のサーバへ持ち込む。
 *
 * <p>確かめた例: Jade(1.21.1-NeoForge 15.10.6)は、サーバの Jade の知らせで「サーバに Jade が在る」の印を立て、
 * ログアウトでだけ下ろす。NeoForge のサーバで立った印のまま、版の違う Jade を積んだ NeoForge でないサーバへ移ると、
 * 相手の読めない要求を送り、サーバに切られる。
 *
 * <p>直し方: 移るときに、普通の切断と同じ順(ワールドを外す前)でログアウトの event を出す(中身は
 * {@code mixin/server_switch_logout})。移った先でログインの event が出るので、Mod には「ログイン、ログアウト、
 * ログイン」と対で届く。NeoForge 自身のログアウトの処理は、再起動の要る設定の値の作り置きを捨てるだけ(設定は外さない)。
 *
 * <p>⚠ 普通の切断と違い、接続は開いたまま。ログアウトの event で通信を送る Mod があれば、それは実際に送られる。
 * 切ると、これまでどおり移るときにログアウトの event を出さない。クライアントだけの機能。
 */
public final class ServerSwitchLogout implements Feature {
    public static final String ID = "server_switch_logout";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
