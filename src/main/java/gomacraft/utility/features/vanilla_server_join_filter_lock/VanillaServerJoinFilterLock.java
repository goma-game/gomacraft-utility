package gomacraft.utility.features.vanilla_server_join_filter_lock;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge でないサーバへ入る途中に、NeoForge の通信の絞りの入れ替えが 2 つの thread で重なって切断されるのを防ぐ(#208)。
 *
 * <p>何が起きるか(NeoForge 21.1): 設定の段で相手の名前(brand)を受けると、クライアントは
 * {@code NetworkRegistry#initializeOtherConnection} を、受けた通信の thread で 1 回、同じ packet を描画の thread で
 * 処理し直すときにもう 1 回呼ぶ。続けて来る feature flag の packet でも通信の thread で呼ぶ。どれも最後に
 * {@code NetworkFilters#injectIfNecessary} で「前の絞りを外す → 足す」を行い、この 2 手が重なると、同じ名前の絞りを
 * 2 つ足そうとして {@code IllegalArgumentException: Duplicate handler name: neoforge:vanilla_filter} で切断される。
 *
 * <p>直し方: 相手が NeoForge でない接続に限り、「外す → 足す」を接続ごとに 1 つずつ行う。行う中身と回数は変えない。
 *
 * <p>NeoForge の側の直しは「Fix vanilla connection initialization race」(26.2 に入った)。1.21.1 へ戻す変更
 * (「Backport to 1.21.1: …」)が入った版へ上げたら、この機能は要らなくなる。⚠ その変更は同じ所を作り替えるので、上げるときは
 * {@code vanilla_server_join} の当て先も見直す(確かめの 3 つが別のメソッドへ移る)。
 *
 * <p>{@code vanilla_server_join} の子の手当て。別の機能に分けたのは、当て先が NeoForge の版で変わって当て損ねても、本体を
 * 巻き込んで FAILED にしないため。切ると、これまでどおり稀に切断される。クライアントだけの機能。
 */
public final class VanillaServerJoinFilterLock implements Feature {
    public static final String ID = "vanilla_server_join_filter_lock";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
