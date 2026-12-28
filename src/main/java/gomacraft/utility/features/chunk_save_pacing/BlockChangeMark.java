package gomacraft.utility.features.chunk_save_pacing;

/** 「前の保存の後にブロックが変わった」の印。mixin が {@code LevelChunk} に持たせる(ワールドのデータには書かない)。 */
public interface BlockChangeMark {
    boolean gomacraftUtility$blockChanged();

    void gomacraftUtility$setBlockChanged(boolean value);
}
