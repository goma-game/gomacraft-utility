package gomacraft.utility.emiocc.net;

import com.klikli_dev.occultism.api.common.blockentity.IStorageController;
import com.klikli_dev.occultism.common.blockentity.StorageControllerBlockEntity;
import com.klikli_dev.occultism.common.item.storage.StorageRemoteItem;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emiae.QueryGate;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.net.CuriosStacks;
import gomacraft.utility.emiocc.EmiOccFeatures;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.StockAnswers;
import it.unimi.dsi.fastutil.objects.Object2LongOpenCustomHashMap;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: Occultism の倉庫の端末を閉じている人の、ストレージリモート(携帯の端末)がつながる倉庫の在庫数の問い合わせに
 * 答える(#124)。QIO の側({@code emiqio.net.QioServerStock})と同じ形。
 *
 * <p>答えるのは、その人が<b>持ち物(持ち替えの手を含む)か Curios の欄(全部)</b>に持つストレージリモートが、開いたら見せる
 * 倉庫だけ(AE2・Refined Storage・QIO の携帯の端末と同じ見方)。倉庫の引き方は Occultism がストレージリモートを開くときと
 * 同じ部品({@code StorageRemoteItem#getStorageController}: 品の紐付け先の印 {@code LINKED_STORAGE_CONTROLLER} から、その
 * ディメンションのその位置の倉庫を引く)を使い、⚠ 読むだけにする(1.227.0 の jar で確かめた):
 *
 * <ul>
 *   <li>チャンクを読み込ませない: 引く部品({@code BlockEntityUtil#get})は {@code Level#isLoaded} を見て、読み込まれていない
 *       位置は引かない(開くときの {@code use} も {@code hasChunkAt} で断る)。だから倉庫のチャンクが読み込まれていなければ
 *       「届かない」と答える。</li>
 *   <li>権限: Occultism の倉庫には持ち主・権限の仕組みが無く、ストレージリモートで開くときも、紐付けがあり倉庫が引ければ
 *       誰でも開ける({@code use}・{@code MessageOpenStorageRemote})。ここも同じ線で、それより広く読まない(紐付けた
 *       ストレージリモートを持たない人の倉庫は読まない)。</li>
 *   <li>読むだけ: 品ごとの数は倉庫の鍵の表を引くだけ({@code MapItemStackHandler#get})。網の一覧と、倉庫の実装が違うとき
 *       に使う {@code IStorageController#getStacks} は、倉庫の作り置きの欄({@code usedItemTypes}・{@code usedTotalItemCount})
 *       を同じ値で書き直すが、倉庫の中身・ワールドのデータは変えない。</li>
 * </ul>
 *
 * <p>複数のストレージリモートを持つときは、品ごとに倉庫のうち一番多い数で答える(同じ倉庫は 1 回だけ数える)。網の在庫の
 * 一覧(「作れるもの」—— #93 の形)も同じ倉庫を名乗る。
 *
 * <p>重さ: 1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで、1 回に {@link OccStockPayloads#MAX_KEYS} 品まで。1 品は、
 * Occultism の倉庫({@code StorageControllerBlockEntity})なら鍵の表を 1 回引くだけ。ほかの実装の倉庫(在れば)だけ、1 回の答えで
 * 中身の写し({@code getStacks}。品の種類の数だけ)を 1 回作り、品はその表から引く。
 */
public final class OccServerStock {
    static final long MIN_INTERVAL_MS = RemoteStockTiming.SERVER_MIN_INTERVAL_MS;
    private static final QueryGate<ServerPlayer, NetworkListChannel.ItemKey> GATE =
            new QueryGate<>(MIN_INTERVAL_MS, OccStockPayloads.MAX_KEYS);
    /** 網の在庫の一覧の channel(#93 の形)。 */
    static final NetworkListChannel LIST_CHANNEL = new NetworkListChannel("occultism");
    /** 答えの組み立ての守り(1 つの問いの例外で、全員の数を止めない —— #240)。 */
    private static final StockAnswers ANSWERS = new StockAnswers("Occultism");
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static volatile boolean loggedFailure;

    private OccServerStock() {
    }

    /** 機能の初期化(サーバと画面の両方で、通信の口を同じ形で登録する)。 */
    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class,
                event -> Features.guard(EmiOccFeatures.STOCK_QUERY, () -> register(event)));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(EmiOccFeatures.STOCK_QUERY, OccServerStock::answerHeld));
    }

    private static void answerHeld() {
        if (!GATE.hasPending()) {
            return;
        }
        GATE.takeDue(Util.getMillis()).forEach((player, keys) -> {
            if (!player.hasDisconnected() && player.connection.hasChannel(OccStockPayloads.Reply.TYPE)) {
                PacketDistributor.sendToPlayer(player, answer(player, keys));
            }
        });
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional: この Mod の無い相手とも接続できる(送る前に相手の口を確かめる)
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(OccStockPayloads.Query.TYPE, OccStockPayloads.Query.CODEC, OccServerStock::handle);
        registrar.playToClient(OccStockPayloads.Reply.TYPE, OccStockPayloads.Reply.CODEC,
                // 受け手の失敗で、描く機能 emi_occ_stock を止めない
                (reply, context) -> Features.guard(EmiOccFeatures.STOCK_QUERY,
                        () -> gomacraft.utility.emiocc.client.OccRemoteStock.accept(reply)));
        // 端末を開いていないときの「作れるもの」の一覧(#93 の形)。同じ機能が答える(切ってあれば答えない)
        NetworkListSources.register(registrar, EmiOccFeatures.STOCK, EmiOccFeatures.STOCK_QUERY, LIST_CHANNEL,
                "Occultism", OccServerStock::controllers, OccServerStock::contents);
    }

    private static void handle(OccStockPayloads.Query query, IPayloadContext context) {
        Features.guard(EmiOccFeatures.STOCK_QUERY, () -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.connection.hasChannel(OccStockPayloads.Reply.TYPE)) {
                return;
            }
            List<NetworkListChannel.ItemKey> keys = GATE.offer(player, query.keys(), Util.getMillis());
            if (keys != null) {
                context.reply(answer(player, keys));
            }
        });
    }

    /** 答えを作る(品ごとに、届く倉庫のうち一番多い数)。 */
    static OccStockPayloads.Reply answer(ServerPlayer player, List<NetworkListChannel.ItemKey> keys) {
        return ANSWERS.orUnreachable(() -> read(player, keys), OccStockPayloads.Reply::unreachable);
    }

    private static OccStockPayloads.Reply read(ServerPlayer player, List<NetworkListChannel.ItemKey> keys) {
        List<IStorageController> controllers = controllers(player);
        if (controllers.isEmpty()) {
            return OccStockPayloads.Reply.unreachable();
        }
        List<ToLongFunction<ItemStack>> counters = new ArrayList<>(controllers.size());
        for (IStorageController controller : controllers) {
            ToLongFunction<ItemStack> counter = counter(controller);
            if (counter != null) {
                counters.add(counter);
            }
        }
        List<OccStockPayloads.Entry> entries = new ArrayList<>(Math.min(keys.size(), OccStockPayloads.MAX_KEYS));
        for (NetworkListChannel.ItemKey key : keys) {
            if (entries.size() >= OccStockPayloads.MAX_KEYS) {
                break;
            }
            entries.add(new OccStockPayloads.Entry(key, stored(counters, key)));
        }
        return new OccStockPayloads.Reply(true, entries);
    }

    /**
     * 倉庫の品ごとの数の引き方。Occultism の倉庫なら鍵の表を引くだけ(品と成分で比べる —— {@code ItemStackKey})。ほかの実装
     * なら中身の写しの表を作る。読めなければ null(その倉庫だけ数えない)。
     */
    private static ToLongFunction<ItemStack> counter(IStorageController controller) {
        if (controller instanceof StorageControllerBlockEntity be && be.itemStackHandler != null) {
            return stack -> be.itemStackHandler.get(stack);
        }
        Object2LongOpenCustomHashMap<ItemStack> table = table(controller);
        return table == null ? null : table::getLong;
    }

    /** 倉庫の中身の表(品と成分 → 数)。読めなければ null(その倉庫だけ数えない)。 */
    private static Object2LongOpenCustomHashMap<ItemStack> table(IStorageController controller) {
        try {
            Object2LongOpenCustomHashMap<ItemStack> table =
                    new Object2LongOpenCustomHashMap<>(ItemStackLinkedSet.TYPE_AND_TAG);
            for (ItemStack stack : controller.getStacks()) {
                if (stack != null && !stack.isEmpty()) {
                    table.addTo(stack, stack.getCount());
                }
            }
            return table;
        } catch (RuntimeException e) {
            logOnce("Occultism の倉庫の中身を読めないので数えない", e);
            return null;
        }
    }

    /** 1 品の数(届く倉庫のうち一番多い数)。その品だけ読めない(成分が壊れているなど)ときは 0 で答え、ほかの品は答える。 */
    private static long stored(List<ToLongFunction<ItemStack>> counters, NetworkListChannel.ItemKey key) {
        try {
            ItemStack stack = new ItemStack(key.item().builtInRegistryHolder(), 1, key.components());
            long stored = 0;
            for (ToLongFunction<ItemStack> counter : counters) {
                stored = Math.max(stored, counter.applyAsLong(stack));
            }
            return stored;
        } catch (RuntimeException e) {
            logOnce("Occultism の在庫数を読めない品を 0 で答える", e);
            return 0;
        }
    }

    /** 倉庫の中身(在庫が 1 以上の品)。「作れるもの」の一覧に使う(主の糸で写す)。 */
    static List<NetworkListChannel.Entry> contents(IStorageController controller) {
        List<ItemStack> all = controller.getStacks();
        return NetworkListServer.copy(all, all.size(), OCC_ROWS);
    }

    private static final NetworkListServer.RowReader<ItemStack> OCC_ROWS = new NetworkListServer.RowReader<>() {
        @Override
        public Item item(ItemStack row) {
            return row != null && !row.isEmpty() ? row.getItem() : null;
        }

        @Override
        public DataComponentPatch components(ItemStack row) {
            return row.getComponentsPatch();
        }

        @Override
        public long amount(ItemStack row) {
            return row.getCount();
        }

        @Override
        public int keyHash(ItemStack row) {
            // getStacks は品ごとに写しを作るので控えが無い。品と成分から作る
            return ItemStack.hashItemAndComponents(row);
        }
    };

    /** その人が持ち物か Curios の欄に持つストレージリモートが開いたら見せる倉庫(同じ倉庫は 1 回だけ)。 */
    static List<IStorageController> controllers(ServerPlayer player) {
        Map<IStorageController, Boolean> seen = new IdentityHashMap<>();
        List<IStorageController> out = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (!(stack.getItem() instanceof StorageRemoteItem)) {
                continue;
            }
            try {
                IStorageController controller = StorageRemoteItem.getStorageController(stack, player.level());
                if (controller != null && seen.put(controller, Boolean.TRUE) == null) {
                    out.add(controller);
                }
            } catch (RuntimeException e) {
                // その品だけ飛ばす
                logOnce("ストレージリモートの倉庫を調べられないので飛ばす", e);
            }
        }
        return out;
    }

    private static void logOnce(String what, RuntimeException e) {
        if (!loggedFailure) {
            loggedFailure = true;
            LOGGER.warn("gomacraft_utility: {}(以後は書かない): {}", what, FeatureRegistry.describe(e));
        }
    }

    /** 持ち物(持ち替えの手を含む)と Curios の欄(QIO の側と同じ見方)。 */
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
