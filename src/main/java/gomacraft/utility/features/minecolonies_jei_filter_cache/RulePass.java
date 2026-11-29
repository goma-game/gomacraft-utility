package gomacraft.utility.features.minecolonies_jei_filter_cache;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * 1 回の受け取り(MineColonies の JEI の plugin の {@code onRecipesLoaded} 1 回)の間だけ持つ、タグの規則の答えの
 * 覚え(Minecraft に依らない。理由は {@link MinecoloniesJeiFilterCache})。
 *
 * <p>受け取りを開いたスレッドの上でだけ効く。答えは「規則の種類・職の名前・品」ごとに 1 回だけ元の規則に問い、
 * 2 回目からは覚えを返す。閉じたら覚えは捨て、その後に呼ばれた規則は元の規則をそのまま問う(受け取りをまたいで
 * 古い答えを使わない)。開いているのは同時に 1 つだけ(別のスレッドが開いている間に開こうとしたら、開かない)。
 */
public final class RulePass {
    /** 規則の種類。MineColonies の規則ごとに、同じ職の名前でも答えが違う。 */
    public enum Kind {
        /** 材料の規則(職の「do」の規則を含めない)。 */
        INGREDIENT,
        /** 材料の規則(職の「do」の規則を含める)。 */
        INGREDIENT_WITH_DO,
        /** できる品の規則。 */
        PRODUCT
    }

    private static final Object LOCK = new Object();
    private static volatile RulePass current;

    private final Thread owner;
    private volatile boolean open = true;
    private final Map<Kind, Map<String, Map<Object, Optional<Boolean>>>> answers = new java.util.EnumMap<>(Kind.class);

    private RulePass(Thread owner) {
        this.owner = owner;
    }

    /**
     * 今のスレッドで受け取りを開く。
     *
     * @return 開いた覚え。もう開いている(同じスレッドで入れ子に呼ばれた・別のスレッドが開いている)ときは null
     *     (閉じるのは開いた側だけ)
     */
    public static RulePass open() {
        synchronized (LOCK) {
            if (current != null) {
                return null;
            }
            RulePass pass = new RulePass(Thread.currentThread());
            current = pass;
            return pass;
        }
    }

    /** 受け取りを閉じて覚えを捨てる。null は何もしない。 */
    public static void close(RulePass pass) {
        if (pass == null) {
            return;
        }
        synchronized (LOCK) {
            pass.open = false;
            pass.answers.clear();
            if (current == pass) {
                current = null;
            }
        }
    }

    /** 今のスレッドで開いている受け取り(無ければ null)。 */
    static RulePass active() {
        RulePass pass = current;
        return pass != null && pass.isActiveHere() ? pass : null;
    }

    private boolean isActiveHere() {
        return open && owner == Thread.currentThread();
    }

    /**
     * 規則を、今のスレッドの受け取りの間だけ覚える形に包む。
     *
     * @param kind     規則の種類
     * @param job      職の名前(元の規則に渡したもの)
     * @param key      入力から、答えを決める鍵(品)を引く
     * @param original 元の規則
     * @return 包んだ規則。今のスレッドで受け取りが開いていないときは null(元の規則をそのまま使う)
     */
    public static <S> Function<S, Optional<Boolean>> memoize(
            Kind kind, String job, Function<S, Object> key, Function<S, Optional<Boolean>> original) {
        RulePass pass = active();
        if (pass == null) {
            return null;
        }
        Map<Object, Optional<Boolean>> table =
                pass.answers.computeIfAbsent(kind, k -> new HashMap<>()).computeIfAbsent(job, j -> new IdentityHashMap<>());
        return input -> {
            // 包んだ規則が受け取りの外(閉じた後・別のスレッド)で呼ばれたら、元の規則をそのまま問う
            if (!pass.isActiveHere()) {
                return original.apply(input);
            }
            Object k = key.apply(input);
            Optional<Boolean> answer = table.get(k);
            if (answer == null) {
                // 元の規則が例外を投げたら、覚えずにそのまま投げる
                answer = original.apply(input);
                if (answer != null) {
                    table.put(k, answer);
                }
            }
            return answer;
        };
    }
}
