package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.VanillaBlockStateOrder;
import gomacraft.utility.mixin.vanilla_server_join.IdMapperVanillaJoinAccessor;
import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.core.IdMapper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとつないでいる間だけ、ブロックの状態の通し番号({@code Block.BLOCK_STATE_REGISTRY})を素の並びで
 * 組み直し、離れるときに手元の並びへ戻す(#161。並びの引き当ては {@link VanillaBlockStateOrder})。
 *
 * <p>なぜ要るか: Mod が素のブロックに性質や値を足すと、手元の通し番号が素とずれる。NeoForge でないサーバは素の通し番号で
 * 地形・ブロックの更新・粒子などを送るので、ずれたまま読むと、別のブロックに化ける(床がサボテンに見える、など)。
 * NeoForge のサーバは、設定の段でブロックの登録の対応を送り、NeoForge が通し番号を焼き直すので、ずれない。
 *
 * <p>組み直すのは、NeoForge でない接続の設定の段の終わり(受け取った登録とタグを読む前、main の thread)。この時点では
 * ワールドが無く、遊びの段の packet もまだ読まれていない。戻すのは、切断のとき・設定の段をやり直すとき(プロキシの中で
 * サーバを移るとき。移った先が NeoForge のサーバなら、その後で NeoForge の登録の同期が通し番号を焼き直す)。戻し方は
 * NeoForge の焼き直しと同じ(ブロックの登録の順に、各ブロックの状態を並べる)。どちらも何度呼んでも同じ結果になる。
 *
 * <p>あわせて、NeoForge でない接続の間を {@link #vanillaSession} で示す(受け取ったタグの重複を除く印。
 * {@code TagNetworkSerializationVanillaJoinMixin})。
 *
 * <p>⚠ 機能の有効({@code isOn})では分けない(送る側の絞りと同じく、NeoForge の断りを通した印で決める)。入った後に機能を
 * 切っても、素の通し番号で話していることは変わらない。⚠ 組み直しに失敗したら、手元の並びへ戻して入る(化けて見えるが、
 * 入れなくはしない)。
 */
public final class VanillaBlockStateIds {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final int MISMATCH_LOG_LIMIT = 20;

    private static volatile boolean applied;
    private static volatile boolean vanillaSession;

    private VanillaBlockStateIds() {
    }

    /** 組み直すか: NeoForge でない、内蔵でない接続で、NeoForge の断りを通した印({@link VanillaJoinOutbound#isMarked})が在る。 */
    public static boolean wanted(ClientConfigurationPacketListenerImpl listener) {
        return listener.getConnectionType().isOther() && !listener.getConnection().isMemoryConnection()
                && VanillaJoinOutbound.isMarked(listener.getConnection());
    }

    /** NeoForge でないサーバとつないでいる間か(設定の段の終わりから、切断・設定の段のやり直しまで)。 */
    public static boolean vanillaSession() {
        return vanillaSession;
    }

    /** 素の並びで組み直す(main の thread で、ワールドの無い間に呼ぶ)。 */
    public static void apply() {
        vanillaSession = true;
        long start = System.nanoTime();
        try {
            VanillaBlockStateOrder.Order order =
                    VanillaBlockStateOrder.build(VanillaBlockStateOrder.definitions(), BuiltInRegistries.BLOCK);
            applied = true;
            fill(order.all());
            if (!order.mismatches().isEmpty()) {
                List<String> shown = order.mismatches().subList(0, Math.min(MISMATCH_LOG_LIMIT, order.mismatches().size()));
                LOGGER.warn("gomacraft_utility: vanilla_server_join: 素の状態の並びと手元のブロックが合わない所を、手元の既定値に"
                        + "寄せた({} 件): {}", order.mismatches().size(), String.join(", ", shown));
            }
            LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ入る前に、ブロックの状態の通し番号を素の"
                    + "並びで組み直した(素 {} / 全 {}、{} ms)", order.byVanillaId().size(), order.all().size(),
                    (System.nanoTime() - start) / 1_000_000);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("gomacraft_utility: vanilla_server_join: ブロックの状態の通し番号を組み直せなかった。手元の並びのまま入る"
                    + "(地形が別のブロックに見えることがある)", e);
            restore();
            vanillaSession = true;
        }
    }

    /**
     * 手元の並びへ戻す(組み直していなければ何もしない)。NeoForge でない接続の印も下ろす。切断などの処理の中から呼ぶので
     * 投げない(戻せなければ ERROR のログ。NeoForge のサーバへ入れば、その登録の同期が焼き直す)。
     */
    public static void restore() {
        vanillaSession = false;
        if (!applied) {
            return;
        }
        try {
            List<BlockState> local = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                local.addAll(block.getStateDefinition().getPossibleStates());
            }
            fill(local);
            applied = false;
            LOGGER.info("gomacraft_utility: vanilla_server_join: ブロックの状態の通し番号を手元の並びへ戻した");
        } catch (RuntimeException | LinkageError e) {
            LOGGER.error("gomacraft_utility: vanilla_server_join: ブロックの状態の通し番号を手元の並びへ戻せなかった", e);
        }
    }

    /**
     * 通し番号を {@code order} の並びで入れ直す。同じ状態が重なる所(寄せた所)は、数の ID → 状態だけを引けるようにし、
     * 状態 → 数の ID は最初の 1 つにする。
     */
    private static void fill(List<BlockState> order) {
        IdMapper<BlockState> registry = Block.BLOCK_STATE_REGISTRY;
        IdMapperVanillaJoinAccessor accessor = (IdMapperVanillaJoinAccessor) (Object) registry;
        Reference2IntMap<Object> toId = accessor.gomacraftUtility$tToId();
        List<Object> byId = accessor.gomacraftUtility$idToT();
        toId.clear();
        byId.clear();
        for (int id = 0; id < order.size(); id++) {
            BlockState state = order.get(id);
            byId.add(state);
            if (!toId.containsKey(state)) {
                toId.put(state, id);
            }
        }
        accessor.gomacraftUtility$setNextId(order.size());
    }
}
