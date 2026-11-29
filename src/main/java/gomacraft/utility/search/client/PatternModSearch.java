package gomacraft.utility.search.client;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEKey;
import appeng.util.Platform;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * パターンアクセスターミナル(AE2 と ExtendedAE の拡張版)の検索で、{@code @<Mod>} の語を Mod の照合として効かせる。
 *
 * <p>照合は AE2 の端末と同じ({@code appeng.client.gui.me.search.ModSearchPredicate}): 品の Mod の id か Mod の表示名
 * (小文字)が、{@code @} を外した語を含めば当たる。パターンアクセスの画面の検索は、パターンの品の名前の文に検索語を
 * 当てるだけで {@code @} を読まないので、元の判定が外れたときだけここで見る。
 *
 * <p>{@code @} の語とほかの語が混ざっていたら、AE2 の端末と同じく全部を満たす品を探す: どれか 1 つの品が、{@code @} の語
 * すべてに Mod で当たり、残りの語に名前で当たれば、そのパターンは当たる(残りの語の当て方は画面ごとの元の決まり)。
 */
public final class PatternModSearch {
    private PatternModSearch() {
    }

    /** 検索の語(空白で分けた)のうち、{@code @} で始まるものの印を外した語(小文字)。無ければ空。 */
    public static List<String> modTerms(List<String> tokens) {
        List<String> mods = new ArrayList<>();
        for (String token : tokens) {
            if (token.startsWith("@")) {
                mods.add(token.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return mods;
    }

    /** 検索の語のうち、{@code @} で始まらないもの。 */
    public static List<String> otherTerms(List<String> tokens) {
        List<String> rest = new ArrayList<>();
        for (String token : tokens) {
            if (!token.startsWith("@")) {
                rest.add(token);
            }
        }
        return rest;
    }

    /** 品の Mod が {@code @} の語すべてに当たるか(AE2 の端末と同じく、Mod の id か Mod の表示名が語を含む)。 */
    public static boolean modMatches(AEKey key, List<String> mods) {
        String id = key.getModId().toLowerCase(Locale.ROOT);
        String name = Platform.getModName(key.getModId()).toLowerCase(Locale.ROOT);
        for (String mod : mods) {
            if (!id.contains(mod) && !name.contains(mod)) {
                return false;
            }
        }
        return true;
    }

    /**
     * パターンのどれかの品が、{@code @} の語すべてに Mod で当たり、残りの語に {@code rest} で当たるか。
     *
     * @param outputs true なら出力、false なら入力(入力は、それぞれの最初の候補)
     * @param rest    品と残りの語で当たるか({@code @} の語しか無ければ呼ばない)
     */
    public static boolean matches(ItemStack pattern, List<String> tokens, boolean outputs,
                                  BiPredicate<AEKey, List<String>> rest) {
        List<String> mods = modTerms(tokens);
        if (mods.isEmpty()) {
            return false;
        }
        List<String> others = otherTerms(tokens);
        for (AEKey key : keys(pattern, outputs)) {
            if (modMatches(key, mods) && (others.isEmpty() || rest.test(key, others))) {
                return true;
            }
        }
        return false;
    }

    private static List<AEKey> keys(ItemStack pattern, boolean outputs) {
        Minecraft minecraft = Minecraft.getInstance();
        if (pattern == null || pattern.isEmpty() || minecraft.level == null) {
            return List.of();
        }
        var details = PatternDetailsHelper.decodePattern(pattern, minecraft.level);
        if (details == null) {
            return List.of();
        }
        List<AEKey> keys = new ArrayList<>();
        if (outputs) {
            for (var output : details.getOutputs()) {
                if (output != null) {
                    keys.add(output.what());
                }
            }
        } else {
            for (var input : details.getInputs()) {
                if (input == null) {
                    continue;
                }
                var possible = input.getPossibleInputs();
                if (possible.length > 0 && possible[0] != null) {
                    keys.add(possible[0].what());
                }
            }
        }
        return keys;
    }

    /** 品の名前の文(今の言語の名前に、英語名を足せるなら足したもの。小文字)。 */
    public static String nameText(AEKey key, boolean english) {
        String name = key.getDisplayName().getString().toLowerCase(Locale.ROOT);
        if (!english) {
            return name;
        }
        String en = Ae2English.lowerCase(key);
        return en == null ? name : name + "\n" + en;
    }
}
