package gomacraft.utility.emiae.client;

import dev.emi.emi.api.stack.EmiIngredient;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * EMI の一覧の同じ所へ在庫の数を描く仕組み(AE2 と Refined Storage)の描き分け(#89)。AE2 のクラスにも Refined Storage の
 * クラスにも依らない(どちらか片方だけのパックでも読める)。
 *
 * <p>決まり: 開いている端末の仕組みだけが描く。どちらの端末も閉じているときは、品ごとに AE2 の答えが先(AE2 が数か
 * 「+」を持つ品は AE2、持たない品だけ Refined Storage)。AE2 の答えがまだ来ていない品は、来るまでどちらも描かない
 * (先に Refined Storage の数が出て、答えが来たら AE2 の数へ替わる、のちらつきを出さない)。ただし、問い直しても返事が来ない
 * まま期限を 2 回過ぎた品は、答え済み(AE2 には数が無い)と数えて待ちを終える({@code RemoteStockCache#answered}。サーバの
 * 答える機能が止まった・品の鍵を読めないときに、待ちが終わらないように)。
 *
 * <ul>
 *   <li>AE2 の側は、閉じている間の数を描く前に {@link #otherTerminalOpen} を問い、ほかの仕組みの端末が開いていれば描かない。</li>
 *   <li>Refined Storage の側は、自分の端末が閉じているとき、品ごとに {@link #aeClaims} を問い、AE2 が描く品を飛ばす。</li>
 * </ul>
 */
public final class StockClaims {
    /** AE2 の、その品への答え。 */
    public enum Answer {
        /** AE2 が描く。 */
        AE,
        /** AE2 は描かない(ほかの仕組みが描いてよい)。 */
        NONE,
        /** AE2 の答えを待っている(どちらも描かない)。 */
        WAIT
    }

    /** AE2 が今その品に数か印を描くか(描画の糸から呼ぶ)。 */
    @FunctionalInterface
    public interface Claim {
        Answer claims(EmiIngredient ingredient, long now);
    }

    private static final List<BooleanSupplier> OTHER_TERMINALS = new CopyOnWriteArrayList<>();
    private static volatile Claim aeClaim;

    private StockClaims() {
    }

    /** AE2 以外の仕組みが、自分の端末が開いているかを名乗る(機能の初期化で 1 回)。 */
    public static void addOtherTerminal(BooleanSupplier open) {
        OTHER_TERMINALS.add(open);
    }

    /** AE2 以外の仕組みの端末が開いているか。 */
    public static boolean otherTerminalOpen() {
        for (BooleanSupplier open : OTHER_TERMINALS) {
            if (open.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }

    /** AE2 の側が、品ごとの答えを名乗る(機能の初期化で 1 回)。 */
    public static void setAeClaim(Claim claim) {
        aeClaim = claim;
    }

    /** AE2 のその品への答え(AE2 の機能が無い・切ってあるなら {@link Answer#NONE})。 */
    public static Answer aeClaims(EmiIngredient ingredient, long now) {
        Claim claim = aeClaim;
        return claim == null ? Answer.NONE : claim.claims(ingredient, now);
    }
}
