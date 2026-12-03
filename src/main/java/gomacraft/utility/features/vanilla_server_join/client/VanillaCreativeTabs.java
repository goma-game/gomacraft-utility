package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.fml.ModLoadingException;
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

    /**
     * 受けた例外を WARN の 1 行に出す(中身の跡は DEBUG)。
     *
     * <p>⚠ この 1 行の文面({@code クリエイティブのタブ {} を空にする})は、配布側の検証が読む約束。文面を変えるときは、
     * 配布側の読み手も同時に変える。
     */
    public static void logFailed(ResourceKey<CreativeModeTab> tab, Throwable e) {
        LOGGER.warn("gomacraft_utility: vanilla_server_join: NeoForge でないサーバでは、クリエイティブのタブ {} を空にする"
                + "(組み立てが投げた: {})", tab.location(), describe(e));
        LOGGER.debug("gomacraft_utility: vanilla_server_join: タブ {} の組み立ての例外", tab.location(), e);
    }

    /**
     * 例外を 1 行で: 一番奥の原因(listener の例外は NeoForge が複数行の {@code ModLoadingException} に包む)を、改行を
     * 詰めて出す。
     */
    static String describe(Throwable e) {
        Throwable root = e;
        // ModLoadingException は原因を cause に持たず、issue に持つ
        if (e instanceof ModLoadingException m && !m.getIssues().isEmpty() && m.getIssues().get(0).cause() != null) {
            root = m.getIssues().get(0).cause();
        }
        for (int i = 0; i < 16 && root.getCause() != null && root.getCause() != root; i++) {
            root = root.getCause();
        }
        String text = root == e ? e.toString() : e.getClass().getSimpleName() + " ← " + root;
        text = text.replaceAll("\\s+", " ").trim();
        return text.length() > 300 ? text.substring(0, 300) + "…" : text;
    }
}
