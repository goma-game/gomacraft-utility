package gomacraft.utility.emiae.net;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.WirelessTerminalMenuHost;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.locator.MenuLocators;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.StockAnswers;
import it.unimi.dsi.fastutil.objects.Object2LongMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import gomacraft.utility.emiae.QueryGate;
import gomacraft.utility.emiae.RemoteStockTiming;
import net.minecraft.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * サーバの側: 端末を閉じている人の在庫数の問い合わせに答える。
 *
 * <p>答えるのは、その人が持つワイヤレスの端末が<b>今つながる</b>ネットワークだけ(持ち主の決定:
 * 端末が実際につながる所なら見せる)。つながるかは、端末の Mod 自身の判定に任せる: 端末の item から AE2 の
 * 端末の host を作り({@code IMenuItem#getMenuHost})、その接続の状態({@code getLinkStatus})と、つながる先の口
 * ({@code getActionableNode})を読む。AE2 の端末ならアクセスポイントの範囲と電力、ae2wtlib の端末なら量子ブリッジの
 * カードの道もその Mod の判定で入る(判定を写さない)。
 * ⚠ host を作るときの電力: AE2 の端末は試しの引き出しだけで減らない。ae2wtlib の端末は、量子ブリッジにつながって
 * いる間、接続の確かめ({@code consumeIdlePower(SIMULATE)})の中で端末の充電を進める処理が走り、ネットワークの
 * 電力を引く(ae2wtlib の仕組み。問いの間隔の下限 1 秒に 1 回まで)。
 * ⚠ 1 つの端末の判定で例外が出ても(アドオンの端末の作りの違いなど)、その端末だけを飛ばす。機能ごと止めると、
 * 全員の在庫数が再起動まで消えるため。在庫の数を読む所の例外も同じ理由で、その問いだけを「届かない」で返す
 * ({@link StockAnswers} —— #240)。
 *
 * <p>同じ機能が、端末を開いていないときの「作れるもの」のための網の在庫の一覧も答える(#93。channel {@link #LIST_CHANNEL}。
 * こちらは持っている端末がつながる網を全部探す —— {@link #reachableGrids}。重さと大きさの扱いは
 * {@code netlist.NetworkListServer})。在庫の数は今までどおり、最初に見つかった 1 つの網で答える。
 *
 * <p>重さ: 1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで、1 回に {@link StockPayloads#MAX_KEYS} 品まで。
 * 1 品は AE2 の集計({@code getCachedInventory})とパターンの表を 1 回ずつ引くだけ。
 * ⚠ ただし AE2 は、ネットワークに在庫の見張り(レベルエミッタなど)が無いと集計を毎 tick 捨て、引かれたときに
 * 全部の倉庫をなめて作り直す({@code StorageService#onServerEndTick})。そのとき 1 回の問い合わせの重さは、
 * 端末を開いている人の 1 tick 分と同じ程度になる。間隔の下限はそのために長めに取る。
 */
public final class ServerStock {
    /**
     * 1 人あたりの問い合わせの間隔の下限(1 秒)。これより早い問い合わせは預かり、下限が明けた最初の tick に答える
     * ({@link QueryGate}。#107 の前は黙って捨てていた)。⚠ tick ではなく時刻で数える(画面はミリ秒で数えて送る。tick で
     * 数えると、TPS が落ちたときに下限を割り続ける)。
     */
    static final long MIN_INTERVAL_MS = RemoteStockTiming.SERVER_MIN_INTERVAL_MS;
    private static final QueryGate<ServerPlayer, AEKey> GATE = new QueryGate<>(MIN_INTERVAL_MS, StockPayloads.MAX_KEYS);
    /** 網の在庫の一覧の channel(#93)。 */
    static final NetworkListChannel LIST_CHANNEL = new NetworkListChannel("ae");
    /** 答えの組み立ての守り(1 つの問いの例外で、全員の数を止めない —— #240)。 */
    private static final StockAnswers ANSWERS = new StockAnswers("AE2");

    private ServerStock() {
    }

    /** 機能の初期化(サーバと画面の両方で、通信の口を同じ形で登録する)。 */
    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class,
                event -> Features.guard(EmiAeFeatures.STOCK_QUERY, () -> register(event)));
        // 預かった問いに、下限が明けた tick で答える(預かりが無ければ何もしない)
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(EmiAeFeatures.STOCK_QUERY, ServerStock::answerHeld));
    }

    private static void answerHeld() {
        if (!GATE.hasPending()) {
            return;
        }
        GATE.takeDue(Util.getMillis()).forEach((player, keys) -> {
            if (!player.hasDisconnected() && player.connection.hasChannel(StockPayloads.Reply.TYPE)) {
                PacketDistributor.sendToPlayer(player, answer(player, keys));
            }
        });
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional: この Mod の無い相手とも接続できる(送る前に相手の口を確かめる)
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(StockPayloads.Query.TYPE, StockPayloads.Query.CODEC, ServerStock::handle);
        registrar.playToClient(StockPayloads.Reply.TYPE, StockPayloads.Reply.CODEC,
                // 通信の受け手は通信の機能の守りで包む(受け手の失敗で、描く機能 emi_ae_stock を止めない)
                (reply, context) -> Features.guard(EmiAeFeatures.STOCK_QUERY,
                        () -> gomacraft.utility.emiae.client.RemoteStock.accept(reply)));
        // 端末を開いていないときの「作れるもの」の一覧(#93)。同じ機能が答える(切ってあれば答えない)
        NetworkListSources.register(registrar, EmiAeFeatures.STOCK, EmiAeFeatures.STOCK_QUERY, LIST_CHANNEL, "AE2",
                ServerStock::reachableGrids, ServerStock::contents);
    }

    private static void handle(StockPayloads.Query query, IPayloadContext context) {
        Features.guard(EmiAeFeatures.STOCK_QUERY, () -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.connection.hasChannel(StockPayloads.Reply.TYPE)) {
                return;
            }
            List<AEKey> keys = GATE.offer(player, query.keys(), Util.getMillis());
            if (keys != null) {
                context.reply(answer(player, keys));
            }
        });
    }

    /** 答えを作る(自己検査からも呼ぶ)。 */
    public static StockPayloads.Reply answer(ServerPlayer player, List<AEKey> keys) {
        return answer(() -> reachableGrid(player), keys);
    }

    /** 網の見つけ方を受け取る形(自己検査が、例外を投げる網を渡す)。 */
    public static StockPayloads.Reply answer(Supplier<IGrid> network, List<AEKey> keys) {
        return ANSWERS.orUnreachable(() -> read(network.get(), keys), StockPayloads.Reply::unreachable);
    }

    private static StockPayloads.Reply read(IGrid grid, List<AEKey> keys) {
        if (grid == null) {
            return StockPayloads.Reply.unreachable();
        }
        KeyCounter inventory = inventory(grid);
        var crafting = grid.getCraftingService();
        List<StockPayloads.Entry> entries = new ArrayList<>(Math.min(keys.size(), StockPayloads.MAX_KEYS));
        for (AEKey key : keys) {
            if (entries.size() >= StockPayloads.MAX_KEYS) {
                break;
            }
            entries.add(new StockPayloads.Entry(key, inventory.get(key), crafting.isCraftable(key)));
        }
        return new StockPayloads.Reply(true, entries);
    }

    /**
     * 網の在庫の集計。⚠ AE2 は集める前に「更新済み」の印を付ける({@code StorageService#updateCachedStacks})ので、途中で
     * 例外が出ると、同じ tick の次の問いに集めかけの少ない数を返す。印を戻してから投げ直す({@code invalidateCache} は
     * AE2 の公開の API で、印を戻すだけ。集め直すのは次に引いたとき)。
     */
    private static KeyCounter inventory(IGrid grid) {
        IStorageService storage = grid.getStorageService();
        try {
            return storage.getCachedInventory();
        } catch (RuntimeException e) {
            storage.invalidateCache();
            throw e;
        }
    }

    /** その人が今、ワイヤレスの端末で開けるネットワーク(無ければ null。在庫の数は、最初に見つかった 1 つで答える)。 */
    static IGrid reachableGrid(ServerPlayer player) {
        List<IGrid> grids = grids(player, true);
        return grids.isEmpty() ? null : grids.get(0);
    }

    /**
     * その人が持つワイヤレスの端末が今つながるネットワークを全部(「作れるもの」の一覧 —— #93。同じ網は呼び手が 1 回に
     * まとめる)。
     */
    public static List<IGrid> reachableGrids(ServerPlayer player) {
        return grids(player, false);
    }

    private static List<IGrid> grids(ServerPlayer player, boolean firstOnly) {
        List<IGrid> grids = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (!(stack.getItem() instanceof WirelessTerminalItem terminal)) {
                continue;
            }
            try {
                // 端末の Mod 自身の判定(AE2 は範囲と電力、ae2wtlib は量子ブリッジのカードも)。host は作るときに
                // 接続を調べる(WirelessTerminalMenuHost の組み立て)
                if (terminal.getMenuHost(player, MenuLocators.forStack(stack), null) instanceof WirelessTerminalMenuHost<?> host
                        && host.getLinkStatus().connected()) {
                    IGridNode node = host.getActionableNode();
                    if (node != null && node.getGrid() != null) {
                        grids.add(node.getGrid());
                        if (firstOnly) {
                            return grids;
                        }
                    }
                }
            } catch (RuntimeException e) {
                // その端末だけ飛ばす。ログは品の種類ごとに最初の 1 回だけ(問いのたびに書かない)
                String item = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
                if (LOGGED_TERMINALS.add(item)) {
                    LOGGER.warn("gomacraft_utility: ワイヤレスの端末 {} の接続を調べられないので飛ばす(以後この品は書かない): {}",
                            item, FeatureRegistry.describe(e));
                }
            }
        }
        return grids;
    }

    /** 網の中身(在庫が 1 以上のアイテム)。「作れるもの」の一覧に使う。主の糸で呼ぶ(AE2 の数え表は糸に安全でない)。 */
    static List<NetworkListChannel.Entry> contents(IGrid grid) {
        return entries(inventory(grid));
    }

    /**
     * 数え表の写し(自己検査が重さを測るためにも呼ぶ)。印は AE2 の鍵が控えている {@code hashCode} を使う(品と成分から
     * 作り、鍵を作るときに 1 回だけ数える)。
     */
    public static List<NetworkListChannel.Entry> entries(KeyCounter inventory) {
        return NetworkListServer.copy(inventory, inventory.size(), AE_ROWS);
    }

    private static final NetworkListServer.RowReader<Object2LongMap.Entry<AEKey>> AE_ROWS =
            new NetworkListServer.RowReader<>() {
                @Override
                public Item item(Object2LongMap.Entry<AEKey> row) {
                    return row.getKey() instanceof AEItemKey key && row.getLongValue() > 0 ? key.getItem() : null;
                }

                @Override
                public DataComponentPatch components(Object2LongMap.Entry<AEKey> row) {
                    return ((AEItemKey) row.getKey()).getReadOnlyStack().getComponentsPatch();
                }

                @Override
                public long amount(Object2LongMap.Entry<AEKey> row) {
                    return row.getLongValue();
                }

                @Override
                public int keyHash(Object2LongMap.Entry<AEKey> row) {
                    return row.getKey().hashCode();
                }
            };

    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final Set<String> LOGGED_TERMINALS = ConcurrentHashMap.newKeySet();

    private static List<ItemStack> carried(ServerPlayer player) {
        List<ItemStack> stacks = new ArrayList<>();
        var inventory = player.getInventory();
        stacks.addAll(inventory.items);
        stacks.addAll(inventory.offhand);
        if (ModList.get().isLoaded("curios")) {
            stacks.addAll(CuriosStacks.of(player));
        }
        return stacks;
    }
}
