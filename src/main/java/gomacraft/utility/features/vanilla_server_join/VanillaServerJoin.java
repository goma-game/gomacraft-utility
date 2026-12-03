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
 *   <li>開いた口(相手のサーバの Mod が名乗った口)でも、手元の Mod の側の不具合で custom payload を符号にできない・
 *       読めないときは、切断せずに捨てる(符号にできなかった口へは、その接続では以後送らない。#169。中身は
 *       {@code client/VanillaJoinPayloadFailures})。⚠ これは子の機能 {@code vanilla_server_join_send_guard}・
 *       {@code vanilla_server_join_read_guard} が持つ(当て先が NeoForge の版で変わって当て損ねても、この機能を巻き込まない
 *       ように分けた)。Fabric の Mod を
 *       NeoForge で動かす層の codec の差し替えが効かず、Servux を載せたサーバへ入ると、MiniHUD などの移植が送る通信で
 *       切れていた。vanilla の通信の失敗と、NeoForge のサーバとの接続では、これまでどおり切断する。</li>
 *   <li>Mod の物(Mod の item、Mod の data component を持つ物、中身に Mod の参照 —— Mod の potion・入れ物の中の
 *       Mod の物など —— を持つ物)をサーバへ送らない。クリエイティブの欄へ入れる操作は送らず、入れ物の操作は
 *       その物を空にして送る(サーバが正しい中身を送り返す)。相手はその番号を知らず、別の物に化けるか切断になる。</li>
 *   <li>同期される登録(エンチャント・ダメージの種類など、データで決まる登録)に、手元の Mod の jar の Mod の項目を足す
 *       (#150。中身は {@link ModRegistryFill})。相手は Mod の項目を送らないので、足さないと、Mod の項目を
 *       {@code getOrThrow} などで引く Mod が、入った直後の HUD・tick で落ちる(パックでは 50 を越える Mod がこの形で引く)。
 *       足すのはサーバの一覧の後ろだけで、サーバの項目の番号は動かさない。⚠ 補いは、失敗しても入る処理を止めない
 *       ({@code Features.guard} を通さず、足せなければ足さずに今までどおり読む。この機能を FAILED にしない)。
 *       サーバが送らなかった登録(Mod の項目だけで出来た登録)には、手元のタグも付ける(#164。中身は
 *       {@link ModRegistryTags})。</li>
 *   <li>クリエイティブのタブ 1 つの組み立てが投げた例外を受けて、そのタブは空にして続ける(#164。中身は
 *       {@code client/VanillaCreativeTabs})。Mod のタブは、素のサーバに無いデータを引いて投げることがあり、E を押した
 *       だけでクライアントごと落ちる。</li>
 *   <li>レシピ帳の設定を、素の種類(Mod が enum の拡張で足した種類を除く)の分だけ読む(#155。中身は
 *       {@link VanillaRecipeBook})。NeoForge の同じ絞りは手元のプレイヤーの接続を見るので、入った直後の読み取りで効かず、
 *       読みがずれて切断されることがある。Mod の種類のレシピ帳の設定も送らない。</li>
 *   <li>つないでいる間だけ、ブロックの状態の通し番号を素の並びで組み直し、切断・設定の段のやり直しで手元の並びへ戻す
 *       (#161。中身は {@code client/VanillaBlockStateIds}、並びの引き当ては {@link VanillaBlockStateOrder})。Mod が素の
 *       ブロックに性質や値を足すと手元の通し番号が素とずれ、地形が別のブロックに見える。あわせて、受け取ったタグの中身から
 *       同じ要素の重なりを除く({@link VanillaTags}。訳す層が新しい要素を在る要素に置き換えて重なり、タグを回す Mod が
 *       落ちる)。</li>
 * </ul>
 *
 * <p>⚠ 断りを通した接続には印を付け、送る前の絞りは印で動く。入った後に機能を切った・FAILED になったときも、
 * その接続が切れるまでは絞り続ける(止めると、Mod の通信が NeoForge の例外で呼び手ごと落ちる)。
 *
 * <p>⚠ 絞らない形: ほかに登録の参照を運ぶ送信(ビーコンの効果の選択など)は見ていない。Mod の値が乗れば、相手が
 * 読めずに切断する見込み(読み損ねはサーバの側で起き、クライアントの側の例外にはならない)。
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
