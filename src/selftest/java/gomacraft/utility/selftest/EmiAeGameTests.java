package gomacraft.utility.selftest;

import appeng.api.stacks.AEItemKey;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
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

    @GameTest(template = "empty")
    public static void networkListFindsNoNetworkWithoutATerminal(GameTestHelper helper) {
        // 「作れるもの」の網の一覧(#93)も、在庫の数と同じ判定で網を探す。端末を持たない人には網が無い
        var player = FakePlayerFactory.getMinecraft(helper.getLevel());
        helper.assertTrue(ServerStock.reachableGrids(player).isEmpty(), "端末を持たない人に網が見つかった");
        helper.succeed();
    }

    /**
     * 大きな網(品の上限いっぱい)の一覧の作り置きの重さを測る(主の糸で走る)。1 回目は全部の品を書き出し、2 回目は品が 1 つ
     * 変わっただけなので、その区画の品だけを書き出す。所要はログに書く(値は PR に写す。速さで落とすと CI が揺れるので、
     * 書き出した品の数で区画ごとの作り直しを確かめる)。
     */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void networkListSnapshotOfALargeNetwork(GameTestHelper helper) {
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).toList();
        int total = NetworkListState.MAX_ENTRIES;
        List<NetworkListChannel.Entry> entries = new ArrayList<>(total);
        for (int i = 0; i < total; i++) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("n", i);
            DataComponentPatch patch = DataComponentPatch.builder()
                    .set(DataComponents.CUSTOM_DATA, CustomData.of(tag)).build();
            entries.add(new NetworkListChannel.Entry(items.get(i % items.size()), patch, 1 + i % 20));
        }
        var registries = helper.getLevel().registryAccess();
        long t0 = System.nanoTime();
        NetworkListServer.Snapshot first = NetworkListServer.build(entries, registries, null, 0);
        long t1 = System.nanoTime();
        // 品を 1 つ足す(1 つの区画だけが変わる)
        List<NetworkListChannel.Entry> changed = new ArrayList<>(entries.subList(1, total));
        changed.add(new NetworkListChannel.Entry(items.get(0), DataComponentPatch.EMPTY, 3));
        long t2 = System.nanoTime();
        NetworkListServer.Snapshot second = NetworkListServer.build(changed, registries, first, 1);
        long t3 = System.nanoTime();
        LOGGER.info("gomacraft_utility selftest: network list snapshot of {} entries ({} kinds of item): full {} ms"
                + " (encoded {}), one change {} ms (encoded {})", total, items.size(), (t1 - t0) / 1_000_000,
                first.encoded(), (t3 - t2) / 1_000_000, second.encoded());
        helper.assertFalse(first.truncated(), "上限ちょうどで打ち切った");
        helper.assertTrue(first.encoded() == total, "1 回目は全部を書き出すはず: " + first.encoded());
        helper.assertTrue(second.encoded() < total / 8,
                "品が 1 つ変わっただけで多くの区画を書き出した: " + second.encoded());
        int parts = 0;
        for (var section : first.parts()) {
            parts += section.size();
        }
        helper.assertTrue(parts >= ListParts.SECTIONS / 2, "区画に分かれていない: " + parts);
        helper.succeed();
    }

    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
}
