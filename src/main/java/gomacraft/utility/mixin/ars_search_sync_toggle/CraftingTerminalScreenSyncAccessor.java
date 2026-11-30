package gomacraft.utility.mixin.ars_search_sync_toggle;

import com.hollingsworth.arsnouveau.client.container.CraftingTerminalScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 書見台の検索の形(protected。1 が「EMI と同期」)を読む(反転して同期が入になったかを知らせるため)。 */
@Mixin(CraftingTerminalScreen.class)
public interface CraftingTerminalScreenSyncAccessor {
    @Accessor("searchType")
    int gomacraftUtility$searchType();
}
