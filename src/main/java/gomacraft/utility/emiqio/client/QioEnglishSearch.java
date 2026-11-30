package gomacraft.utility.emiqio.client;

import gomacraft.utility.Features;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.search.client.EnglishNames;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;

/**
 * Mekanism の QIO の画面の名前の検索で、英語名でも引けるようにする(#121)。Integrated Terminals の側
 * ({@code emiit.client.ItEnglishSearch})と同じ形。
 *
 * <p>QIO の名前の検索(前置きの無い語)は、品ごとに表示名を小文字にして語を含むかで比べる({@code SearchQueryParser.QueryType}
 * の名前の形の {@code matches}。Mekanism 10.7.19 の jar で確かめた)。ここでは、それが外れた品にだけ、同じ比べ方で英語名を
 * 当てる。英語名は、名前が引数の無い訳のキーだけの品(ふつうの品の名前)は訳のキーごとに覚え(上限に届いたら、入れた順に古い
 * ものから捨てる)、英語の索引が差し替わったら捨てる。名前を付け替えた品・引数のある名前は覚えずに毎回作る。QIO の検索は
 * 画面の写しの差分と同じ主の糸で走るので、覚えの表は錠を持たない。
 */
public final class QioEnglishSearch {
    private static final int CACHE_LIMIT = 16384;
    /** 英語にできない品の印(覚える値に null を使わない)。 */
    private static final String NONE = "";
    private static final Map<String, String> NAMES = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CACHE_LIMIT;
        }
    };
    private static int generation = Integer.MIN_VALUE;

    private QioEnglishSearch() {
    }

    public static void init() {
        Features.registry().onActiveChange(EmiQioFeatures.ENGLISH_SEARCH, active -> NAMES.clear());
    }

    /** 名前の検索が外れた品で、英語名が語を含むか(mixin が名前の形の {@code matches} の返り値に当てる)。 */
    public static boolean matches(String key, ItemStack stack) {
        if (key == null || key.isEmpty() || stack == null || stack.isEmpty()) {
            return false;
        }
        String english = englishOf(stack);
        return !english.isEmpty() && english.contains(key.toLowerCase(Locale.ROOT));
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
