package gomacraft.utility.emirs.net;

import com.refinedmods.refinedstorage.api.network.Network;
import com.refinedmods.refinedstorage.api.network.autocrafting.AutocraftingNetworkComponent;
import com.refinedmods.refinedstorage.api.network.energy.EnergyNetworkComponent;
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.security.SecurityHelper;
import com.refinedmods.refinedstorage.common.api.support.network.item.NetworkItemContext;
import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import com.refinedmods.refinedstorage.common.api.support.slotreference.SlotReference;
import com.refinedmods.refinedstorage.common.api.support.slotreference.SlotReferenceFactory;
import com.refinedmods.refinedstorage.common.grid.WirelessGridItem;
import com.refinedmods.refinedstorage.common.security.BuiltinPermission;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emiae.net.CuriosStacks;
import gomacraft.utility.emirs.EmiRsFeatures;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.StockAnswers;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import gomacraft.utility.emiae.QueryGate;
import gomacraft.utility.emiae.RemoteStockTiming;
import net.minecraft.Util;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 格子の端末を閉じている人の、Refined Storage の在庫数の問い合わせに答える(#89)。
 *
 * <p>答えるのは、その人が持つワイヤレスの格子が<b>今つながる</b>ネットワークだけ(AE2 の側と同じ線)。つながるかは
 * Refined Storage 自身の判定に任せ、Refined Storage がワイヤレスの格子を開くときと同じ順で見る:
 * {@code NetworkItemHelper#createContext} で接続を作り、端末の電力({@code isActive})、紐付け先のチャンクが読み込まれて
 * いて送信機の範囲に入っているか({@code resolveNetwork})、ネットワークの電力、権限({@code BuiltinPermission.OPEN})。
 * ⚠ 読むだけ。端末の電力は減らさない({@code drainEnergy} を呼ばない)。
 *
 * <p>重さ: 1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで、1 回に {@link RsStockPayloads#MAX_KEYS} 品まで。1 品は
 * Refined Storage の集計({@code RootStorage#get})を 1 回引くだけ(中の表を引く)。自動クラフトの可否は、出力の集合を
 * 1 回だけ取って引く。
 */
public final class RsServerStock {
    /** 1 人あたりの問い合わせの間隔の下限(時刻で数える。割った問いは預かって後で答える。AE2 の側と同じ理由)。 */
    static final long MIN_INTERVAL_MS = RemoteStockTiming.SERVER_MIN_INTERVAL_MS;
    private static final QueryGate<ServerPlayer, PlatformResourceKey> GATE =
            new QueryGate<>(MIN_INTERVAL_MS, RsStockPayloads.MAX_KEYS);
    /** 網の在庫の一覧の channel(#93)。 */
    static final NetworkListChannel LIST_CHANNEL = new NetworkListChannel("rs");
    /** 答えの組み立ての守り(1 つの問いの例外で、全員の数を止めない —— #240)。 */
    private static final StockAnswers ANSWERS = new StockAnswers("Refined Storage");
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final Set<String> LOGGED_TERMINALS = ConcurrentHashMap.newKeySet();

    private RsServerStock() {
    }

    /** 機能の初期化(サーバと画面の両方で、通信の口を同じ形で登録する)。 */
    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class,
                event -> Features.guard(EmiRsFeatures.STOCK_QUERY, () -> register(event)));
        // 預かった問いに、下限が明けた tick で答える(預かりが無ければ何もしない)
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(EmiRsFeatures.STOCK_QUERY, RsServerStock::answerHeld));
    }

    private static void answerHeld() {
        if (!GATE.hasPending()) {
            return;
        }
        GATE.takeDue(Util.getMillis()).forEach((player, keys) -> {
            if (!player.hasDisconnected() && player.connection.hasChannel(RsStockPayloads.Reply.TYPE)) {
                PacketDistributor.sendToPlayer(player, answer(player, keys));
            }
        });
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional: この Mod の無い相手とも接続できる(送る前に相手の口を確かめる)
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(RsStockPayloads.Query.TYPE, RsStockPayloads.Query.CODEC, RsServerStock::handle);
        registrar.playToClient(RsStockPayloads.Reply.TYPE, RsStockPayloads.Reply.CODEC,
                // 受け手の失敗で、描く機能 emi_rs_stock を止めない
                (reply, context) -> Features.guard(EmiRsFeatures.STOCK_QUERY,
                        () -> gomacraft.utility.emirs.client.RsRemoteStock.accept(reply)));
        // 端末を開いていないときの「作れるもの」の一覧(#93)。同じ機能が答える(切ってあれば答えない)
        NetworkListSources.register(registrar, EmiRsFeatures.STOCK, EmiRsFeatures.STOCK_QUERY, LIST_CHANNEL,
                "Refined Storage", RsServerStock::reachableNetworks, RsServerStock::contents);
    }

    private static void handle(RsStockPayloads.Query query, IPayloadContext context) {
        Features.guard(EmiRsFeatures.STOCK_QUERY, () -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.connection.hasChannel(RsStockPayloads.Reply.TYPE)) {
                return;
            }
            List<PlatformResourceKey> keys = GATE.offer(player, query.keys(), Util.getMillis());
            if (keys != null) {
                context.reply(answer(player, keys));
            }
        });
    }

    /** 答えを作る。 */
    public static RsStockPayloads.Reply answer(ServerPlayer player, List<PlatformResourceKey> keys) {
        return ANSWERS.orUnreachable(() -> read(player, keys), RsStockPayloads.Reply::unreachable);
    }

    private static RsStockPayloads.Reply read(ServerPlayer player, List<PlatformResourceKey> keys) {
        Network network = reachableNetwork(player);
        if (network == null) {
            return RsStockPayloads.Reply.unreachable();
        }
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        AutocraftingNetworkComponent autocrafting = network.getComponent(AutocraftingNetworkComponent.class);
        Set<ResourceKey> outputs = autocrafting == null ? Set.of() : autocrafting.getOutputs();
        List<RsStockPayloads.Entry> entries = new ArrayList<>(Math.min(keys.size(), RsStockPayloads.MAX_KEYS));
        for (PlatformResourceKey key : keys) {
            if (entries.size() >= RsStockPayloads.MAX_KEYS) {
                break;
            }
            long stored = storage == null ? 0 : storage.get(key);
            entries.add(new RsStockPayloads.Entry(key, stored, outputs.contains(key)));
        }
        return new RsStockPayloads.Reply(true, entries);
    }

    /** その人が今、ワイヤレスの格子で開けるネットワーク(無ければ null。在庫の数は、最初に見つかった 1 つで答える)。 */
    static Network reachableNetwork(ServerPlayer player) {
        List<Network> networks = networks(player, true);
        return networks.isEmpty() ? null : networks.get(0);
    }

    /**
     * その人が持つワイヤレスの格子が今つながるネットワークを全部(「作れるもの」の一覧 —— #93。同じ網は呼び手が 1 回に
     * まとめる)。
     */
    static List<Network> reachableNetworks(ServerPlayer player) {
        return networks(player, false);
    }

    /** 網の中身(在庫が 1 以上の品。液体などは数えない)。「作れるもの」の一覧に使う。 */
    static List<NetworkListChannel.Entry> contents(Network network) {
        StorageNetworkComponent storage = network.getComponent(StorageNetworkComponent.class);
        if (storage == null) {
            return List.of();
        }
        var all = storage.getAll();
        return NetworkListServer.copy(all, all.size(), RS_ROWS);
    }

    private static final NetworkListServer.RowReader<ResourceAmount> RS_ROWS = new NetworkListServer.RowReader<>() {
        @Override
        public Item item(ResourceAmount row) {
            return row.resource() instanceof ItemResource item && row.amount() > 0 ? item.item() : null;
        }

        @Override
        public DataComponentPatch components(ResourceAmount row) {
            return ((ItemResource) row.resource()).components();
        }

        @Override
        public long amount(ResourceAmount row) {
            return row.amount();
        }

        @Override
        public int keyHash(ResourceAmount row) {
            // Refined Storage の鍵は控えを持たないので、ここで数える(品と成分から作る)
            return row.resource().hashCode();
        }
    };

    private static List<Network> networks(ServerPlayer player, boolean firstOnly) {
        List<Network> out = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (!(stack.getItem() instanceof WirelessGridItem)) {
                continue;
            }
            try {
                NetworkItemContext context = RefinedStorageApi.INSTANCE.getNetworkItemHelper()
                        .createContext(stack, player, new HeldStack(stack));
                if (!context.isActive()) {
                    continue;
                }
                Optional<Network> network = context.resolveNetwork();
                if (network.isPresent() && powered(network.get())
                        && SecurityHelper.isAllowed(player, BuiltinPermission.OPEN, network.get())) {
                    out.add(network.get());
                    if (firstOnly) {
                        return out;
                    }
                }
            } catch (RuntimeException e) {
                // その端末だけ飛ばす。ログは品の種類ごとに最初の 1 回だけ
                String item = String.valueOf(BuiltInRegistries.ITEM.getKey(stack.getItem()));
                if (LOGGED_TERMINALS.add(item)) {
                    LOGGER.warn("gomacraft_utility: ワイヤレスの格子 {} の接続を調べられないので飛ばす(以後この品は書かない): {}",
                            item, FeatureRegistry.describe(e));
                }
            }
        }
        return out;
    }

    /** ネットワークに電力があるか(Refined Storage の格子の {@code isGridActive} と同じ見方)。 */
    private static boolean powered(Network network) {
        if (!RefinedStorageApi.INSTANCE.isEnergyRequired()) {
            return true;
        }
        EnergyNetworkComponent energy = network.getComponent(EnergyNetworkComponent.class);
        return energy != null && energy.getStored() > 0;
    }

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

    /**
     * 調べている端末そのものを指す枠。Refined Storage の接続は、端末の電力を読むときにだけ枠を引く({@code isActive})。
     * ⚠ 画面を開く・保存するのには使わない(枠の作り方 {@link #getFactory} を持たない)。
     */
    private record HeldStack(ItemStack stack) implements SlotReference {
        @Override
        public boolean isDisabledSlot(int slot) {
            return false;
        }

        @Override
        public Optional<ItemStack> resolve(Player player) {
            return Optional.of(stack);
        }

        @Override
        public SlotReferenceFactory getFactory() {
            throw new UnsupportedOperationException("gomacraft_utility: 問い合わせの枠は保存しない");
        }
    }
}
