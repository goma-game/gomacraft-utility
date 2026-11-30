package gomacraft.utility.netlist;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 端末を開いていないときの「作れるもの」(#93)で、どのネットワークの在庫をどう数えるかの決まり(Minecraft に依らない。
 * 試験はここを見る)。数える網の選び方と、網どうしの数の合わせ方は、ここだけが持つ。
 *
 * <p>決まり(持ち主の決定): 持っている端末がつながる網を全部数える(AE2 も Refined Storage も、持ち物か Curios の欄の携帯の QIO の周波数と Occultism のストレージリモートの倉庫も、RFTools Storage のタブレットのスキャナーも。同じ網はサーバが 1 回だけ
 * 送る)。ただし足し合わせず、品ごとに、つながる網のうち一番多い数を採る。網どうしをストレージバス・インターフェース・
 * 橋渡しの Mod でつないでいると、ある網の在庫に別の網の中身が入っていて、足すと二重に数えるため。材料が別々の網に
 * 分かれているときに、作れるのに出ないことがあるのは受け入れる(数えすぎて「作れる」と出す誤りより軽い)。
 */
public final class NetworkLists {
    /**
     * 数の頭打ち(個)。作業台のレシピの 1 回分に足りる量: EMI の作業台のレシピは欄ごとに材料 1 個で、欄は 9 つまで
     * (作れるものの判定は 1 回分を引く —— {@code EmiPlayerInventory#canCraft(EmiRecipe)})。サーバも、この数で頭打ちに
     * してから送る(頭打ちの線をまたがない数の動きでは、一覧が変わらない)。
     */
    public static final long CAP = 9;

    private NetworkLists() {
    }

    /**
     * 数える在庫(品 → 数。{@link #CAP} で頭打ち)。使える一覧を持つ網が 1 つも無ければ null(手持ちだけで判定する)。
     *
     * @param sources 仕組みごとの一覧(AE2・Refined Storage)。使えない(古い・返事が来ない)一覧は数えない
     */
    public static <K> Map<K, Long> counted(List<NetworkListState<K>> sources, long now) {
        Map<K, Long> out = null;
        for (NetworkListState<K> source : sources) {
            if (!source.usable(now)) {
                continue;
            }
            for (Map<K, Long> network : source.networks()) {
                if (out == null) {
                    out = new HashMap<>();
                }
                for (Map.Entry<K, Long> e : network.entrySet()) {
                    long amount = Math.min(CAP, e.getValue());
                    if (amount > 0) {
                        out.merge(e.getKey(), amount, Math::max);
                    }
                }
            }
        }
        return out;
    }
}
