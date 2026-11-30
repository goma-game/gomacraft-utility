package gomacraft.utility.emiocc.client;

import gomacraft.utility.search.client.EnglishNames;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Occultism の倉庫の端末の名前の検索に足す英語名(#124)。端末は検索の文字が変わるたびと、在庫の更新が届くたびに全部の品を
 * 検索し直すので、英語名を品の訳のキーごとに覚えて使い回す(Ars Nouveau の側の {@code emiars.client.ArsEnglishSearch}
 * と同じ形。帳は分ける —— 片方の機能を止めても、もう片方の覚えを捨てない)。
 *
 * <p>覚えるのは、名前が引数の無い訳のキーだけの品(ふつうの品の名前)。名前を付け替えた品・引数のある名前は、そのたびに作る。
 * 上限({@link #LIMIT})を越えたら古いものから捨てる。英語の索引が読み直されたら({@link EnglishNames#generation})、覚えた分を
 * 捨てる。描画の糸だけが触る。
 */
public final class OccEnglishSearch {
    private static final int LIMIT = 16384;
    /** 英語名の無いキーの答え(覚えておく値に null を使わない)。 */
    private static final String NONE = "";
    private static final Map<String, String> BY_KEY = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > LIMIT;
        }
    };
    private static int generation = -1;

    private OccEnglishSearch() {
    }

    /** その品の名前({@code getHoverName})の英語(作れない・表示の名前と同じなら null)。 */
    public static String english(Component name) {
        String english;
        if (name.getContents() instanceof TranslatableContents translatable && translatable.getArgs().length == 0
                && name.getSiblings().isEmpty()) {
            int now = EnglishNames.generation();
            if (now != generation) {
                BY_KEY.clear();
                generation = now;
            }
            english = BY_KEY.get(translatable.getKey());
            if (english == null) {
                String made = EnglishNames.render(name);
                english = made == null ? NONE : made;
                BY_KEY.put(translatable.getKey(), english);
            }
        } else {
            english = EnglishNames.render(name);
        }
        return english == null || english.isEmpty() || english.equals(name.getString()) ? null : english;
    }

    /** 覚えた分を捨てる(機能を止めたとき)。 */
    public static void clear() {
        BY_KEY.clear();
        generation = -1;
    }
}
