package gomacraft.utility.mixin.create_english_search;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import gomacraft.utility.Features;
import gomacraft.utility.emiars.client.ArsEnglishSearch;
import gomacraft.utility.emicreate.EmiCreateFeatures;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Create の Stock Keeper の画面の検索で、名前の検索に英語名も引かせる(#125)。
 *
 * <p>この画面の名前の検索(前置きの無い語)は、品ごとに {@code getHoverName().getString()} を小文字にして検索語を含むか、
 * または品の ID の path が含むかを見る({@code StockKeeperRequestScreen#refreshSearchResults}。Create 6.0.10 の jar で
 * 確かめた)。ここではその名前の文字に、改行で区切って英語名を足す(検索語に改行は入らないので、どちらかに含まれれば当たる)。
 *
 * <p>⚠ 同じメソッドの中の {@code Component#getString} は 2 つある: 1 つ目(ordinal 0)は分類の見出しの名前(画面に出る)、
 * 2 つ目(ordinal 1)が品の名前の検索。見出しに英語名を混ぜないよう、2 つ目だけに当てる。
 * ⚠ {@code refreshSearchResults} は在庫の更新が届くたびにも走る。検索欄が空のときは名前の検索に入らないので英語名を
 * 作らず、作った英語名は品の訳のキーごとに覚えて使い回す(Ars Nouveau の書見台と同じ覚え場所 {@link ArsEnglishSearch})。
 */
@Mixin(StockKeeperRequestScreen.class)
public abstract class StockKeeperRequestScreenEnglishMixin {
    @Shadow
    public EditBox searchBox;

    @Group(name = "gomacraft_utility$create_english_search$add_english_name", min = 1)
    @WrapOperation(method = "refreshSearchResults",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/Component;getString()Ljava/lang/String;",
                    ordinal = 1),
            require = 0)
    private String gomacraftUtility$addEnglishName(Component name, Operation<String> original) {
        String shown = original.call(name);
        if (!Features.registry().isOn(EmiCreateFeatures.ENGLISH_SEARCH)) {
            return shown;
        }
        String english = Features.guard(EmiCreateFeatures.ENGLISH_SEARCH, () -> {
            EditBox field = searchBox;
            if (field == null || field.getValue().isBlank()) {
                return null;
            }
            return ArsEnglishSearch.english(name, shown);
        }, null);
        return english == null ? shown : shown + "\n" + english;
    }
}
