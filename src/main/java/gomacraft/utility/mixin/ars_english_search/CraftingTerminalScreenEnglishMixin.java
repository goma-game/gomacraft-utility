package gomacraft.utility.mixin.ars_english_search;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalScreen;
import com.hollingsworth.arsnouveau.client.gui.NoShadowTextField;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.emiars.EmiArsFeatures;
import gomacraft.utility.emiars.client.ArsEnglishSearch;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Ars Nouveau の保管の書見台の検索で、名前の検索に英語名も引かせる(#97)。
 *
 * <p>書見台の名前の検索(前置きの無い語)は、品ごとに {@code getHoverName().getString()} を小文字にして、検索語を含むかを見る
 * ({@code CraftingTerminalScreen#updateSearch}。Ars Nouveau 5.13.5 の jar で確かめた)。ここではその名前の文字に、改行で
 * 区切って英語名を足す(検索語に改行は入らないので、どちらかに含まれれば当たる)。
 *
 * <p>⚠ {@code updateSearch} は検索の文字が変わったときだけでなく、在庫の更新が届くたびにも全部の品で走る。だから検索欄が
 * 空のときは英語名を作らず、作った英語名は品の訳のキーごとに覚えて使い回す({@link ArsEnglishSearch})。
 * ⚠ 当て先の呼び出しは {@code Component#getString} だけ(同じメソッドの中の、空のときの案内の文は {@code MutableComponent}
 * の呼び出しなので当たらない)。
 */
@Mixin(CraftingTerminalScreen.class)
public abstract class CraftingTerminalScreenEnglishMixin {
    @Shadow
    protected NoShadowTextField searchField;

    @Group(name = "gomacraft_utility$ars_english_search$add_english_name", min = 1)
    @WrapOperation(method = "updateSearch",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/Component;getString()Ljava/lang/String;"),
            require = 0)
    private String gomacraftUtility$addEnglishName(Component name, Operation<String> original) {
        String shown = original.call(name);
        if (!Features.registry().isOn(EmiArsFeatures.ENGLISH_SEARCH)) {
            return shown;
        }
        String english = Features.guard(EmiArsFeatures.ENGLISH_SEARCH, () -> {
            NoShadowTextField field = searchField;
            if (field == null || field.getValue().isBlank()) {
                return null;
            }
            return ArsEnglishSearch.english(name, shown);
        }, null);
        return english == null ? shown : shown + "\n" + english;
    }
}
