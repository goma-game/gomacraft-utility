package gomacraft.utility.features.botanypots_recipe_cache;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.darkhax.botanypots.common.impl.data.recipe.crop.BasicCrop;
import net.darkhax.botanypots.common.impl.data.recipe.fertilizer.BasicFertilizer;
import net.darkhax.botanypots.common.impl.data.recipe.interaction.BasicPotInteraction;
import net.darkhax.botanypots.common.impl.data.recipe.soil.BasicSoil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;

/**
 * Botany Pots のレシピから、{@code isCacheKey} が真になりうる品を引く(理由は {@link BotanyPotsRecipeCache})。
 *
 * <p>Botany Pots 21.1.44 の 4 つの種類の {@code isCacheKey} は、どれも材料の {@code Ingredient.test} だけを返す
 * (作物と土は {@code input}、肥料は {@code heldItem}、鉢への働きかけは {@code heldTest})。子の種類
 * (Botany Pots Mystical の {@code MysticalCrop}・Botany Pots の {@code BlockDerivedSoil} など)も、
 * {@code isCacheKey} と材料の取り出しを上書きしていなければ同じ。上書きしている種類と、知らない種類は null
 * (いつも候補)にする。
 *
 * <p>材料が独自の材料({@code isCustom})か空({@code isEmpty}。空の山だけに当たる)なら null。素の材料なら
 * {@code getItems()} の山の品を返す(素の材料の {@code test} は「{@code getItems()} のどれかが同じ品か」)。
 */
public final class RecipeKeys {
    /** 種類ごとの材料の取り出し(種類の形は版の中で変わらないので、作りをまたいで覚える)。 */
    private static final Map<Class<?>, Function<Object, Ingredient>> EXTRACTORS = new ConcurrentHashMap<>();
    private static final Function<Object, Ingredient> NONE = r -> null;

    private RecipeKeys() {
    }

    /** 1 回の作りの表を作る。{@code recipes} は Botany Pots の作りが回すレシピの並び(元の順)。 */
    public static CandidateIndex<Item, Object> index(Collection<?> recipes) {
        return new CandidateIndex<Item, Object>(recipes, RecipeKeys::keysOf);
    }

    /** レシピの {@code isCacheKey} が真になりうる品(既定の山の品)。分からなければ null。 */
    static Collection<Item> keysOf(Object entry) {
        if (!(entry instanceof RecipeHolder<?> holder)) {
            return null;
        }
        Object recipe = holder.value();
        if (recipe == null) {
            return null;
        }
        Ingredient ingredient = EXTRACTORS.computeIfAbsent(recipe.getClass(), RecipeKeys::extractorFor).apply(recipe);
        if (ingredient == null || ingredient.isCustom() || ingredient.isEmpty()) {
            return null;
        }
        ItemStack[] stacks = ingredient.getItems();
        List<Item> keys = new ArrayList<>(stacks.length);
        for (ItemStack stack : stacks) {
            keys.add(stack.getItem());
        }
        return keys;
    }

    private static Function<Object, Ingredient> extractorFor(Class<?> type) {
        if (BasicCrop.class.isAssignableFrom(type)
                && declaredBy(type, BasicCrop.class, "isCacheKey", ItemStack.class)
                && declaredBy(type, BasicCrop.class, "getBasicProperties")) {
            return r -> ((BasicCrop) r).getBasicProperties().input();
        }
        if (BasicSoil.class.isAssignableFrom(type)
                && declaredBy(type, BasicSoil.class, "isCacheKey", ItemStack.class)
                && declaredBy(type, BasicSoil.class, "getProperties")) {
            return r -> ((BasicSoil) r).getProperties().input();
        }
        if (BasicFertilizer.class.isAssignableFrom(type)
                && declaredBy(type, BasicFertilizer.class, "isCacheKey", ItemStack.class)
                && declaredBy(type, BasicFertilizer.class, "getProperties")) {
            return r -> ((BasicFertilizer) r).getProperties().heldItem();
        }
        // BasicPotInteraction の isCacheKey は field の properties を読む。getProperties はその field を返す
        if (BasicPotInteraction.class.isAssignableFrom(type)
                && declaredBy(type, BasicPotInteraction.class, "isCacheKey", ItemStack.class)
                && declaredBy(type, BasicPotInteraction.class, "getProperties")) {
            return r -> ((BasicPotInteraction) r).getProperties().heldTest();
        }
        return NONE;
    }

    /** {@code type} の public のメソッドを宣言しているのが {@code base} か(子が上書きしていないか)。 */
    private static boolean declaredBy(Class<?> type, Class<?> base, String name, Class<?>... parameters) {
        try {
            Method method = type.getMethod(name, parameters);
            return method.getDeclaringClass() == base;
        } catch (NoSuchMethodException | SecurityException e) {
            return false;
        }
    }
}
