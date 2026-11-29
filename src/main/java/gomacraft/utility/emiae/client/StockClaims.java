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
 * 「+」を持つ品は AE2、持たない品だけ Refined Storage)。
 *
 * <ul>
 *   <li>AE2 の側は、閉じている間の数を描く前に {@link #otherTerminalOpen} を問い、ほかの仕組みの端末が開いていれば描かない。</li>
 *   <li>Refined Storage の側は、自分の端末が閉じているとき、品ごとに {@link #aeClaims} を問い、AE2 が描く品を飛ばす。</li>
 * </ul>
 */
public final class StockClaims {
    /** AE2 が今その品に数か印を描くか(描画の糸から呼ぶ)。 */
    @FunctionalInterface
    public interface Claim {
        boolean claims(EmiIngredient ingredient, long now);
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

    /** AE2 がその品に描くか(AE2 の機能が無い・切ってあるなら偽)。 */
    public static boolean aeClaims(EmiIngredient ingredient, long now) {
        Claim claim = aeClaim;
        return claim != null && claim.claims(ingredient, now);
    }
}
