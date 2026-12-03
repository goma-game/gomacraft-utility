package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとつないでいる間の、クリエイティブのタブの組み立ての守り(#164。当てるのは
 * {@code CreativeModeTabVanillaJoinMixin})。
 *
 * <p>なぜ要るか: Mod のタブの中身の作り(タブの {@code displayItemsGenerator} と、NeoForge の
 * {@code BuildCreativeModeTabContentsEvent} の listener)は、素のサーバからは届かないデータ(Mod の登録のタグ・レシピ・
 * 同期の値など)を引いて例外を投げることがある。組み立ては E でインベントリを開いたときと、EMI・JEI の索引作りで走り、
 * 例外はクライアントごと落とす。補い({@code ModRegistryFill}・{@code ModRegistryTags})で埋められない欠けもあるので、
 * タブ 1 つの組み立ての例外を受けて、そのタブは空にして続ける(NeoForge は中身を最後にまとめて渡すので、途中までは残らない)。
 */
public final class VanillaCreativeTabs {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private VanillaCreativeTabs() {
    }

    /** 例外を受けるか: NeoForge でないサーバとつないでいる間だけ(NeoForge のサーバ・シングルプレイでは今のまま投げる)。 */
    public static boolean guarded() {
        return VanillaBlockStateIds.vanillaSession();
    }

    /** 受けた例外を WARN の 1 行に出す(中身の跡は DEBUG)。 */
    public static void logFailed(ResourceKey<CreativeModeTab> tab, RuntimeException e) {
        LOGGER.warn("gomacraft_utility: vanilla_server_join: NeoForge でないサーバでは、クリエイティブのタブ {} を空にする"
                + "(組み立てが投げた: {})", tab.location(), e.toString());
        LOGGER.debug("gomacraft_utility: vanilla_server_join: タブ {} の組み立ての例外", tab.location(), e);
    }
}
