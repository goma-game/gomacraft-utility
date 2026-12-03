package gomacraft.utility.features.vanilla_server_join_read_guard;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge でないサーバから来た Mod の通信(custom payload)を読めなかったときに、切断せずにその 1 通を捨てる(#169。
 * 範囲と理由は {@code vanilla_server_join/client/VanillaJoinPayloadFailures})。
 *
 * <p>{@code vanilla_server_join} の子の手当て。別の機能に分けたのは、当て先(vanilla の custom payload の codec の
 * 無名のクラス)の名前と中身が NeoForge の版で変わって当て損ねても、{@code vanilla_server_join} の本体と送る側の手当て
 * ({@code vanilla_server_join_send_guard})を巻き込んで FAILED にしないため。切ると、読めない通信はこれまでどおり切断に
 * なる。クライアントだけの機能。
 */
public final class VanillaServerJoinReadGuard implements Feature {
    public static final String ID = "vanilla_server_join_read_guard";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
