package gomacraft.utility.emiae.client;

import gomacraft.utility.emiae.net.CuriosStacks;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/**
 * 手持ちの品の組の印(端末を閉じているときの在庫の問い合わせが、端末を手に入れた・持ち替えた瞬間を知るため。
 * {@code RemoteStockCache#held})。AE2・Refined Storage・QIO・Occultism・RFTools の在庫の問い合わせで共有する。
 *
 * <p>見る欄は、サーバが端末を探す欄と同じ(持ち物・防具・左手・Curios の枠)。印は品の種類の組だけで作る(数・成分は
 * 入れない): 掘って拾う・使って減るたびに変わると問い直しが増え、端末の電気の量(成分)は使うたびに変わるので。
 * 同じ種類の端末を別の網の端末へ持ち替えたときは変わらない(その分は今までどおり、答えの寿命で問い直す)。
 *
 * <p>重さ: 1 tick に 1 回だけ数え、同じ tick の中の問い合わせは覚えた印を返す。
 */
public final class HeldItems {
    private static final IntOpenHashSet SEEN = new IntOpenHashSet();
    private static Player countedFor;
    private static long countedTick = Long.MIN_VALUE;
    private static long signature;

    private HeldItems() {
    }

    /** 今の手持ちの品の組の印(人がいなければ 0)。 */
    public static long signature() {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) {
            countedFor = null;
            return 0;
        }
        long tick = player.tickCount;
        if (player == countedFor && tick == countedTick) {
            return signature;
        }
        countedFor = player;
        countedTick = tick;
        SEEN.clear();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            add(inventory.getItem(i));
        }
        if (ModList.get().isLoaded("curios")) {
            for (ItemStack stack : CuriosStacks.of(player)) {
                add(stack);
            }
        }
        signature = of(SEEN);
        return signature;
    }

    private static void add(ItemStack stack) {
        if (!stack.isEmpty()) {
            SEEN.add(BuiltInRegistries.ITEM.getId(stack.getItem()));
        }
    }

    /** 品の番号の組から、並びに依らない印を作る(試験から呼ぶ)。 */
    static long of(IntOpenHashSet ids) {
        long sum = 0;
        var it = ids.iterator();
        while (it.hasNext()) {
            sum += mix(it.nextInt());
        }
        return sum ^ ids.size();
    }

    private static long mix(int id) {
        long z = id * 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
