package gomacraft.utility.features.merrymaking_shape_cache;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 部品の並び(同じ instance が同じ順)ごとに、合わせた答えを覚える表(理由は {@link MerrymakingShapeCache})。
 *
 * <p>鍵は部品の instance の同一性で比べる(部品の型の {@code equals} に頼らない)。開いている間だけ覚え、
 * {@link #close} の後は何も返さず、何も覚えない(表も捨てる)。覚える数には上限を置き、越えたら覚えるのをやめる
 * (覚えた答えは使い続ける)。並べるときの同期は表に任せる(同じ鍵を 2 つのスレッドが同時に作ると、表には先に
 * 入れた方が残り、それぞれのスレッドは自分で作った答えを返す。どちらも同じ部品から作った答えなので、形は同じ)。
 *
 * @param <S> 部品と答えの型(実物は {@code VoxelShape})
 */
public final class JoinMemo<S> {
    private final int limit;
    private final Map<Key, S> table = new ConcurrentHashMap<>();
    private volatile boolean open = true;

    public JoinMemo(int limit) {
        this.limit = limit;
    }

    /** 部品の並びの鍵。閉じた後・並びに null が在る・読めないときは null(呼ぶ側は元の処理だけを呼ぶ)。 */
    public Key keyOf(Collection<? extends S> parts) {
        if (!open || parts == null) {
            return null;
        }
        Object[] items = parts.toArray();
        for (Object item : items) {
            if (item == null) {
                return null;
            }
        }
        return new Key(items);
    }

    /** 覚えた答え(無ければ null)。 */
    public S get(Key key) {
        return key == null || !open ? null : table.get(key);
    }

    /** 答えを覚える(閉じた後と、上限を越えた後は覚えない)。 */
    public void put(Key key, S value) {
        if (key == null || value == null || !open || table.size() >= limit) {
            return;
        }
        table.putIfAbsent(key, value);
    }

    /** 以後は覚えず、覚えた答えも捨てる。 */
    public void close() {
        open = false;
        table.clear();
    }

    public boolean isOpen() {
        return open;
    }

    public int size() {
        return table.size();
    }

    /** instance の同一性で比べる鍵(順も比べる)。 */
    public static final class Key {
        private final Object[] items;
        private final int hash;

        Key(Object[] items) {
            this.items = items;
            int h = 1;
            for (Object item : items) {
                h = 31 * h + System.identityHashCode(item);
            }
            this.hash = h;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Key that) || that.hash != hash || that.items.length != items.length) {
                return false;
            }
            for (int i = 0; i < items.length; i++) {
                if (items[i] != that.items[i]) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
