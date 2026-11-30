package gomacraft.utility.netlist;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;

/**
 * サーバの側: 1 つの網の一覧を区画に分け、送れる大きさに分ける(Minecraft に依らない。試験はここを見る)。
 *
 * <ul>
 *   <li>網の品は {@link #SECTIONS} の区画に分ける(品の番号で決める)。印は区画ごとに持ち、画面が持つ印と違う区画だけを
 *       送り直す(品が 1 つ現れる・消える・頭打ちの線をまたぐだけで、網の全部を送り直さない)。</li>
 *   <li>1 回の payload は {@link #PART_BUDGET_BYTES} と {@link #MAX_PART_ENTRIES} 品に収める(サーバ → 画面の custom
 *       payload の上限は 1 MiB。NeoForge は大きな payload を分けて送れるが、それに頼らず、1 回の重さも抑える)。</li>
 *   <li>1 品で {@link #ENTRY_LIMIT_BYTES} を越える品・書けない品(成分の大きな品。作業台の材料にはまず無い)は送らない。</li>
 *   <li>1 つの網は {@link NetworkListState#MAX_ENTRIES} 品まで。越える網は、主の糸で写すときに {@link #cutoff} の線で
 *       打ち切る({@link Sections#truncated} は、写す側が打ち切らなかったときの守り)。画面は届いた分だけで数える(少なく
 *       数えるだけで、作れないのに「作れる」とは出さない)。</li>
 * </ul>
 */
public final class ListParts {
    /** 1 つの網の区画の数。 */
    public static final int SECTIONS = 64;
    /** 品の無い区画の印(その区画は送らない)。 */
    public static final long EMPTY = 0;
    /** 画面が持っていない区画の印(問いに添える。サーバの印はこの値にならない)。 */
    public static final long MISSING = Long.MIN_VALUE;
    /** 1 回の payload の大きさの目安(品の大きさの合計)。 */
    public static final int PART_BUDGET_BYTES = 256 * 1024;
    /** 1 回の payload の品の数の上限(読む側の codec もこれを越えた分を拒む)。 */
    public static final int MAX_PART_ENTRIES = 8192;
    /** 1 品の大きさの上限。 */
    public static final int ENTRY_LIMIT_BYTES = 8192;

    /** 区画に分けた網。{@code truncated} は、品の数の上限で入れなかった品があったか。 */
    public record Sections<E>(List<List<E>> entries, long[] hashes, boolean truncated) {
    }

    private ListParts() {
    }

    /**
     * 網の品を区画に分け、区画ごとの印を作る。
     *
     * @param sectionOf 品の区画(0 以上。{@link #SECTIONS} で割った余りを使う)
     * @param entryHash 1 品の印(品と数から作る)
     */
    public static <E> Sections<E> sections(Iterable<E> entries, ToIntFunction<E> sectionOf,
            ToLongFunction<E> entryHash) {
        List<List<E>> out = new ArrayList<>(SECTIONS);
        for (int i = 0; i < SECTIONS; i++) {
            out.add(new ArrayList<>());
        }
        int total = 0;
        boolean truncated = false;
        for (E e : entries) {
            if (total >= NetworkListState.MAX_ENTRIES) {
                truncated = true;
                break;
            }
            out.get(Math.floorMod(sectionOf.applyAsInt(e), SECTIONS)).add(e);
            total++;
        }
        long[] hashes = new long[SECTIONS];
        for (int i = 0; i < SECTIONS; i++) {
            List<E> section = out.get(i);
            if (section.isEmpty()) {
                hashes[i] = EMPTY;
            } else {
                long h = hash(section, entryHash);
                hashes[i] = h == EMPTY || h == MISSING ? 1 : h;
            }
        }
        return new Sections<>(out, hashes, truncated);
    }

    /**
     * 品の上限({@code max})を越える網で、どの品を入れるかの線(並べ方の正はここだけ)。品の番号がこの値より小さい品だけを
     * 入れる。同じ番号の品(成分の違い)は全部入れるか全部入れない。倉庫の並びに依らず決まり、どの網でも同じ線の考え方に
     * なる(品ごとの最大値を採るとき、ある網で落ちた品は、ほかの網に在ればそちらで数える。少なく数える側にだけ倒れる)。
     *
     * @param itemIds 品の番号({@code count} 個)
     * @return 線(越えていなければ {@link Integer#MAX_VALUE})
     */
    public static int cutoff(int[] itemIds, int count, int max) {
        if (count <= max) {
            return Integer.MAX_VALUE;
        }
        int maxId = 0;
        for (int i = 0; i < count; i++) {
            maxId = Math.max(maxId, itemIds[i]);
        }
        int[] counts = new int[maxId + 1];
        for (int i = 0; i < count; i++) {
            counts[Math.max(0, itemIds[i])]++;
        }
        int sum = 0;
        for (int id = 0; id <= maxId; id++) {
            if (sum + counts[id] > max) {
                return id;
            }
            sum += counts[id];
        }
        return maxId + 1;
    }

    /**
     * 1 つの区画を送る大きさに分ける。
     *
     * @param size 1 品の送る大きさ(バイト)。書けない品は {@link Integer#MAX_VALUE} を返す(送らない)
     */
    public static <E> List<List<E>> split(Iterable<E> entries, ToIntFunction<E> size) {
        List<List<E>> parts = new ArrayList<>();
        List<E> part = new ArrayList<>();
        int bytes = 0;
        for (E entry : entries) {
            int s = size.applyAsInt(entry);
            if (s > ENTRY_LIMIT_BYTES) {
                continue;
            }
            if (!part.isEmpty() && (bytes + s > PART_BUDGET_BYTES || part.size() >= MAX_PART_ENTRIES)) {
                parts.add(part);
                part = new ArrayList<>();
                bytes = 0;
            }
            part.add(entry);
            bytes += s;
        }
        if (!part.isEmpty()) {
            parts.add(part);
        }
        return parts;
    }

    /**
     * 品の並びの印(並びに依らない)。サーバが前に送った印と比べるだけに使う(同じサーバの中で同じ値になればよい)。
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
        return mix(sum ^ mix(count));
    }

    /** 64 bit の混ぜ(SplitMix64 の仕上げ)。 */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
