package gomacraft.utility.mixin.emojiful_japanese_search;

import com.hrznstudio.emojiful.api.Emoji;
import com.hrznstudio.emojiful.gui.EmojiSelectionGui;
import gomacraft.utility.Features;
import gomacraft.utility.emoji.EmojifulJapaneseSearch;
import gomacraft.utility.emoji.client.EmojifulSearch;
import java.util.List;
import net.minecraft.client.gui.components.EditBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Group;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Emojiful が検索の結果を作り終えたところで、日本語で当たった物を後ろに足す(英語で当たった物と並びは変えない)。 */
@Mixin(EmojiSelectionGui.class)
public abstract class EmojiSelectionGuiMixin {
    @Shadow
    private List<Emoji[]> filteredEmojis;

    @Shadow
    public abstract EditBox getFieldWidget();

    @Group(name = "gomacraft_utility$emojiful_japanese_search$update_filter", min = 1)
    @Inject(method = "updateFilter()V", at = @At("RETURN"), require = 0)
    private void gomacraftUtility$addJapanese(CallbackInfo ci) {
        Features.guard(EmojifulJapaneseSearch.ID, () -> {
            filteredEmojis = EmojifulSearch.withJapanese(getFieldWidget().getValue(), filteredEmojis);
        });
    }
}
