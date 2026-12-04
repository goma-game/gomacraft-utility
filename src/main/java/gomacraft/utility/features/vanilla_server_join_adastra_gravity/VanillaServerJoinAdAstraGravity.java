package gomacraft.utility.features.vanilla_server_join_adastra_gravity;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * NeoForge でないサーバとつないでいる間、Ad Astra の重力を地球の値にする(地上で跳べない件)。
 *
 * <p>なぜ起きるか: Ad Astra(確かめた版: 1.21.1-1.16.26-neoforge)は {@code LivingEntity#travel} の入口に手当てを持ち、
 * 手元のプレイヤーの重力を、サーバが送る惑星のデータ({@code ClientData#getLocalData} の {@code gravity()}、地球を
 * 1.0 とする倍率)から取る。データが無いときの既定は {@code 9.807f}(地球を 1.0 とする倍率でなく、重力の加速度の
 * 値のまま)。Ad Astra を積まないサーバはこのデータを送らないので、手元は重力を 9.807 倍と見て、縦の速さを
 * {@code dy + 0.08 - 0.08 * 9.807} に書き換える。跳んだ tick の 0.42 は {@code -0.2846} になり、地面から離れない。
 *
 * <p>直し方: NeoForge でないサーバとつないでいる間は、手元の惑星のデータの有無によらず、地球のデータ(酸素あり・
 * 重力 1.0)を返す(中身は {@code mixin/vanilla_server_join_adastra_gravity})。データが在っても使わないのは、手元の
 * データ({@code ClientData} の static の field)を Ad Astra が消さないため: 前に Ad Astra を積んだサーバ(月など)に
 * 居たクライアントは、そのデータを持ったまま移ってくる。NeoForge のサーバとつないでいる間は、サーバが送ったデータを
 * そのまま使う(Ad Astra のサーバは tick ごとに送り直す)。
 *
 * <p>{@code vanilla_server_join} の子の手当て。別の機能に分けたのは、当て先(Ad Astra のクラス)が Ad Astra の版で
 * 変わって当て損ねても、ほかの手当てを巻き込んで FAILED にしないため。版の幅は確かめた 1.16 の系列だけ(外れれば
 * 止まるだけ)。切ると、これまでどおり跳べなくなる。クライアントだけの機能。
 */
public final class VanillaServerJoinAdAstraGravity implements Feature {
    public static final String ID = "vanilla_server_join_adastra_gravity";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("ad_astra", "[1.16.26,1.17)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
