package gomacraft.utility.mixin.occ_english_search;

import com.klikli_dev.occultism.client.gui.storage.StorageControllerGuiBase;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gomacraft.utility.Features;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.emiocc.client.OccEnglishSearch;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;

/**
 * Occultism の倉庫の端末の検索で、名前の検索に英語名も引かせる(#124)。
 *
 * <p>端末の名前の検索(前置きの無い語)は、品ごとに {@code getDisplayName().getString()} を小文字にして、検索語を含むかを
 * 見る({@code StorageControllerGuiBase#itemMatchesSearch}。1.227.0 の jar で確かめた)。ここではその表示の名前に、改行で
 * 区切って英語名を足す(検索語に改行は入らないので、どちらかに含まれれば当たる)。
 *
 * <p>⚠ 当て先は {@code ItemStack#getDisplayName} の呼び出し(品を受け手で受け取れる)。{@code getDisplayName} は名前を
 * 角括弧で包むので、英語名は包む前の {@code getHoverName} から作る(訳のキーごとに覚えられる —— {@link OccEnglishSearch})。
 * 同じメソッドの中の {@code @}・{@code #}・{@code $} の検索は、この呼び出しを通らない。検索欄が空のときは英語名を作らない。
 */
@Mixin(StorageControllerGuiBase.class)
public abstract class StorageControllerGuiEnglishMixin {
    @Shadow
    protected EditBox searchBar;

    @Group(name = "gomacraft_utility$occ_english_search$add_english_name", min = 1)
    @WrapOperation(method = "itemMatchesSearch",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/item/ItemStack;getDisplayName()Lnet/minecraft/network/chat/Component;"),
            require = 0)
    private Component gomacraftUtility$addEnglishName(ItemStack stack, Operation<Component> original) {
        Component shown = original.call(stack);
        if (!Features.registry().isOn(EmiOccFeatures.ENGLISH_SEARCH)) {
            return shown;
        }
        String english = Features.guard(EmiOccFeatures.ENGLISH_SEARCH, () -> {
            EditBox field = searchBar;
            if (field == null || field.getValue().isBlank()) {
                return null;
            }
            return OccEnglishSearch.english(stack.getHoverName());
        }, null);
        return english == null ? shown : shown.copy().append("\n" + english);
    }
}
