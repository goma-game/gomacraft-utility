package gomacraft.utility.features.server_switch_channels;

import gomacraft.utility.feature.Feature;

/**
 * プロキシの中でサーバを移るとき(設定の段のやり直し)、前のサーバが名乗った通信の口の記録を消す。
 *
 * <p>なぜ要るか: NeoForge は、サーバが名乗った口({@code minecraft:register} と共通の口の名乗り)を接続の記録
 * ({@code ChannelAttributes} の ad-hoc と common)に足していき、{@code NetworkRegistry#hasChannel} はこの記録も見て
 * 「その口へ送れるか」を答える。記録は接続(netty の channel)に付いていて、プロキシの中で移っても消えない。だから
 * 前のサーバが名乗った口が、名乗っていない次のサーバでも「送れる」と答えられる。交渉の結果({@code PAYLOAD_SETUP})は
 * 設定の段ごとに書き直されるが、この 2 つの記録は書き直されない。
 *
 * <p>確かめた例: Servux を積んだ NeoForge でないサーバから NeoForge のサーバ(Servux なし)へ移ると、MiniHUD の移植が
 * {@code canSend}(Forgified Fabric API → {@code hasChannel})で「送れる」と見て {@code servux:structures} を送り、
 * Forgified Fabric API の仮の codec が符号にできずに切断される(相手が NeoForge のサーバなので、
 * {@code vanilla_server_join_send_guard} の捨てる範囲の外)。
 *
 * <p>直し方: 移るときに、新しいサーバの通信を読み始める前に、2 つの記録を null に差し替える(中身は
 * {@code mixin/server_switch_channels})。NeoForge は次に問われたときに空の記録を作り直し、新しいサーバの名乗りを足す。
 * 記録の集合は書き換えずに差し替える(ほかの thread が持っている古い集合を壊さない)。
 *
 * <p>切ると、これまでどおり前のサーバの記録が残る。クライアントだけの機能。
 */
public final class ServerSwitchChannels implements Feature {
    public static final String ID = "server_switch_channels";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
