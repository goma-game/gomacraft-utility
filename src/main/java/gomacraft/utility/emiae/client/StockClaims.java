package gomacraft.utility.emiae.client;

import dev.emi.emi.api.stack.EmiIngredient;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

/**
 * EMI の一覧の同じ所へ在庫の数を描く仕組み(AE2・Refined Storage・Mekanism の QIO など)の描き分け(#89・#121)。どの仕組みの
 * クラスにも依らない(どれか 1 つだけのパックでも読める)。
 *
 * <p>決まり:
 *
 * <ol>
 *   <li>開いている端末の仕組みだけが描く(開いている端末の写しは、その場の正しい数。閉じた間の数はサーバへ問うた少し古い数
 *       なので、開いている方を先にする)。</li>
 *   <li>どの端末も閉じているときは、品ごとに決まった順で先の仕組みの答えを採る: AE2 → Refined Storage → QIO → Occultism
 *       → RFTools Storage({@code ORDER_*}。仕組みごとに {@link #setClaim} で順の位置に名乗る登録の表)。先の仕組みが数か「+」を持つ品は、その
 *       仕組みが描き、持たない品だけを後の仕組みが描く。順は、自動クラフトの「+」を出せる仕組みを先に(AE2・Refined Storage
 *       は在庫が無くても「+」を出せる)、前からの順(AE2 → Refined Storage)はそのままにし、後から足す仕組みは足した順に
 *       後ろへ並べる。網どうしを橋渡しの Mod でつないでいると同じ品が両方に在るので、足さずに 1 つを採る。</li>
 *   <li>先の仕組みの答えがまだ来ていない品は、来るまで後の仕組みも描かない(先に後の仕組みの数が出て、答えが来たら替わる、
 *       のちらつきを出さない)。ただし、問い直しても返事が来ないまま期限を 2 回過ぎた品は、答え済み(数は無い)と数えて
 *       待ちを終える({@code RemoteStockCache#answered}。サーバの答える機能が止まった・品の鍵を読めないときに、待ちが
 *       終わらないように)。届く網が無いと答えた仕組み(端末を持っていない)は、すぐ答え済みになる。</li>
 * </ol>
 *
 * <ul>
 *   <li>AE2 の側は、閉じている間の数を描く前に {@link #otherTerminalOpen} を問い、ほかの仕組みの端末が開いていれば描かない。</li>
 *   <li>後の仕組みは、自分の端末が閉じているとき、品ごとに {@link #claimedBefore} を問い、先の仕組みが描く品を飛ばす
 *       (Refined Storage は前からの {@link #aeClaims} で同じことをしている)。</li>
 * </ul>
 */
public final class StockClaims {
    /** その品への、ある仕組みの答え。 */
    public enum Answer {
        /** その仕組みが描く(名前は AE2 だけだった頃のまま。後の仕組みにとっては「先の仕組みが描く」)。 */
        AE,
        /** その仕組みは描かない(後の仕組みが描いてよい)。 */
        NONE,
        /** その仕組みの答えを待っている(後の仕組みも描かない)。 */
        WAIT
    }

    /**
     * 閉じた間の順(小さいほど先)。仕組みを足すときは、ここに 1 行足して、その仕組みの初期化で {@link #setClaim} を呼ぶ
     * (間を空けてあるので、間にも足せる)。
     */
    public static final int ORDER_AE = 0;
    public static final int ORDER_RS = 10;
    public static final int ORDER_QIO = 20;
    public static final int ORDER_OCCULTISM = 30;
    public static final int ORDER_RFTOOLS = 40;

    /** その仕組みが今その品に数か印を描くか(描画の糸から呼ぶ)。 */
    @FunctionalInterface
    public interface Claim {
        Answer claims(EmiIngredient ingredient, long now);
    }

    private static final List<BooleanSupplier> OTHER_TERMINALS = new CopyOnWriteArrayList<>();
    private static final Map<Integer, Claim> CLAIMS = new ConcurrentSkipListMap<>();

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
        setClaim(ORDER_AE, claim);
    }

    /** 閉じた間に描く仕組みが、品ごとの答えを順の位置で名乗る(機能の初期化で 1 回)。 */
    public static void setClaim(int order, Claim claim) {
        CLAIMS.put(order, claim);
    }

    /** AE2 のその品への答え(AE2 の機能が無い・切ってあるなら {@link Answer#NONE})。 */
    public static Answer aeClaims(EmiIngredient ingredient, long now) {
        Claim claim = CLAIMS.get(ORDER_AE);
        return claim == null ? Answer.NONE : claim.claims(ingredient, now);
    }

    /**
     * {@code order} より先の仕組みの、その品への答え。どれかが描くなら {@link Answer#AE}、どれも描かないが答えを待つものが
     * 在れば {@link Answer#WAIT}、どれも描かないなら {@link Answer#NONE}。先の順から見て、描く仕組みが在ればそこで止める。
     */
    public static Answer claimedBefore(int order, EmiIngredient ingredient, long now) {
        Answer out = Answer.NONE;
        for (Map.Entry<Integer, Claim> e : CLAIMS.entrySet()) {
            if (e.getKey() >= order) {
                break;
            }
            Answer answer = e.getValue().claims(ingredient, now);
            if (answer == Answer.AE) {
                return Answer.AE;
            }
            if (answer == Answer.WAIT) {
                out = Answer.WAIT;
            }
        }
        return out;
    }
}
