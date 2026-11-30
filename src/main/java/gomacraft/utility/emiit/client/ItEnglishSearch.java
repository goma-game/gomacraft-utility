package gomacraft.utility.emiit.client;

import gomacraft.utility.Features;
import gomacraft.utility.emiit.EmiItFeatures;
import gomacraft.utility.search.client.EnglishNames;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.cyclops.integratedterminals.core.terminalstorage.query.IngredientQueryMatchers;

/**
 * Integrated Terminals の端末の品の名前の検索で、英語名でも引けるようにする(#94)。
 *
 * <p>端末の名前の検索は、検索の語ごとに品の述語を作り({@code IngredientComponentTerminalStorageHandlerItemStack
 * #getInstanceFilterPredicate}。既定の形は表示名を小文字にして {@code IngredientQueryMatchers#containsQuery} で比べる)、
 * 写しの全部の品に当てる。ここでは、その述語が外れた品にだけ、同じ比べ方で英語名を当てる(元の述語が当たる品には何もしない)。
 * 英語名は、名前が引数の無い訳のキーだけの品(ふつうの品の名前)は訳のキーごとに覚え(上限に届いたら、入れた順に古いものから捨てる。使った順ではない)、英語の索引が差し替わったら捨てる。
 * 名前を付け替えた品・引数のある名前は覚えずに毎回作る。⚠ 端末は写しへの差分を通信の糸で入れ、そのときに絞り込みを作り直すことがあるので、
 * 覚えの表は糸をまたいで読める形にする。足した比べは guard の中で走らせる(ここの例外で端末の検索を壊さない)。
 */
public final class ItEnglishSearch {
    private static final int CACHE_LIMIT = 16384;
    /** 英語にできない品の印(覚える値に null を使わない)。 */
    private static final String NONE = "";
    private static final Map<String, String> NAMES = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE_LIMIT;
        }
    });
    private static volatile int generation = Integer.MIN_VALUE;

    private ItEnglishSearch() {
    }

    public static void init() {
        Features.registry().onActiveChange(EmiItFeatures.ENGLISH_SEARCH, active -> NAMES.clear());
    }

    /** 名前の検索の述語に、英語名の比べを足す(mixin が {@code getInstanceFilterPredicate} の返り値に当てる)。 */
    public static Predicate<ItemStack> withEnglish(Predicate<ItemStack> original, String query) {
        Predicate<String> matcher = IngredientQueryMatchers.containsQuery(query);
        return stack -> {
            if (original.test(stack)) {
                return true;
            }
            return Features.guard(EmiItFeatures.ENGLISH_SEARCH, () -> {
                String english = englishOf(stack);
                return !english.isEmpty() && matcher.test(english);
            }, false);
        };
    }

    private static String englishOf(ItemStack stack) {
        Component name = stack.getHoverName();
        if (stack.getComponentsPatch().isEmpty() && name.getContents() instanceof TranslatableContents translatable
                && translatable.getArgs().length == 0 && name.getSiblings().isEmpty()) {
            int current = EnglishNames.generation();
            if (current != generation) {
                NAMES.clear();
                generation = current;
            }
            String key = translatable.getKey();
            String cached = NAMES.get(key);
            if (cached != null) {
                return cached;
            }
            String made = englishLower(name);
            NAMES.put(key, made);
            return made;
        }
        return englishLower(name);
    }

    private static String englishLower(Component name) {
        String english = EnglishNames.lowerCase(name);
        return english == null ? NONE : english;
    }
}
