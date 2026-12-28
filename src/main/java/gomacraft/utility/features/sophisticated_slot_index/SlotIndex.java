package gomacraft.utility.features.sophisticated_slot_index;

import java.util.List;

/**
 * スロットの番号から倉庫の番号を引く近道(Minecraft に依らない。試験はここを見る)。
 *
 * <p>{@code ends} は、倉庫ごとのスロットの数を頭から足し上げた列(i 番目 = i 番目の倉庫の終わりの次のスロット)。
 * 数は 0 以上なので減らない列で、{@code ends[i-1] <= slot < ends[i]} を満たす i は多くても 1 つ。元の処理(頭から見て
 * {@code slot < ends[i]} になる最初の i)の答えと同じになる。
 */
public final class SlotIndex {
    public static final int MISS = -1;

    private SlotIndex() {
    }

    /**
     * 前の答え({@code hint})か、その次の倉庫なら、その番号。違えば {@link #MISS}(元の処理で探す)。
     * 覚えた番号は毎回今の列で確かめるので、倉庫が増減した後の古い番号が答えになることはない。
     */
    public static int near(List<Integer> ends, int slot, int hint) {
        if (slot < 0 || hint < 0) {
            return MISS;
        }
        int size = ends.size();
        for (int i = hint; i <= hint + 1 && i < size; i++) {
            if (slot < ends.get(i) && (i == 0 || slot >= ends.get(i - 1))) {
                return i;
            }
        }
        return MISS;
    }
}
