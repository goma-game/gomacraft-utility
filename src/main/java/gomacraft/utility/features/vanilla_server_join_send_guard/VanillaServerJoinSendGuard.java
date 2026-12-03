package gomacraft.utility.features.vanilla_server_join_send_guard;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge でないサーバとの接続で、Mod の通信の口(custom payload)を符号にできなかったときに、切断せずにその口を
 * 捨てる(#169。範囲と理由は {@code vanilla_server_join/client/VanillaJoinPayloadFailures})。
 *
 * <p>{@code vanilla_server_join} の子の手当て。別の機能に分けたのは、当て先(vanilla の通信の層)が NeoForge の版で
 * 変わって当て損ねても、{@code vanilla_server_join} の本体(NeoForge でないサーバへ入る手当て)を巻き込んで FAILED に
 * しないため。働くのは {@code vanilla_server_join} が印を付けた接続だけなので、本体を切っていれば何もしない。
 * 切ると、符号にできない通信はこれまでどおり切断になる。クライアントだけの機能。
 */
public final class VanillaServerJoinSendGuard implements Feature {
    public static final String ID = "vanilla_server_join_send_guard";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
