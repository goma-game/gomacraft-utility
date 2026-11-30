package gomacraft.utility.netlist;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/**
 * サーバの側: 1 つの網の一覧を、送れる大きさに分ける(Minecraft に依らない。試験はここを見る)。
 *
 * <ul>
 *   <li>1 回の payload は {@link #PART_BUDGET_BYTES} と {@link #MAX_PART_ENTRIES} 品に収める(サーバ → 画面の custom
 *       payload の上限は 1 MiB。NeoForge は大きな payload を分けて送れるが、それに頼らず、1 回の重さも抑える)。</li>
 *   <li>1 品で {@link #ENTRY_LIMIT_BYTES} を越える品(成分の大きな品。作業台の材料にはまず無い)は送らない。</li>
 *   <li>1 つの網は {@link NetworkListState#MAX_ENTRIES} 品まで。越えた分は送らない({@link Split#truncated})。画面は
 *       届いた分だけで数える(少なく数えるだけで、作れないのに「作れる」とは出さない)。</li>
 * </ul>
 */
public final class ListParts {
    /** 1 回の payload の大きさの目安(品の大きさの合計)。 */
    public static final int PART_BUDGET_BYTES = 256 * 1024;
    /** 1 回の payload の品の数の上限(読む側の codec もこれを越えた分を拒む)。 */
    public static final int MAX_PART_ENTRIES = 8192;
    /** 1 品の大きさの上限。 */
    public static final int ENTRY_LIMIT_BYTES = 8192;

    /** 分けた答え。{@code truncated} は、品の数の上限で送らなかった品があったか。 */
    public record Split<E>(List<List<E>> parts, boolean truncated) {
    }

    private ListParts() {
    }

    /**
     * @param size 1 品の送る大きさ(バイト)
     */
    public static <E> Split<E> split(Iterable<E> entries, ToIntFunction<E> size) {
        List<List<E>> parts = new ArrayList<>();
        List<E> part = new ArrayList<>();
        int bytes = 0;
        int total = 0;
        boolean truncated = false;
        for (E entry : entries) {
            int s = size.applyAsInt(entry);
            if (s > ENTRY_LIMIT_BYTES) {
                continue;
            }
            if (total >= NetworkListState.MAX_ENTRIES) {
                truncated = true;
                break;
            }
            if (!part.isEmpty() && (bytes + s > PART_BUDGET_BYTES || part.size() >= MAX_PART_ENTRIES)) {
                parts.add(part);
                part = new ArrayList<>();
                bytes = 0;
            }
            part.add(entry);
            bytes += s;
            total++;
        }
        if (!part.isEmpty()) {
            parts.add(part);
        }
        return new Split<>(parts, truncated);
    }

    /**
     * 一覧の中身の印(並びに依らない)。サーバが前に送った印と比べるだけに使う(同じサーバの中で同じ値になればよい)。
     *
     * @param entryHash 1 品の印(品と数から作る)
     */
    public static <E> long hash(Iterable<E> entries, ToLongFunction<E> entryHash) {
        long sum = 0;
        long count = 0;
        for (E e : entries) {
            sum += mix(entryHash.applyAsLong(e));
            count++;
        }
        return mix(sum ^ count);
    }

    /** 64 bit の混ぜ(SplitMix64 の仕上げ)。 */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
