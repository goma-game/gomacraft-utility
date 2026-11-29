package gomacraft.utility.features.emi_tag_ingredient_index.client;

import dev.emi.emi.runtime.EmiTagKey;
import gomacraft.utility.Features;
import gomacraft.utility.features.emi_tag_ingredient_index.EmiTagIngredientIndex;
import gomacraft.utility.features.emi_tag_ingredient_index.TagCandidateIndex;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * EMI のレジストリごとのタグの並びの表を持つ(理由は {@link EmiTagIngredientIndex})。
 *
 * <p>表は、作った元の並びと同じもの(参照が同じ)のときだけ使う。EMI はタグを読み直すたびに並びを新しく作るので、
 * 読み直した後は古い表を使わずに作り直す。表は作った後に変えないものを volatile で差し替えるので、EMI の読み込みの
 * thread と main の thread の両方から引いてよい(同時に作り直しても、どちらの表も同じ答えになる)。
 */
public final class TagIndexes {
    /** EMI がタグを扱うレジストリ(品・液体など)より多めに持つ。 */
    private static final int MAX_INDEXES = 8;

    /** レジストリの数は少ないので、並びで持って参照で探す。 */
    private static volatile List<TagCandidateIndex<EmiTagKey<?>>> indexes = List.of();

    private TagIndexes() {}

    /**
     * {@code keys} に中身が全部含まれうるタグを、{@code tags} の順のまま返す。機能が止まっているとき・表を作れなかった
     * ときは {@code tags} をそのまま返す(元の処理が全部を調べる)。
     */
    public static List<EmiTagKey<?>> candidates(List<EmiTagKey<?>> tags, Collection<?> keys) {
        return Features.guard(EmiTagIngredientIndex.ID, () -> index(tags).candidates(keys), tags);
    }

    private static TagCandidateIndex<EmiTagKey<?>> index(List<EmiTagKey<?>> tags) {
        List<TagCandidateIndex<EmiTagKey<?>>> now = indexes;
        for (TagCandidateIndex<EmiTagKey<?>> index : now) {
            if (index.source() == tags) {
                return index;
            }
        }
        TagCandidateIndex<EmiTagKey<?>> built = TagCandidateIndex.build(tags, EmiTagKey::getList);
        synchronized (TagIndexes.class) {
            List<TagCandidateIndex<EmiTagKey<?>>> next = new ArrayList<>();
            next.add(built);
            // 前の表は、新しい順に少しだけ残す(並びはレジストリごとに 1 つずつ使われる。読み直しで古くなった並びの
            // 表は二度と使われないので、溜めない)
            for (TagCandidateIndex<EmiTagKey<?>> index : indexes) {
                if (next.size() >= MAX_INDEXES) {
                    break;
                }
                next.add(index);
            }
            indexes = List.copyOf(next);
        }
        return built;
    }
}
