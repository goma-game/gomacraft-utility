package gomacraft.utility.features.vanilla_server_join;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagNetworkSerialization;

/**
 * NeoForge でないサーバから受け取ったタグの中身の、同じ要素の重なりを除く(#161。使うのは
 * {@code TagNetworkSerializationVanillaJoinMixin}。なぜ重なるかもそちら)。
 */
public final class VanillaTags {
    private VanillaTags() {
    }

    /** タグの受け手を包み、渡す中身から同じ要素の 2 つ目以降を除く(並びは最初に出た順のまま)。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static TagNetworkSerialization.TagOutput<?> distinct(TagNetworkSerialization.TagOutput<?> output) {
        TagNetworkSerialization.TagOutput raw = output;
        return (TagNetworkSerialization.TagOutput) (key, holders) -> raw.accept(key, distinct((List<Holder<Object>>) holders));
    }

    /**
     * 同じ要素(同じ Holder。登録から番号で引いた Holder は、同じ番号なら同じもの)の 2 つ目以降を除く。重なりが無ければ、
     * 渡された一覧をそのまま返す。
     */
    public static <T> List<Holder<T>> distinct(List<Holder<T>> holders) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Holder<T>> out = null;
        for (int i = 0; i < holders.size(); i++) {
            Holder<T> holder = holders.get(i);
            if (seen.add(holder)) {
                if (out != null) {
                    out.add(holder);
                }
            } else if (out == null) {
                out = new ArrayList<>(holders.subList(0, i));
            }
        }
        return out == null ? holders : List.copyOf(out);
    }
}
