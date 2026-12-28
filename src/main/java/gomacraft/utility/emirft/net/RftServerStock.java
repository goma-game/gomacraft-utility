package gomacraft.utility.emirft.net;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.feature.FeatureRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import gomacraft.utility.emiae.QueryGate;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emirft.EmiRftFeatures;
import gomacraft.utility.emiae.net.CuriosStacks;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.StockAnswers;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import mcjty.lib.tileentity.GenericTileEntity;
import mcjty.lib.varia.InventoryTools;
import mcjty.lib.varia.ItemStackTools;
import mcjty.lib.varia.ModuleTools;
import mcjty.rftoolsbase.modules.tablet.TabletModule;
import mcjty.rftoolsbase.modules.tablet.data.TabletData;
import mcjty.rftoolsbase.modules.tablet.items.TabletItem;
import mcjty.rftoolsstorage.modules.craftingmanager.blocks.CraftingManagerTileEntity;
import mcjty.rftoolsstorage.modules.scanner.items.StorageControlModuleItem;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.item.Item;
import net.neoforged.fml.ModList;
import mcjty.rftoolsstorage.modules.scanner.StorageScannerConfiguration;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerContainer;
import mcjty.rftoolsstorage.modules.scanner.blocks.StorageScannerTileEntity;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * サーバの側: RFTools Storage のストレージ スキャナーの在庫数の問い合わせに答える(#132)。
 *
 * <p>どのスキャナーを数えるかは、問いの中身ではなく、サーバの側で決める: スキャナーの画面({@code StorageScannerContainer}。
 * 携帯のタブレットで開いた画面も同じ型)を開いていればそのスキャナー、閉じていれば持っているタブレットのスキャナー
 * ({@link #tabletScanners})。画面の側が送った位置は
 * 信じない。画面が持つスキャナーは、タブレットで開いたときは位置と次元だけを持つ控えなので、その次元と位置から本物を
 * 引き直す(RFTools 自身の通信と同じ引き方。チャンクが読み込まれていなければ届かないと答える)。
 *
 * <p>数えるのは、スキャナーが Alt + クリックの取り出し({@code StorageScannerTileEntity#requestStack} の「全部」の枝 ——
 * RFTools Storage 1.21-6.0.5 の jar で確かめた)で取り出せる倉庫だけ: 経路に入れた({@code isRoutable})、画面から出してよい
 * ({@code isOutputFromGui})、クラフト マネージャーでない倉庫。加えて、問うた人が触れる倉庫だけを数える(RFTools の
 * {@code canPlayerAccess} の判定 —— 設定 {@code scannerNoRestrictions} が入か、そのブロックを壊せるか —— を、問うた人で見る。
 * RFTools の取り出しの「全部」の枝は、この判定をスキャナーの偽のプレイヤーで見るので、ここは RFTools より厳しめ: 守りの
 * Mod でその人が壊せない倉庫は、取り出せても数えない)。チャンクが読み込まれていない倉庫は読まない。品の比べ方は取り出しと
 * 同じ(品と付加のデータ)。「クラフト可」は、その中のクラフト マネージャーが作れる品({@code getCraftables}。スキャナーの画面の「作れる」の
 * 一覧と同じ出どころ)。
 *
 * <p>重さ: RFTools の数え置き({@code countItems} と {@code cachedCounts})は品 1 つごとに全部の倉庫を見直す(覚えるのは
 * 中身の版を持つ RFTools の倉庫だけで、ふつうの箱は毎回全部の枠を読む)。問いは 1 回に {@link RftStockPayloads#MAX_KEYS}
 * 品まであるので、それを品ごとに呼ぶと、倉庫の枠の数 × 品の数を読む。だからここでは、スキャナーごとに全部の枠を 1 回だけ
 * 読んで品ごとの合計の表を作り、問いの品はその表から引く。表は {@link #TABLE_TTL_MS} の間、同じスキャナーを問う人の間で
 * 使い回す(表は倉庫ごとに分けて持ち、触れるかの人ごとの見方は、答えるときに倉庫の単位で 1 回だけ見る —— {@link Table})。1 人あたりの答えは {@link #MIN_INTERVAL_MS} に 1 回まで({@link QueryGate}。
 * 割った問いは預かり、下限が明けた tick で答える —— AE2・Refined Storage の側と同じ)。どれも主の糸で動く。
 */
public final class RftServerStock {
    /** 1 人あたりの問い合わせの間隔の下限(AE2・Refined Storage の側と同じ)。 */
    static final long MIN_INTERVAL_MS = RemoteStockTiming.SERVER_MIN_INTERVAL_MS;
    /**
     * スキャナーごとの合計の表を使い回す間(何人が問っても、1 つのスキャナーを読むのはこの間に 1 回)。画面は数を出している品を
     * この間隔で問い直す({@code RemoteStockTiming#SEND_INTERVAL_MS})ので、それより短くしても新しい数は見えない。閉じた間は
     * タブレットを持っている人みなが問うので、読む回数をここで抑える。
     */
    static final long TABLE_TTL_MS = RemoteStockTiming.SEND_INTERVAL_MS;
    private static final QueryGate<ServerPlayer, RftStockPayloads.Key> GATE =
            new QueryGate<>(MIN_INTERVAL_MS, RftStockPayloads.MAX_KEYS);
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static volatile boolean loggedFailure;
    /** 網の在庫の一覧の channel(#93 の形)。 */
    static final NetworkListChannel LIST_CHANNEL = new NetworkListChannel("rftools");
    /** 答えの組み立ての守り(1 つの問いの例外で、全員の数を止めない —— #240)。 */
    private static final StockAnswers ANSWERS = new StockAnswers("RFTools Storage");
    /** スキャナー → 合計の表(弱い参照。壊したスキャナーを残さない)。 */
    private static final Map<StorageScannerTileEntity, Table> TABLES = new WeakHashMap<>();

    private RftServerStock() {
    }

    /** 機能の初期化(サーバと画面の両方で、通信の口を同じ形で登録する)。 */
    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class,
                event -> Features.guard(EmiRftFeatures.STOCK_QUERY, () -> register(event)));
        // 預かった問いに、下限が明けた tick で答える(預かりが無ければ何もしない)
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(EmiRftFeatures.STOCK_QUERY, RftServerStock::answerHeld));
        // 止めた・動かし直したときに表を捨てる口は持たない: 表はサーバの主の糸だけが触り(設定の画面の糸から消すと、
        // シングルプレイの内蔵サーバの糸と競う)、作り置きは寿命(TABLE_TTL_MS)で切れる
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional: この Mod の無い相手とも接続できる(送る前に相手の口を確かめる)
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(RftStockPayloads.Query.TYPE, RftStockPayloads.Query.CODEC, RftServerStock::handle);
        registrar.playToClient(RftStockPayloads.Reply.TYPE, RftStockPayloads.Reply.CODEC,
                // 受け手の失敗で、描く機能 emi_rft_stock を止めない
                (reply, context) -> Features.guard(EmiRftFeatures.STOCK_QUERY,
                        () -> gomacraft.utility.emirft.client.RftRemoteStock.accept(reply)));
        // 端末を開いていないときの「作れるもの」の一覧(#93 の形)。持っているタブレットのスキャナーを網として名乗る
        NetworkListSources.register(registrar, EmiRftFeatures.STOCK, EmiRftFeatures.STOCK_QUERY, LIST_CHANNEL,
                "RFTools Storage", RftServerStock::tabletScanners, RftServerStock::contents);
    }

    private static void answerHeld() {
        if (!GATE.hasPending()) {
            return;
        }
        GATE.takeDue(Util.getMillis()).forEach((player, keys) -> {
            if (!player.hasDisconnected() && player.connection.hasChannel(RftStockPayloads.Reply.TYPE)) {
                PacketDistributor.sendToPlayer(player, answer(player, keys));
            }
        });
    }

    private static void handle(RftStockPayloads.Query query, IPayloadContext context) {
        Features.guard(EmiRftFeatures.STOCK_QUERY, () -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.connection.hasChannel(RftStockPayloads.Reply.TYPE)) {
                return;
            }
            List<RftStockPayloads.Key> keys = GATE.offer(player, query.keys(), Util.getMillis());
            if (keys != null) {
                context.reply(answer(player, keys));
            }
        });
    }

    /**
     * 答えを作る。スキャナーの画面を開いていればそのスキャナーだけ、閉じていれば持っているタブレットのスキャナーを全部
     * 数え、品ごとに一番多い数で答える(足さない —— 同じ倉庫を 2 つのスキャナーが見ていると二重に数えるため。網の在庫の
     * 一覧の決まり {@code NetworkLists} と同じ)。
     */
    static RftStockPayloads.Reply answer(ServerPlayer player, List<RftStockPayloads.Key> keys) {
        return ANSWERS.orUnreachable(() -> read(player, keys), RftStockPayloads.Reply::unreachable);
    }

    private static RftStockPayloads.Reply read(ServerPlayer player, List<RftStockPayloads.Key> keys) {
        List<StorageScannerTileEntity> scanners = scanners(player);
        if (scanners.isEmpty()) {
            return RftStockPayloads.Reply.unreachable();
        }
        long now = Util.getMillis();
        List<Table> tables = new ArrayList<>(scanners.size());
        List<Set<BlockPos>> allowed = new ArrayList<>(scanners.size());
        for (StorageScannerTileEntity scanner : scanners) {
            // スキャナーごとに閉じ込める: 1 つが読めなくても(倉庫の Mod の例外など)、その分だけ飛ばしてほかは答える
            // (問いの機能ごと FAILED にすると、専用サーバでは全員の数が消える)
            try {
                Table table = table(scanner, now);
                Set<BlockPos> mayTouch = table.allowed(player);
                tables.add(table);
                allowed.add(mayTouch);
            } catch (RuntimeException e) {
                logOnce("スキャナーの在庫を読めないので、そのスキャナーを飛ばす", e);
            }
        }
        if (tables.isEmpty()) {
            return RftStockPayloads.Reply.unreachable();
        }
        List<RftStockPayloads.Entry> entries = new ArrayList<>(Math.min(keys.size(), RftStockPayloads.MAX_KEYS));
        for (RftStockPayloads.Key key : keys) {
            if (entries.size() >= RftStockPayloads.MAX_KEYS) {
                break;
            }
            long stored = 0;
            boolean craftable = false;
            for (int i = 0; i < tables.size(); i++) {
                stored = Math.max(stored, tables.get(i).count(key, allowed.get(i)));
                craftable |= tables.get(i).craftable(key, allowed.get(i));
            }
            entries.add(new RftStockPayloads.Entry(key, stored, craftable));
        }
        return new RftStockPayloads.Reply(true, entries);
    }

    /** 数えるスキャナー: 画面を開いていればそれだけ、閉じていれば持っているタブレットのもの(同じスキャナーは 1 回)。 */
    static List<StorageScannerTileEntity> scanners(ServerPlayer player) {
        StorageScannerTileEntity open = openScanner(player);
        if (open != null) {
            return List.of(open);
        }
        if (player.containerMenu instanceof StorageScannerContainer) {
            // 画面は開いているがスキャナーに届かない(読み込まれていない): タブレットの分へ落とさない
            return List.of();
        }
        return tabletScanners(player);
    }

    /**
     * その人が持ち物(持ち替えの手を含む)か Curios の欄に持つタブレットに入れたストレージ制御のモジュールが指すスキャナー
     * (同じスキャナーは 1 回。読み込まれていないものは数えない)。RFTools がタブレットから画面を開くときと同じ引き方:
     * モジュールの位置と次元({@code ModuleTools})を引き、チャンクが読み込まれていれば開く({@code GuiTools#openRemoteGui}。
     * RFTools Storage 1.21-6.0.5・mcjtylib 1.21-9.0.22 の jar で確かめた)。タブレットはモジュールを中に何枚も持てる
     * ({@code TabletData#stacks})ので、選んでいない枚も数える(AE2・Refined Storage の無線の端末を持ち物から全部数えるのと
     * 同じ見方)。⚠ 読むだけ(タブレットの電力は使わない)。
     */
    static List<StorageScannerTileEntity> tabletScanners(ServerPlayer player) {
        Set<StorageScannerTileEntity> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        List<StorageScannerTileEntity> out = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (!(stack.getItem() instanceof TabletItem)) {
                continue;
            }
            TabletData data = stack.getOrDefault(TabletModule.ITEM_TABLET_DATA.get(), TabletData.EMPTY);
            for (ItemStack module : data.stacks()) {
                if (module == null || !(module.getItem() instanceof StorageControlModuleItem)) {
                    continue;
                }
                try {
                    if (!ModuleTools.hasModuleTarget(module)) {
                        continue;
                    }
                    StorageScannerTileEntity scanner = resolve(player, ModuleTools.getDimensionFromModule(module),
                            ModuleTools.getPositionFromModule(module));
                    if (scanner != null && seen.add(scanner)) {
                        out.add(scanner);
                        if (out.size() >= MAX_SCANNERS) {
                            return out;
                        }
                    }
                } catch (RuntimeException e) {
                    // そのモジュールだけ飛ばす
                    logOnce("タブレットのモジュールの指すスキャナーを引けないので飛ばす", e);
                }
            }
        }
        return out;
    }

    /**
     * 1 人あたりに数えるタブレットのスキャナーの上限(1 回の答えで読む表の数を抑える。持ち物の先の方から数える)。ふつうは
     * 1〜2 個で、上限を越えるのは、タブレットにモジュールを何枚も入れて何枚も持つときだけ。
     */
    static final int MAX_SCANNERS = 8;

    private static void logOnce(String what, RuntimeException e) {
        if (!loggedFailure) {
            loggedFailure = true;
            LOGGER.warn("gomacraft_utility: {}(以後は書かない): {}", what, FeatureRegistry.describe(e));
        }
    }

    /** 持ち物(持ち替えの手を含む)と Curios の欄(ほかの仕組みの側と同じ見方)。 */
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
     * スキャナーの中身(「作れるもの」の一覧 —— 網の在庫の一覧の形)。取り出せる倉庫の合計。⚠ 一覧はスキャナーごとに作って
     * 人の間で使い回すので、人ごとの「触れるか」の見方は入れない(ふつうは全部の倉庫に触れる。守りの Mod で触れない倉庫の
     * 品は、作れるものの判定に入ることがある —— 数の札は人ごとに見る)。
     */
    static List<NetworkListChannel.Entry> contents(StorageScannerTileEntity scanner) {
        Table table = table(scanner, Util.getMillis());
        Map<RftStockPayloads.Key, Long> total = new HashMap<>();
        for (Map<RftStockPayloads.Key, Long> inventory : table.byInventory.values()) {
            inventory.forEach((key, n) -> total.merge(key, n, Long::sum));
        }
        return NetworkListServer.copy(total.entrySet(), total.size(), ROWS);
    }

    private static final NetworkListServer.RowReader<Map.Entry<RftStockPayloads.Key, Long>> ROWS =
            new NetworkListServer.RowReader<>() {
                @Override
                public Item item(Map.Entry<RftStockPayloads.Key, Long> row) {
                    return row.getValue() > 0 ? row.getKey().item() : null;
                }

                @Override
                public DataComponentPatch components(Map.Entry<RftStockPayloads.Key, Long> row) {
                    return row.getKey().components();
                }

                @Override
                public long amount(Map.Entry<RftStockPayloads.Key, Long> row) {
                    return row.getValue();
                }

                @Override
                public int keyHash(Map.Entry<RftStockPayloads.Key, Long> row) {
                    return row.getKey().hashCode();
                }
            };

    /** その人が今開いているスキャナーの画面の、本物のスキャナー(開いていない・読み込まれていなければ null)。 */
    static StorageScannerTileEntity openScanner(ServerPlayer player) {
        if (!(player.containerMenu instanceof StorageScannerContainer menu)) {
            return null;
        }
        GenericTileEntity be = menu.getBe();
        if (!(be instanceof StorageScannerTileEntity shown)) {
            return null;
        }
        return resolve(player, shown.getDimension(), shown.getStorageScannerPos());
    }

    /** 次元と位置から本物のスキャナーを引く(RFTools 自身の通信と同じ。読み込まれていなければ null)。 */
    static StorageScannerTileEntity resolve(ServerPlayer player, ResourceKey<Level> dimension, BlockPos pos) {
        if (dimension == null || pos == null) {
            return null;
        }
        ServerLevel level = player.server.getLevel(dimension);
        if (level == null || !level.isLoaded(pos)) {
            return null;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be instanceof StorageScannerTileEntity scanner && !scanner.isDummy() ? scanner : null;
    }

    /** スキャナーの合計の表(寿命の中なら使い回す)。 */
    private static Table table(StorageScannerTileEntity scanner, long now) {
        Table table = TABLES.get(scanner);
        if (table == null || now - table.madeAt >= TABLE_TTL_MS || now < table.madeAt) {
            table = Table.read(scanner, now);
            TABLES.put(scanner, table);
        }
        return table;
    }

    /**
     * 1 つのスキャナーの、倉庫ごとの品の合計(倉庫ごとに分けて持つのは、触れるかの見方が人ごとだから。読むのは 1 回で、
     * 人ごとに触れる倉庫の分だけを足す)。
     */
    static final class Table {
        final long madeAt;
        final Level level;
        /** 倉庫の位置 → 品 → 数。経路に入れた・画面から出してよい倉庫だけ。 */
        final Map<BlockPos, Map<RftStockPayloads.Key, Long>> byInventory = new HashMap<>();
        /** 倉庫の位置 → そこのクラフト マネージャーが作れる品。 */
        final Map<BlockPos, Set<RftStockPayloads.Key>> craftables = new HashMap<>();

        private Table(long madeAt, Level level) {
            this.madeAt = madeAt;
            this.level = level;
        }

        static Table read(StorageScannerTileEntity scanner, long now) {
            Level level = scanner.getLevel();
            Table table = new Table(now, level);
            if (level == null) {
                return table;
            }
            scanner.getAllInventories().forEach(pos -> {
                // 読み込まれていない倉庫は読まない(主の糸でチャンクを読み込ませない。取り出しても届かない)
                if (!scanner.isRoutable(pos) || !scanner.isOutputFromGui(pos) || !level.isLoaded(pos)) {
                    return;
                }
                BlockEntity be = level.getBlockEntity(pos);
                if (be == null) {
                    return;
                }
                if (be instanceof CraftingManagerTileEntity manager) {
                    // クラフト マネージャーは作れる品だけを持つ。中の枠は数えない(取り出しも、この倉庫を飛ばす ——
                    // requestStack の絞り込み)
                    Set<RftStockPayloads.Key> made = new HashSet<>();
                    for (ItemStack stack : manager.getCraftables()) {
                        RftStockPayloads.Key key = RftStockPayloads.Key.of(stack);
                        if (key != null) {
                            made.add(key);
                        }
                    }
                    table.craftables.put(pos, made);
                    return;
                }
                Map<RftStockPayloads.Key, Long> counts = new HashMap<>();
                int size = InventoryTools.getInventorySize(be);
                for (int i = 0; i < size; i++) {
                    ItemStack stack = ItemStackTools.getStack(be, i);
                    RftStockPayloads.Key key = RftStockPayloads.Key.of(stack);
                    if (key != null) {
                        counts.merge(key, (long) stack.getCount(), Long::sum);
                    }
                }
                if (!counts.isEmpty()) {
                    table.byInventory.put(pos, counts);
                }
            });
            return table;
        }

        /** その人が触れる倉庫(答えるたびに 1 回だけ見る)。 */
        Set<BlockPos> allowed(ServerPlayer player) {
            Set<BlockPos> out = new HashSet<>();
            for (BlockPos pos : byInventory.keySet()) {
                if (canAccess(player, pos)) {
                    out.add(pos);
                }
            }
            for (BlockPos pos : craftables.keySet()) {
                if (!out.contains(pos) && canAccess(player, pos)) {
                    out.add(pos);
                }
            }
            return out;
        }

        long count(RftStockPayloads.Key key, Set<BlockPos> allowed) {
            long total = 0;
            for (Map.Entry<BlockPos, Map<RftStockPayloads.Key, Long>> e : byInventory.entrySet()) {
                Long n = e.getValue().get(key);
                if (n != null && allowed.contains(e.getKey())) {
                    total += n;
                }
            }
            return total;
        }

        boolean craftable(RftStockPayloads.Key key, Set<BlockPos> allowed) {
            for (Map.Entry<BlockPos, Set<RftStockPayloads.Key>> e : craftables.entrySet()) {
                if (e.getValue().contains(key) && allowed.contains(e.getKey())) {
                    return true;
                }
            }
            return false;
        }

        /**
         * RFTools の {@code StorageScannerTileEntity#canPlayerAccess} の判定(1.21-6.0.5 の jar で確かめた)を、問うた人で見る
         * (RFTools の取り出しの「全部」の枝はスキャナーの偽のプレイヤーで見るので、ここは RFTools より厳しめ)。
         */
        private boolean canAccess(ServerPlayer player, BlockPos pos) {
            // 表は少し前に読んだものなので、その後に倉庫のチャンクが外れていれば触れない扱いにする(ブロックを引いて、
            // 主の糸でチャンクを読み込ませない)
            if (!level.isLoaded(pos)) {
                return false;
            }
            if (StorageScannerConfiguration.scannerNoRestrictions.get()) {
                return true;
            }
            return level.getBlockState(pos).canEntityDestroy(level, pos, player);
        }
    }
}
