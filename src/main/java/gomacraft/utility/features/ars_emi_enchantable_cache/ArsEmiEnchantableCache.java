package gomacraft.utility.features.ars_emi_enchantable_cache;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Ars Nouveau の EMI の plugin の登録で、「エンチャントできる品」の一覧を作る処理を軽くする(#75)。
 *
 * <p>なぜ: Ars Nouveau 5.13.5 の {@code EmiApparatusEnchantingRecipe.getEnchantable} は、エンチャントのレシピ
 * (エンチャントと段の組)ごとに、品のレジストリの全部について、山を作り・名前とエンチャントを付け・
 * {@code EnchantmentRecipe.doesReagentMatch} に掛ける。作り置きはレシピの instance ごとなので、同じエンチャントの
 * 段違いのレシピでも、全部の品を調べ直す。Java Flight Recorder の記録では、EMI の作り直しの中の Ars Nouveau の
 * plugin の登録 11.4 秒のうち 9.7 秒がここだった。
 *
 * <p>形: {@code doesReagentMatch} が品を残すには、品が本か、{@code Enchantment.canEnchant} が真であることが要る。
 * そこで、1 回の登録の間だけ、エンチャントごとに「本か、品の既定の山で canEnchant が真」の品を表にして
 * ({@link CandidateTable})、{@code getEnchantable} が回す品の並びをその品だけにする。残った品は、今までどおり
 * Ars Nouveau の処理(山の作り・名前・エンチャント・{@code doesReagentMatch})が調べるので、一覧の中身と順は
 * 変わらない。表は登録の頭で作り直し、終わりで捨てる(EMI の作り直しをまたいで古い答えを使わない)。
 *
 * <p>⚠ 前提: canEnchant の答えが、山の中身(名前・付いたエンチャント)ではなく品とエンチャント(とタグ)だけで
 * 決まること。NeoForge 21.1 の {@code Enchantment.canEnchant} は {@code supportedItems} に品が在るかだけを見る。
 * パック(ATM10)の Mod の jar(中に入った jar を含む)のうち、canEnchant の名を持つ mixin は The Bumblezone(7.17.3・7.20.2)
 * だけで、その品ごとの答え({@code bz$canEnchant})もエンチャントのタグだけを見る(どちらも jar を読んで確かめた)。山を見て答えを変える
 * Mod が足されると、一覧から品が欠けうる(赤くならない)。そのときはこの機能を切る。
 *
 * <p>⚠ 版の限り: 品の並びの使われ方は Ars Nouveau 5.13.5 と 5.14.0 を読んで決めた(並びの品を全部、同じ処理で調べること)。
 * 版の範囲をその系列に絞る。Ars Nouveau の処理は呼ぶだけで写さない(Ars Nouveau の
 * {@code neoforge.mods.toml} のライセンスは GNU General Public License で、この Mod の MIT とは合わない)。
 *
 * <p>クライアントだけの機能。
 */
public final class ArsEmiEnchantableCache implements Feature {
    public static final String ID = "ars_emi_enchantable_cache";

    @Override
    public String id() {
        return ID;
    }

    /** 品の並びの使われ方に依るので、読んだ版からその系列の終わりまでに絞る。EMI は plugin の口の系列。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("ars_nouveau", "[5.13.5,5.15)"), Requirement.of("emi", "[1.1,1.2)"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }
}
