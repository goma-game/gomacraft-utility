package gomacraft.utility.selftest;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.emiae.net.ServerStock;
import gomacraft.utility.emiae.net.StockPayloads;
import gomacraft.utility.feature.FeatureState;
import gomacraft.utility.feature.FeatureStatus;
import gomacraft.utility.netlist.ListParts;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkListServer;
import gomacraft.utility.netlist.NetworkListState;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 段 2(EMI と AE2)の自己検査。自己検査のサーバは AE2 と EMI を積んで起動する(build.gradle の localRuntime)。
 *
 * <ul>
 *   <li>画面だけの機能は、専用サーバでは {@code off(client only)}(サーバで効いて見えない)。</li>
 *   <li>在庫数の問い合わせの口はサーバで {@code on} で、ワイヤレスの端末を持たない人には「届かない」と答える
 *       (範囲・端末の無い人に在庫を見せない)。</li>
 * </ul>
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class EmiAeGameTests {
    private EmiAeGameTests() {
    }

    @GameTest(template = "empty")
    public static void screenFeaturesAreOffOnTheServer(GameTestHelper helper) {
        for (String id : List.of(EmiAeFeatures.STOCK, EmiAeFeatures.CRAFT_CONFIRM, EmiAeFeatures.QUICK_CRAFT,
                EmiAeFeatures.GRID_CRAFT, EmiAeFeatures.CRAFT_HISTORY, EmiAeFeatures.CRAFTABLES)) {
            Optional<FeatureStatus> status = Features.registry().status(id);
            helper.assertTrue(status.isPresent() && status.get().state() == FeatureState.OFF
                    && "client only".equals(status.get().reason()), id + " は off(client only) のはず: " + status);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stockQueryAnswersUnreachableWithoutATerminal(GameTestHelper helper) {
        Optional<FeatureStatus> status = Features.registry().status(EmiAeFeatures.STOCK_QUERY);
        helper.assertTrue(status.isPresent() && status.get().state() == FeatureState.ON,
                "ae_stock_query は on のはず: " + status);
        // Curios の枠を読む道(CuriosStacks)も、ここで 1 回通す(ae2wtlib の端末は Curios の枠に着けられる)
        helper.assertTrue(ModList.get().isLoaded("curios"), "自己検査に Curios が積まれていない(Curios の道を通らない)");
        // 仮の人は世界に入れない(入れると Curios が仮の接続へ同期を送ろうとして落ちる)
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        StockPayloads.Reply reply = ServerStock.answer(player, List.of(AEItemKey.of(Items.DIAMOND)));
        helper.assertFalse(reply.reachable(), "端末を持たない人に届くと答えた: " + reply);
        helper.assertTrue(reply.entries().isEmpty(), "届かないのに数を答えた: " + reply);
        helper.succeed();
    }

    /**
     * 在庫の読みが例外を投げても(倉庫のアドオンの不具合など)、その問いだけが「届かない」になり、次の問いには答えること
     * (#240)。仮の倉庫は AE2 と同じく、集める前に「更新済み」にする: 印を戻さないと、次の問いが集めかけの数(2)になる。
     * 本番の受け手と同じく {@code Features.guard} の中で呼ぶ: 例外が guard まで届くと機能が FAILED になり、
     * 次の問いの中身は走らない。
     */
    @GameTest(template = "empty")
    public static void aThrowingStorageFailsOnlyThatStockQuery(GameTestHelper helper) {
        AEKey diamond = AEItemKey.of(Items.DIAMOND);
        KeyCounter counter = new KeyCounter();
        boolean[] stale = {true};
        boolean[] threw = {false};
        IStorageService storage = fake(IStorageService.class, Map.of("invalidateCache", () -> {
            stale[0] = true;
            return null;
        }, "getCachedInventory", () -> {
            if (stale[0]) {
                stale[0] = false;
                counter.clear();
                counter.add(diamond, 2);
                if (!threw[0]) {
                    threw[0] = true;
                    throw new IllegalStateException("selftest: 倉庫の例外");
                }
                counter.add(diamond, 3);
            }
            return counter;
        }));
        ICraftingService crafting = fake(ICraftingService.class, Map.of("isCraftable", () -> true));
        IGrid grid = fake(IGrid.class, Map.of("getStorageService", () -> storage, "getCraftingService", () -> crafting));
        List<StockPayloads.Reply> replies = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Features.guard(EmiAeFeatures.STOCK_QUERY,
                    () -> replies.add(ServerStock.answer(() -> grid, List.of(diamond))));
        }
        helper.assertTrue(replies.size() == 2, "例外の後の問いに答えていない(機能ごと止まった): " + replies);
        helper.assertFalse(replies.get(0).reachable(), "例外を投げた問いに「届く」と答えた: " + replies.get(0));
        helper.assertTrue(replies.get(1).reachable()
                && replies.get(1).entries().equals(List.of(new StockPayloads.Entry(diamond, 5, true))),
                "次の問いの答えが違う: " + replies.get(1));
        helper.succeed();
    }

    /** 名前で決めた答えだけを返す仮の部品。答えを決めていないメソッドは例外を投げる。 */
    private static <T> T fake(Class<T> type, Map<String, Supplier<Object>> answers) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> {
            Supplier<Object> answer = answers.get(method.getName());
            if (answer == null) {
                throw new IllegalStateException("selftest: " + method.getName());
            }
            return answer.get();
        }));
    }

    @GameTest(template = "empty")
    public static void networkListFindsNoNetworkWithoutATerminal(GameTestHelper helper) {
        // 「作れるもの」の網の一覧(#93)も、在庫の数と同じ判定で網を探す。端末を持たない人には網が無い
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        helper.assertTrue(ServerStock.reachableGrids(player).isEmpty(), "端末を持たない人に網が見つかった");
        helper.succeed();
    }

    /**
     * 大きな網(品の上限いっぱい。成分の付いた品)の一覧の重さを測る。主の糸に残る分(AE2 の数え表の写し —
     * {@code ServerStock#entries})と、別の糸の分(作り置き — {@code NetworkListServer#build})を分け、温めてから中央値を
     * ログに書く(値は PR に写す。速さで落とすと CI が揺れるので、書き出した品の数で区画ごとの作り直しを確かめる)。
     */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void networkListSnapshotOfALargeNetwork(GameTestHelper helper) {
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).toList();
        int total = NetworkListState.MAX_ENTRIES;
        KeyCounter counter = new KeyCounter();
        for (int i = 0; i < total; i++) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("n", i);
            ItemStack stack = new ItemStack(items.get(i % items.size()));
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            counter.add(AEItemKey.of(stack), 1 + i % 20);
        }
        var registries = helper.getLevel().registryAccess();
        List<NetworkListChannel.Entry> entries = ServerStock.entries(counter);
        // 品を 1 つ足す(1 つの区画だけが変わる)・全部の数を変える(全部の区画が変わる)
        List<NetworkListChannel.Entry> oneMore = new ArrayList<>(entries);
        oneMore.add(NetworkListChannel.Entry.of(items.get(0), DataComponentPatch.EMPTY, 3, 1));
        oneMore.remove(0);
        List<NetworkListChannel.Entry> allChanged = new ArrayList<>(entries.size());
        for (NetworkListChannel.Entry e : entries) {
            allChanged.add(new NetworkListChannel.Entry(e.item(), e.components(), e.amount() % 9 + 1, e.itemId(),
                    e.keyHash()));
        }
        NetworkListServer.Snapshot first = NetworkListServer.build(entries, registries, null, 0);
        long copy = median(() -> ServerStock.entries(counter));
        long full = median(() -> NetworkListServer.build(entries, registries, null, 0));
        long same = median(() -> NetworkListServer.build(entries, registries, first, 0));
        long one = median(() -> NetworkListServer.build(oneMore, registries, first, 0));
        long many = median(() -> NetworkListServer.build(allChanged, registries, first, 0));
        NetworkListServer.Snapshot unchanged = NetworkListServer.build(entries, registries, first, 0);
        NetworkListServer.Snapshot second = NetworkListServer.build(oneMore, registries, first, 0);
        NetworkListServer.Snapshot every = NetworkListServer.build(allChanged, registries, first, 0);
        LOGGER.info("gomacraft_utility selftest: network list of {} entries ({} kinds of item), median of 7 after warm-up:"
                + " main thread copy {} us; worker: first {} us (encoded {}), unchanged {} us (encoded {}),"
                + " one change {} us (encoded {}), all sections changed {} us (encoded {})",
                total, items.size(), copy, full, first.encoded(), same, unchanged.encoded(), one, second.encoded(),
                many, every.encoded());
        helper.assertTrue(entries.size() == total, "写しの品の数が合わない: " + entries.size());
        // 上限を越える網: 主の糸の写しも上限で打ち切る(品の番号の小さい品から、同じ番号の品はまとめて)
        KeyCounter over = new KeyCounter();
        over.addAll(counter);
        for (int i = 0; i < 500; i++) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("extra", i);
            ItemStack stack = new ItemStack(items.get(i % items.size()));
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
            over.add(AEItemKey.of(stack), 1);
        }
        long overCopy = median(() -> ServerStock.entries(over));
        List<NetworkListChannel.Entry> cut = ServerStock.entries(over);
        LOGGER.info("gomacraft_utility selftest: network list over the limit ({} rows): main thread copy {} us, kept {}",
                over.size(), overCopy, cut.size());
        helper.assertTrue(cut.size() <= total && cut.size() > total / 2, "上限で打ち切っていない: " + cut.size());
        helper.assertFalse(first.truncated(), "上限ちょうどで打ち切った");
        helper.assertTrue(first.encoded() == total, "1 回目は全部を書き出すはず: " + first.encoded());
        helper.assertTrue(unchanged.encoded() == 0, "何も変わらないのに書き出した: " + unchanged.encoded());
        helper.assertTrue(second.encoded() < total / 8,
                "品が 1 つ変わっただけで多くの区画を書き出した: " + second.encoded());
        int parts = 0;
        for (var section : first.parts()) {
            parts += section.size();
        }
        helper.assertTrue(parts >= ListParts.SECTIONS / 2, "区画に分かれていない: " + parts);
        helper.succeed();
    }

    /** 3 回温めてから 7 回測った中央値(マイクロ秒)。 */
    private static long median(Runnable run) {
        for (int i = 0; i < 3; i++) {
            run.run();
        }
        long[] times = new long[7];
        for (int i = 0; i < times.length; i++) {
            long t = System.nanoTime();
            run.run();
            times[i] = (System.nanoTime() - t) / 1000;
        }
        java.util.Arrays.sort(times);
        return times[times.length / 2];
    }

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
}
