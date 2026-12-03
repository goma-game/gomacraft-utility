package gomacraft.utility.features.emi_search_tooltip_cache;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * EMI の検索の焼き付けで作るツールチップの文を作り置き、次の起動・次のログインで読み直す(#75。段 3「重さ」)。
 *
 * <p>なぜ: EMI はサーバに入るたび(タグとレシピを受け取るたび)に、全部の品のツールチップの文を作って検索の木に入れる
 * ({@code EmiSearch.bake})。測ると、焼き付けの大半が品ごとのツールチップの文の作り({@code ItemEmiStack.getTooltipText})だった
 * (測りの数は #75)。配る仕組みで中身(Mod の組・言語・資源のパック)が決まり、次の配布の版まで変わらないので、前回の文を
 * 読み直せば、EMI が使えるようになるまでが縮む。
 *
 * <p>形(中身は {@code client.TooltipCacheClient}、保存の形は {@link TooltipStore}、文の取り出しは {@link TooltipLines}):
 * <ul>
 *   <li>差し込みは焼き付けの中の {@code getTooltipText()} の呼び出し 1 か所だけ。表示のツールチップ・名前と Mod 名の索引・
 *       別名・焼き付けていない品の検索({@code matchesUnbaked})には触らない。</li>
 *   <li>鍵(Mod の組と jar・言語と訳の中身・資源のパックとそのファイル・サーバかワールド・同期された登録の中身とタグとレシピの id・
 *       保存の形の版)が 1 つでも違えば、作り置きを使わずに作り直す。品ごとの鍵は品の id と components(SNBT)。components を
 *       書き出せない品は作り置きにしない。</li>
 *   <li>鍵だけでは文の入力を全部は押さえられない(設定のファイル・KubeJS のスクリプト・Mod が独自に同期するデータ・遊んでいる間の
 *       状態)。だから作り置きを使った回は、EMI の読み込みが終わった後に裏の低い優先度のスレッドで文を作り直して突き合わせ、
 *       違えば検索の木のツールチップの部分を作り直して差し替え、保存も書き直す。違った品は「不安定」の印を付けて、以後は作り置きに
 *       しない(数が多ければ、鍵に無い何かが変わったとみて、印を付けずに全部を書き直す)。</li>
 *   <li>Shift・Ctrl・Alt を押していたかもしれない間に作った品の文は保存しない(押している間だけ文を足す Mod がある)。既定のキーでは
 *       Ctrl が走る・Shift がしゃがむなので、回ごとではなく品ごとに外す。突き合わせでは、キーが離れてから作り直す。</li>
 *   <li>突き合わせは、ワールドから抜けた・EMI が読み込み直し始めた・機能を止めたら、何も変えずにやめ、warn を出す。待ちは
 *       時間では切らない。作り置きを渡す前に「突き合わせの済んでいない印」を置き、突き合わせが最後まで走ったら消す。印が残った
 *       回の保存は、次の回で信用せずに作り直す。</li>
 *   <li>保存は {@code <ゲームのフォルダ>/gomacraft_utility/emi_search_cache/} に、鍵ごとに 1 つ(#148。サーバを移るたびに
 *       1 つの保存を上書きして、戻ったときに外れていた)。使った新しい順に {@link TooltipStore#MAX_SLOTS} 個まで残す。
 *       読めない・形が違う・壊れているときは捨てて普通に作る。</li>
 *   <li>NeoForge でないサーバ(ロビーなど)との接続でも使う。保存は別のフォルダ({@link TooltipStore#otherDir})に
 *       {@link TooltipStore#MAX_OTHER_SLOTS} 個だけ置き、Mod のサーバの保存の数には入れない(押し出さないため)。ログの行の
 *       {@code [ ]} の中で、どちらの枠かが分かる。</li>
 * </ul>
 *
 * <p>既定は入: 外れたときに起きるのは「ツールチップの文での検索が、裏の突き合わせが済むまで前回の文で当たる」ことだけで、
 * 表示は変えず、突き合わせが自分で直す。突き合わせが最後まで走らなかった回の後は作り直す。例外は機能の FAILED に落ち、
 * EMI はいつもどおり文を作る。
 *
 * <p>クライアントだけの機能。EMI の中のクラス({@code EmiSearch}・{@code EmiReloadManager})に当てるので、EMI の系列で切る。
 */
public final class EmiSearchTooltipCache implements Feature {
    public static final String ID = "emi_search_tooltip_cache";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public void init(FeatureContext context) {
        gomacraft.utility.features.emi_search_tooltip_cache.client.TooltipCacheClient.init();
    }

    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("emi", "[1.1,1.2)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
