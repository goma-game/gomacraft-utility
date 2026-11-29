package gomacraft.utility.features.ars_emi_enchantable_cache.client;

import com.hollingsworth.arsnouveau.common.crafting.recipes.EnchantmentRecipe;
import com.hollingsworth.arsnouveau.setup.registry.EnchantmentRegistry;
import gomacraft.utility.Features;
import gomacraft.utility.features.ars_emi_enchantable_cache.ArsEmiEnchantableCache;
import gomacraft.utility.features.ars_emi_enchantable_cache.CandidateTable;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Ars Nouveau の EMI の plugin の 1 回の登録({@code registerRecipes})の間だけ持つ表と、mixin が通る道(理由は
 * {@link ArsEmiEnchantableCache})。
 *
 * <p>表は、その登録を走らせるスレッドの上だけに置く。登録の頭で前の表を捨てて「登録の中」の印を置き、終わり
 * (例外で抜けたときも)で表と印を捨てる。だから、EMI の作り直し(タグや品が変わりうる)をまたいで古い答えを
 * 使わない。登録の外の呼び出しと、表を使う条件に当たらない呼び出しは、元の品の並びをそのまま返す。
 */
public final class EnchantablePass {
    private static final ThreadLocal<CandidateTable<Enchantment, Item, ItemStack>> TABLE = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private EnchantablePass() {
    }

    /** 登録の頭。 */
    public static void enter() {
        TABLE.remove();
        ACTIVE.set(Boolean.TRUE);
    }

    /** 登録の終わり(例外で抜けたときも)。 */
    public static void exit() {
        TABLE.remove();
        ACTIVE.remove();
    }

    /**
     * {@code getEnchantable} が回す品の並びを、調べる価値のある品だけにする。
     *
     * @param recipe   その EMI のレシピの元のレシピ
     * @param original 元の品の並び(条件に当たらない・途中で例外が出たときは、これを手を付けずに返す)
     */
    public static Iterator<?> candidates(Object recipe, Iterator<?> original) {
        return Features.guard(ArsEmiEnchantableCache.ID, () -> filter(recipe, original), original);
    }

    private static Iterator<?> filter(Object recipe, Iterator<?> original) {
        if (ACTIVE.get() == null) {
            return original;
        }
        // 対象は Ars Nouveau の EnchantmentRecipe そのもの(子のクラスは doesReagentMatch を変えうる)。
        // 反応のエンチャントの道は、品を全部並べる別の道で doesReagentMatch を問わないので、元のまま
        if (recipe == null || recipe.getClass() != EnchantmentRecipe.class) {
            return original;
        }
        EnchantmentRecipe enchantment = (EnchantmentRecipe) recipe;
        if (enchantment.enchantmentKey == EnchantmentRegistry.REACTIVE_ENCHANTMENT) {
            return original;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return original;
        }
        Enchantment value;
        try {
            // doesReagentMatch が canEnchant を問うのと同じ引き方
            value = enchantment.holderFor(level).value();
        } catch (RuntimeException e) {
            return original;
        }
        CandidateTable<Enchantment, Item, ItemStack> table = TABLE.get();
        if (table == null) {
            // 元の処理が回すのと同じレジストリを、別の並びで読む(元の並びには手を付けない —— 途中で例外が出ても、
            // guard が返す元の並びはそのまま全部を回せる)
            table = new CandidateTable<>(BuiltInRegistries.ITEM.iterator(), Item::getDefaultInstance,
                    item -> item == Items.BOOK || item == Items.ENCHANTED_BOOK,
                    // 本かどうかは、元の処理と同じく山の品で見る
                    (e, stack) -> stack.is(Items.BOOK) || stack.is(Items.ENCHANTED_BOOK) || e.canEnchant(stack));
            TABLE.set(table);
        }
        return table.candidates(value);
    }
}
