package gomacraft.utility.features.idle_chunk_autosave;

/** 「最後の人が抜けたときに、保存を待っていたチャンク」の控え。mixin が {@code ChunkMap} に持たせる(ワールドには書かない)。 */
public interface OwedChunks {
    /** 今、保存を待っているチャンクを控え直す。 */
    void gomacraftUtility$markOwed();
}
