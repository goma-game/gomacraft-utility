package gomacraft.utility.features.vanilla_server_join_map_read;

import gomacraft.utility.feature.Feature;

/**
 * NeoForge でないサーバから来た地図の通信({@code map_item_data})を、素の形で読む(#171。範囲と理由は
 * {@link VanillaMapPacketCodec})。
 *
 * <p>{@code vanilla_server_join} の子の手当て。別の機能に分けたのは、当て先(素の通信の一覧への地図の通信の codec の登録)が
 * Minecraft の版で変わって当て損ねても、{@code vanilla_server_join} の本体とほかの子の手当てを巻き込んで FAILED に
 * しないため。切ると、ほかの Mod が広げた形で読み、素のサーバからの地図の通信ではこれまでどおり切断になる。
 * クライアントだけの機能。
 */
public final class VanillaServerJoinMapRead implements Feature {
    public static final String ID = "vanilla_server_join_map_read";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
