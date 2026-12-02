package gomacraft.utility.features.vanilla_server_join;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge を積まないサーバ(バニラ・Paper など)へ、Mod の多いパックのクライアントのまま入れるようにする(#76)。
 *
 * <p>なぜ断られるか(NeoForge 21.1 の {@code NetworkRegistry#initializeOtherConnection} のクライアントの側):
 * 相手が NeoForge でないと分かった時点で、次の 3 つを確かめ、1 つでも当たれば切断する。
 * <ol>
 *   <li>optional でない通信の口(payload)を登録した Mod が在る(大きなパックでは、ほぼ必ず在る)。</li>
 *   <li>サーバへも送る拡張の enum(双方向の {@code NetworkedEnum}。{@code Rarity} など)を Mod が足している。</li>
 *   <li>Mod 独自の feature flag が在る。</li>
 * </ol>
 * NeoForge には、これを外す設定も、昔の {@code displayTest} に当たる仕組みも無い(1.20.5 以降は payload の
 * optional の印だけが決める)。
 *
 * <p>この機能がすること(どれも、相手が NeoForge でない接続のときだけ):
 * <ul>
 *   <li>上の 3 つの確かめを通す。相手のサーバはバニラの物しか知らず、Mod の通信の口は 1 つも開かない。</li>
 *   <li>開いていない口への送信は、NeoForge が例外を投げて呼び手(Mod)を落とすので、送らずに捨てる(1 行のログ)。</li>
 *   <li>クリエイティブの欄から Mod の物(Mod の item か、Mod の data component を持つ物)をサーバへ送らない。
 *       相手はその番号を知らず、別の物に化けるか切断になる。手元の欄には残るが、次の同期で消える。</li>
 * </ul>
 *
 * <p>⚠ Mod の要るサーバ(NeoForge のサーバ)へは、この機能は効かない: NeoForge のサーバは設定の段の始めに必ず
 * 問い合わせ({@code ModdedNetworkQueryPayload})を送り、接続はその時点で NeoForge の取り決めに切り替わる
 * (Mod の一覧の照合・レジストリの同期はいつもどおり)。プロキシの中でサーバを移るときも、設定の段のやり直しごとに
 * 接続の種類を決め直す。
 *
 * <p>⚠ 入れるだけで、Mod がそのサーバで動くようにはしない。Mod の画面・鍵の操作は、サーバの返事が無いまま何も
 * 起きないことがある。行き先はバニラの物だけでできたサーバ(ロビーなど)を想定する。
 */
public final class VanillaServerJoin implements Feature {
    public static final String ID = "vanilla_server_join";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
