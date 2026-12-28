package gomacraft.utility.netlist;

import java.util.function.Supplier;
import net.minecraft.Util;

/**
 * サーバの側: 在庫の数の問い合わせの答えを組み立てる所の守り(#240)。仕組み(AE2・Refined Storage など)ごとに 1 つ持つ。
 *
 * <p>組み立ての途中で例外が出たら(倉庫のアドオンの不具合など)、その問いだけを「届かない」で返す。例外を
 * {@code Features.guard} まで届かせると、通信の機能ごと FAILED になり、全員の在庫の数が再起動まで消えるため。
 * 次の問いは、また初めから組み立てる。
 *
 * <p>閉じ込めるのは {@link RuntimeException} だけ({@link NetworkListServer} と同じ線)。Error は今までどおり
 * {@code Features.guard} が受けて機能を止める。
 *
 * <p>ログは {@link NetworkListServer.FailureLog}: 最初の 1 回は例外ごと、その後は間を空けて件数だけを書く(画面は
 * 1〜2 秒おきに問うので、そのたびに書かない)。
 */
public final class StockAnswers {
    private final NetworkListServer.FailureLog failures;

    /** @param name ログに出す仕組みの名前 */
    public StockAnswers(String name) {
        failures = new NetworkListServer.FailureLog(name + " の在庫数の問いに答えられない(その問いだけ「届かない」で返す)");
    }

    /** 答えを組み立てる。例外が出たら {@code unreachable} の答えを返す。 */
    public <R> R orUnreachable(Supplier<R> answer, Supplier<R> unreachable) {
        try {
            return answer.get();
        } catch (RuntimeException e) {
            failures.failed(e, Util.getMillis());
            return unreachable.get();
        }
    }
}
