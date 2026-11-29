package gomacraft.utility.mixin.botanypots_recipe_cache;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.features.botanypots_recipe_cache.BotanyPotsRecipeCache;
import gomacraft.utility.features.botanypots_recipe_cache.CandidateIndex;
import gomacraft.utility.features.botanypots_recipe_cache.RecipeKeys;
import java.util.Collection;
import java.util.Map;
import net.darkhax.botanypots.common.api.data.recipes.RecipeCache;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code RecipeCache.buildCache} が品ごとに回すレシピの並びを、その品に当たりうるものだけにする(理由は
 * {@link BotanyPotsRecipeCache})。
 *
 * <p>{@code buildCache} は、品ごとに {@code Item.getDefaultInstance()} で既定の山を作ってから
 * {@code recipes.values()} を回し、各レシピの {@code isCacheKey(既定の山)} を問う。既定の山を作るところで品
 * (山の {@code getItem()}。既定の山を別の品で作る品もありうるので、レジストリの品ではなく山の品)を覚え、
 * 続く {@code values()} の答えを、表({@link CandidateIndex})が返すその品の候補に替える。品を覚える前の
 * {@code values()}(候補に入らなかったレシピの並びの初め)は、元の答えのまま。判定・候補への入れ方・ログは
 * Botany Pots のまま。
 *
 * <p>表を使うのはクライアントの側の作り({@code level.isClientSide})だけ。シングルプレイの内蔵サーバの側の作りは、
 * 同じ JVM でこの mixin が当たっていても元のまま。
 *
 * <p>表と品は、この {@code RecipeCache} の 1 回の作りの間だけ持ち、作りの終わりで捨てる(作りは新しい
 * {@code RecipeCache} ごとに 1 回で、1 つのスレッドで走る。シングルプレイではクライアントとサーバの作りが
 * 同時に走りうるので、static には持たない)。
 *
 * <p>⚠ 元の処理({@code original.call})を guard の中に入れない。
 */
@Mixin(RecipeCache.class)
public abstract class RecipeCacheMixin {
    @Unique
    private Item gomacraftUtility$key;

    @Unique
    private CandidateIndex<Item, Object> gomacraftUtility$index;

    /** この作りがクライアントの側か(サーバの側の作りは元のまま —— 理由は {@link BotanyPotsRecipeCache})。 */
    @Unique
    private boolean gomacraftUtility$clientSide;

    @Group(name = "gomacraft_utility$botanypots_recipe_cache$side", min = 1)
    @Inject(method = "buildCache(Lnet/minecraft/world/level/Level;)V", at = @At("HEAD"), require = 0)
    private void gomacraftUtility$rememberSide(Level level, CallbackInfo ci) {
        gomacraftUtility$clientSide = level != null && level.isClientSide;
    }

    @Group(name = "gomacraft_utility$botanypots_recipe_cache$default_instance", min = 1)
    @WrapOperation(method = "buildCache(Lnet/minecraft/world/level/Level;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/Item;getDefaultInstance()Lnet/minecraft/world/item/ItemStack;"),
            require = 0)
    private ItemStack gomacraftUtility$rememberItem(Item item, Operation<ItemStack> original) {
        ItemStack stack = original.call(item);
        // 覚えるだけ(使うのは values() の側で、機能が有効かもそちらで問う)。山が無ければ品を覚えず、
        // values() は元の並びを返す(元の処理の答えのまま)
        gomacraftUtility$key = stack != null ? stack.getItem() : null;
        return stack;
    }

    @Group(name = "gomacraft_utility$botanypots_recipe_cache$recipe_values", min = 1)
    @WrapOperation(method = "buildCache(Lnet/minecraft/world/level/Level;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/Map;values()Ljava/util/Collection;"),
            require = 0)
    private Collection<?> gomacraftUtility$candidates(Map<?, ?> recipes, Operation<Collection<?>> original) {
        Collection<?> all = original.call(recipes);
        Item key = gomacraftUtility$key;
        if (key == null || !gomacraftUtility$clientSide || !Features.registry().isOn(BotanyPotsRecipeCache.ID)) {
            return all;
        }
        return Features.guard(BotanyPotsRecipeCache.ID, () -> {
            CandidateIndex<Item, Object> index = gomacraftUtility$index;
            if (index == null) {
                index = RecipeKeys.index(all);
                gomacraftUtility$index = index;
            }
            return index.candidates(key);
        }, all);
    }

    @Group(name = "gomacraft_utility$botanypots_recipe_cache$forget", min = 1)
    @Inject(method = "buildCache(Lnet/minecraft/world/level/Level;)V", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$forget(Level level, CallbackInfo ci) {
        gomacraftUtility$key = null;
        gomacraftUtility$index = null;
        gomacraftUtility$clientSide = false;
    }
}
