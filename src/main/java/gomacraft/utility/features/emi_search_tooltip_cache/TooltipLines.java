package gomacraft.utility.features.emi_search_tooltip_cache;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;

/**
 * EMI の検索の焼き付け({@code EmiSearch.bake})がツールチップの文から使う分だけを取り出す・戻す(emi_search_tooltip_cache)。
 *
 * <p>組み立ての版の EMI(版の正は {@code gradle.properties} の {@code emi_version})の {@code bake} は、{@code stack.getTooltipText()} の戻りを次のように使う(使うのはここだけ)。
 * <ul>
 *   <li>null なら何も入れない。</li>
 *   <li>1 行目(品の名前)は飛ばし、2 行目から、null でない行の {@code getString().toLowerCase()} を検索の木
 *       ({@code EmiSearch.tooltips})に入れる。</li>
 * </ul>
 * だから作り置きは「2 行目からの null でない行の {@code getString()}」だけを持ち、戻すときは頭に空の 1 行を置いた
 * 文字だけの行の並びにする(EMI が入れる文字列は、作り置きを使っても使わなくても同じになる)。
 */
public final class TooltipLines {
    private TooltipLines() {
    }

    /** 焼き付けが使う分を取り出す(null は null のまま)。 */
    public static String[] capture(List<Component> tooltip) {
        if (tooltip == null) {
            return null;
        }
        List<String> out = new ArrayList<>(Math.max(0, tooltip.size() - 1));
        for (int i = 1; i < tooltip.size(); i++) {
            Component text = tooltip.get(i);
            if (text != null) {
                out.add(text.getString());
            }
        }
        return out.toArray(String[]::new);
    }

    /** 作り置きから、焼き付けに渡す並びを作る(1 行目は使われないので空の行)。 */
    public static List<Component> serve(String[] lines) {
        if (lines == null) {
            return null;
        }
        List<Component> out = new ArrayList<>(lines.length + 1);
        out.add(Component.empty());
        for (String line : lines) {
            out.add(Component.literal(line));
        }
        return out;
    }
}
