package gomacraft.utility.emiae;

/**
 * EMI の区画の、今のページの前後のページの範囲(先読み —— #107。Minecraft に依らない。試験はここを見る)。
 *
 * <p>EMI のページ送りは端で回る(最後のページの次は最初のページ、最初のページの前は最後のページ)ので、先読みも回す。
 * 1 ページに収まる区画は先読みしない。
 */
public final class NeighbourPages {
    private NeighbourPages() {
    }

    /**
     * @param startIndex 今のページの最初の品の位置({@code pageSize * page})
     * @param pageSize   1 ページの品の数
     * @param size       区画の品の数
     * @return {次のページの始め, 終わり(含まない), 前のページの始め, 終わり(含まない)}。先読みしないときは空の範囲
     */
    public static int[] ranges(int startIndex, int pageSize, int size) {
        if (pageSize <= 0 || size <= pageSize || startIndex < 0 || startIndex >= size) {
            return new int[] {0, 0, 0, 0};
        }
        int lastStart = (size - 1) / pageSize * pageSize;
        int next = startIndex + pageSize >= size ? 0 : startIndex + pageSize;
        int prev = startIndex == 0 ? lastStart : Math.max(0, startIndex - pageSize);
        return new int[] {next, Math.min(size, next + pageSize), prev, Math.min(size, prev + pageSize)};
    }
}
