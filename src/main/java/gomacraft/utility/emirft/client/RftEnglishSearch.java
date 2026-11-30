package gomacraft.utility.emirft.client;

import gomacraft.utility.search.client.EnglishNames;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerTileEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.StringUtils;

/**
 * RFTools Storage のスキャナーの名前の検索に足す英語名(#132)。スキャナーの画面は検索の文字が変わるたびと、中身が届く
 * たびに全部の品を検索し直すので、英語名を品の訳のキーごとに覚えて使い回す(Occultism の側の
 * {@code emiocc.client.OccEnglishSearch} と同じ形。帳は分ける —— 片方の機能を止めても、もう片方の覚えを捨てない)。
 *
 * <p>覚えるのは、名前が引数の無い訳のキーだけの品(ふつうの品の名前)。名前を付け替えた品・引数のある名前は、そのたびに作る。
 * 上限({@link #LIMIT})を越えたら古いものから捨てる。英語の索引が読み直されたら({@link EnglishNames#generation})、覚えた分を
 * 捨てる。描画の糸だけが触る。
 */
public final class RftEnglishSearch {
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

    private RftEnglishSearch() {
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
        wordsFor = null;
        words = List.of();
    }

    /** 今の検索語の語ごとの、RFTools 自身の判定(検索語が変わったら作り直す)。 */
    private static String wordsFor;
    private static List<String> words = List.of();
    private static List<Predicate<ItemStack>> wordMatchers = List.of();

    /**
     * RFTools の判定({@code StorageScannerTileEntity#getMatcher}: 空白で区切った語を全部満たす。{@code @} で始まる語は Mod の
     * 名前空間の頭、ほかは表示の名前に含むか)が外れた品を、英語名で当て直す。語ごとに、RFTools の判定か、({@code @} で
     * 始まらない語なら)英語名に含むかのどちらかを満たせば当たる。
     *
     * @param text 検索欄の語(RFTools と同じく小文字にしたもの)
     */
    public static boolean matchesEnglish(String text, ItemStack stack) {
        if (!text.equals(wordsFor)) {
            List<String> split = List.of(StringUtils.split(text));
            List<Predicate<ItemStack>> matchers = new ArrayList<>(split.size());
            for (String word : split) {
                matchers.add(StorageScannerTileEntity.getMatcher(word));
            }
            words = split;
            wordMatchers = matchers;
            wordsFor = text;
        }
        if (words.isEmpty()) {
            return false;
        }
        String english = null;
        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i);
            if (wordMatchers.get(i).test(stack)) {
                continue;
            }
            if (word.startsWith("@")) {
                return false;
            }
            if (english == null) {
                String made = english(stack.getHoverName());
                if (made == null) {
                    return false;
                }
                english = made.toLowerCase(Locale.ROOT);
            }
            if (!english.contains(word)) {
                return false;
            }
        }
        return true;
    }
}
