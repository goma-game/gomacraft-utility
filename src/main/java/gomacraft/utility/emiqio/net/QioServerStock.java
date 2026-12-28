package gomacraft.utility.emiqio.net;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emiae.QueryGate;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.net.CuriosStacks;
import gomacraft.utility.emiqio.EmiQioFeatures;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListSources;
import gomacraft.utility.netlist.StockAnswers;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mekanism.api.security.IItemSecurityUtils;
import mekanism.api.security.SecurityMode;
import mekanism.common.attachments.FrequencyAware;
import mekanism.common.content.qio.QIOFrequency;
import mekanism.common.item.ItemPortableQIODashboard;
import mekanism.common.lib.frequency.Frequency;
import mekanism.common.lib.frequency.FrequencyManager;
import mekanism.common.lib.frequency.FrequencyType;
import mekanism.common.lib.security.SecurityFrequency;
import mekanism.common.registries.MekanismDataComponents;
import net.minecraft.Util;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
 * サーバの側: QIO の画面を閉じている人の、携帯の QIO の在庫数の問い合わせに答える(#121)。Refined Storage の側
 * ({@code emirs.net.RsServerStock})と同じ形。
 *
 * <p>答えるのは、その人が<b>持ち物(持ち替えの手を含む)か Curios の欄(全部)</b>に持つ携帯の QIO が、開いたら見せる周波数
 * だけ(AE2・Refined Storage の無線の端末と同じ見方に揃えた —— 持ち主の決定。mekanismcurios は {@code qio} の欄に入れる)。
 * 周波数の引き方は Mekanism が携帯の QIO を開くときと同じにし、⚠ 読むだけにする(Mekanism 10.7.19 の jar で確かめた):
 *
 * <ol>
 *   <li>品の持ち主の確かめ({@code IItemSecurityUtils#canAccess}。開くときの {@code canAccessOrDisplayError} と同じ判定)。</li>
 *   <li>品の周波数の印({@code QIO_FREQUENCY} の成分の {@code identity})から、印の持ち主の帳で周波数を引く
 *       ({@code FrequencyType#getManager(identity, identity.ownerUUID())}。{@code FrequencyAware} が中身を埋めるのと同じ)。</li>
 *   <li>信頼の周波数({@code TRUSTED})で、品の持ち主が周波数の持ち主でなければ、持ち主の信頼の一覧に品の持ち主が在るかを見る。
 *       Mekanism の {@code FrequencyAware#getFrequency} は、ここで外れた品から周波数の成分を消す(品を書き換える)が、ここでは
 *       消さずに飛ばすだけにする。</li>
 * </ol>
 *
 * <p>複数の携帯の QIO を持つときは、品ごとに周波数のうち一番多い数で答える(同じ周波数は 1 回だけ数える)。網の在庫の一覧
 * (「作れるもの」—— #93 の形)も同じ周波数を名乗る。
 *
 * <p>重さ: 1 人あたり {@link #MIN_INTERVAL_MS} に 1 回まで、1 回に {@link QioStockPayloads#MAX_KEYS} 品まで。1 品は周波数の
 * 表を 1 回引くだけ({@code QIOFrequency#getStored})。
 */
public final class QioServerStock {
    static final long MIN_INTERVAL_MS = RemoteStockTiming.SERVER_MIN_INTERVAL_MS;
    private static final QueryGate<ServerPlayer, NetworkListChannel.ItemKey> GATE =
            new QueryGate<>(MIN_INTERVAL_MS, QioStockPayloads.MAX_KEYS);
    /** 網の在庫の一覧の channel(#93 の形)。 */
    static final NetworkListChannel LIST_CHANNEL = new NetworkListChannel("qio");
    /** 答えの組み立ての守り(1 つの問いの例外で、全員の数を止めない —— #240)。 */
    private static final StockAnswers ANSWERS = new StockAnswers("QIO");
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static volatile boolean loggedFailure;

    private QioServerStock() {
    }

    /** 機能の初期化(サーバと画面の両方で、通信の口を同じ形で登録する)。 */
    public static void init(IEventBus modBus) {
        modBus.addListener(RegisterPayloadHandlersEvent.class,
                event -> Features.guard(EmiQioFeatures.STOCK_QUERY, () -> register(event)));
        NeoForge.EVENT_BUS.addListener(ServerTickEvent.Post.class,
                event -> Features.guard(EmiQioFeatures.STOCK_QUERY, QioServerStock::answerHeld));
    }

    private static void answerHeld() {
        if (!GATE.hasPending()) {
            return;
        }
        GATE.takeDue(Util.getMillis()).forEach((player, keys) -> {
            if (!player.hasDisconnected() && player.connection.hasChannel(QioStockPayloads.Reply.TYPE)) {
                PacketDistributor.sendToPlayer(player, answer(player, keys));
            }
        });
    }

    private static void register(RegisterPayloadHandlersEvent event) {
        // optional: この Mod の無い相手とも接続できる(送る前に相手の口を確かめる)
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(QioStockPayloads.Query.TYPE, QioStockPayloads.Query.CODEC, QioServerStock::handle);
        registrar.playToClient(QioStockPayloads.Reply.TYPE, QioStockPayloads.Reply.CODEC,
                // 受け手の失敗で、描く機能 emi_qio_stock を止めない
                (reply, context) -> Features.guard(EmiQioFeatures.STOCK_QUERY,
                        () -> gomacraft.utility.emiqio.client.QioRemoteStock.accept(reply)));
        // 端末を開いていないときの「作れるもの」の一覧(#93 の形)。同じ機能が答える(切ってあれば答えない)
        NetworkListSources.register(registrar, EmiQioFeatures.STOCK, EmiQioFeatures.STOCK_QUERY, LIST_CHANNEL,
                "Mekanism QIO", QioServerStock::frequencies, QioServerStock::contents);
    }

    private static void handle(QioStockPayloads.Query query, IPayloadContext context) {
        Features.guard(EmiQioFeatures.STOCK_QUERY, () -> {
            if (!(context.player() instanceof ServerPlayer player)
                    || !player.connection.hasChannel(QioStockPayloads.Reply.TYPE)) {
                return;
            }
            List<NetworkListChannel.ItemKey> keys = GATE.offer(player, query.keys(), Util.getMillis());
            if (keys != null) {
                context.reply(answer(player, keys));
            }
        });
    }

    /** 答えを作る(品ごとに、届く周波数のうち一番多い数)。 */
    static QioStockPayloads.Reply answer(ServerPlayer player, List<NetworkListChannel.ItemKey> keys) {
        return ANSWERS.orUnreachable(() -> read(player, keys), QioStockPayloads.Reply::unreachable);
    }

    private static QioStockPayloads.Reply read(ServerPlayer player, List<NetworkListChannel.ItemKey> keys) {
        List<QIOFrequency> frequencies = frequencies(player);
        if (frequencies.isEmpty()) {
            return QioStockPayloads.Reply.unreachable();
        }
        List<QioStockPayloads.Entry> entries = new ArrayList<>(Math.min(keys.size(), QioStockPayloads.MAX_KEYS));
        for (NetworkListChannel.ItemKey key : keys) {
            if (entries.size() >= QioStockPayloads.MAX_KEYS) {
                break;
            }
            entries.add(new QioStockPayloads.Entry(key, stored(frequencies, key)));
        }
        return new QioStockPayloads.Reply(true, entries);
    }

    /** 1 品の数(届く周波数のうち一番多い数)。その品だけ読めない(成分が壊れているなど)ときは 0 で答え、ほかの品は答える。 */
    private static long stored(List<QIOFrequency> frequencies, NetworkListChannel.ItemKey key) {
        try {
            ItemStack stack = new ItemStack(key.item().builtInRegistryHolder(), 1, key.components());
            long stored = 0;
            for (QIOFrequency frequency : frequencies) {
                stored = Math.max(stored, frequency.getStored(stack));
            }
            return stored;
        } catch (RuntimeException e) {
            if (!loggedFailure) {
                loggedFailure = true;
                LOGGER.warn("gomacraft_utility: QIO の在庫数を読めない品を 0 で答える(以後は書かない): {}",
                        FeatureRegistry.describe(e));
            }
            return 0;
        }
    }

    /** 周波数の中身(在庫が 1 以上の品)。「作れるもの」の一覧に使う(主の糸で写す)。 */
    static List<NetworkListChannel.Entry> contents(QIOFrequency frequency) {
        var all = frequency.getItemDataMap().values();
        return NetworkListServer.copy(all, all.size(), QIO_ROWS);
    }

    private static final NetworkListServer.RowReader<QIOFrequency.QIOItemTypeData> QIO_ROWS =
            new NetworkListServer.RowReader<>() {
                @Override
                public Item item(QIOFrequency.QIOItemTypeData row) {
                    ItemStack stack = row.getItemType().getInternalStack();
                    return row.getCount() > 0 && !stack.isEmpty() ? stack.getItem() : null;
                }

                @Override
                public DataComponentPatch components(QIOFrequency.QIOItemTypeData row) {
                    return row.getItemType().getInternalStack().getComponentsPatch();
                }

                @Override
                public long amount(QIOFrequency.QIOItemTypeData row) {
                    return row.getCount();
                }

                @Override
                public int keyHash(QIOFrequency.QIOItemTypeData row) {
                    // Mekanism の鍵(HashedItem)は品と成分の印を控えている
                    return row.getItemType().hashCode();
                }
            };

    /** その人が持ち物か Curios の欄に持つ携帯の QIO が開いたら見せる周波数(同じ周波数は 1 回だけ)。 */
    static List<QIOFrequency> frequencies(ServerPlayer player) {
        Map<QIOFrequency, Boolean> seen = new IdentityHashMap<>();
        List<QIOFrequency> out = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (!(stack.getItem() instanceof ItemPortableQIODashboard)) {
                continue;
            }
            try {
                QIOFrequency frequency = frequencyOf(player, stack);
                if (frequency != null && seen.put(frequency, Boolean.TRUE) == null) {
                    out.add(frequency);
                }
            } catch (RuntimeException e) {
                // その品だけ飛ばす。ログは最初の 1 回だけ
                if (!loggedFailure) {
                    loggedFailure = true;
                    LOGGER.warn("gomacraft_utility: 携帯の QIO の周波数を調べられないので飛ばす(以後は書かない): {}",
                            FeatureRegistry.describe(e));
                }
            }
        }
        return out;
    }

    /** 携帯の QIO が開いたら見せる周波数(無い・使えなければ null)。品は書き換えない。 */
    private static QIOFrequency frequencyOf(ServerPlayer player, ItemStack stack) {
        if (!IItemSecurityUtils.INSTANCE.canAccess(player, stack)) {
            return null;
        }
        FrequencyAware<QIOFrequency> aware = stack.get(MekanismDataComponents.QIO_FREQUENCY.get());
        if (aware == null || aware.identity().isEmpty()) {
            return null;
        }
        Frequency.FrequencyIdentity identity = aware.identity().get();
        if (identity.securityMode() != SecurityMode.PUBLIC && identity.ownerUUID() == null) {
            // 私用・信頼の周波数なのに持ち主の無い印: 引く帳が無い(引くと Mekanism が毎回 ERROR を書く)
            return null;
        }
        QIOFrequency frequency = FrequencyType.QIO.getManager(identity, identity.ownerUUID()).getFrequency(identity.key());
        if (frequency == null) {
            return null;
        }
        if (frequency.getSecurity() == SecurityMode.TRUSTED) {
            UUID itemOwner = IItemSecurityUtils.INSTANCE.getOwnerUUID(stack);
            if (itemOwner != null && !frequency.ownerMatches(itemOwner)) {
                FrequencyManager<SecurityFrequency> security =
                        FrequencyType.SECURITY.getManager(frequency.getOwner(), SecurityMode.PUBLIC);
                SecurityFrequency trust = security == null ? null : security.getFrequency(frequency.getOwner());
                if (trust == null || !trust.isTrusted(itemOwner)) {
                    return null;
                }
            }
        }
        return frequency;
    }

    /** 持ち物(持ち替えの手を含む)と Curios の欄(Refined Storage の側と同じ見方)。 */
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
