package gomacraft.utility.mixin.vanilla_server_join;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import java.util.List;
import net.minecraft.core.IdMapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 数の ID の対応({@code IdMapper})の中身を、組み直すために読み書きする(#161。使うのは
 * {@code VanillaBlockStateIds}。対象はブロックの状態の通し番号 {@code Block.BLOCK_STATE_REGISTRY} だけ)。
 * NeoForge も、ブロックの登録を焼き直すたびに同じ欄を空にして並べ直す。
 */
@Mixin(IdMapper.class)
public interface IdMapperVanillaJoinAccessor {
    @Accessor("tToId")
    Reference2IntMap<Object> gomacraftUtility$tToId();

    @Accessor("idToT")
    List<Object> gomacraftUtility$idToT();

    @Accessor("nextId")
    void gomacraftUtility$setNextId(int nextId);
}
