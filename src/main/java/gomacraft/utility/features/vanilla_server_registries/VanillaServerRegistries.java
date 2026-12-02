package gomacraft.utility.features.vanilla_server_registries;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge でないサーバとの接続で、同期される登録(エンチャント・ダメージの種類など、データで決まる登録)に、
 * クライアントが Mod の jar に持っている Mod の項目を足す(#150)。
 *
 * <p>なぜ要るか: この登録の項目は、クライアントがサーバから受け取る。NeoForge のサーバ(同じパック)なら Mod の項目も
 * 届くが、素のサーバ({@code vanilla_server_join} で入るサーバ)は Mod の項目を持たないので、クライアントの登録に Mod の
 * 項目が 1 つも無い。Mod の項目を「無ければ投げる」形({@code getOrThrow} など)で引く Mod は、入った直後の HUD・
 * ツールチップ・tick で落ちる。パックでは 50 を越える Mod がこの形で引くので、落ちる所ごとに受ける直し方は取らない。
 *
 * <p>足し方(中身は {@link ModRegistryFill}): サーバの送った一覧の後ろに、手元の Mod の項目を「中身を手元から読む項目」
 * として足し、バニラの読み込み({@code RegistryDataLoader} の network の読み込み)にそのまま読ませる。NeoForge のサーバとの
 * 接続でも、Mod の項目はこの道(既知のパックの項目を手元のデータから読む)で手元の jar から読まれている。
 *
 * <p>⚠ 効くのは、相手が NeoForge でないと決まった接続(NeoForge の問い合わせが来なかった接続)でだけ。NeoForge の
 * サーバへの接続は何も変わらない。{@code vanilla_server_join} と機能を分けたのは、こちらの mixin が当て損ねても、
 * 入る機能まで止めないため。
 */
public final class VanillaServerRegistries implements Feature {
    public static final String ID = "vanilla_server_registries";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
