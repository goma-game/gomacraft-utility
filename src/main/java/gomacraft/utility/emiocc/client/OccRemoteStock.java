package gomacraft.utility.emiocc.client;

import gomacraft.utility.emiae.RemoteStockCache;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.HeldItems;
import gomacraft.utility.emiocc.net.OccStockPayloads;
import gomacraft.utility.netlist.NetworkListChannel;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Occultism の倉庫の端末を閉じているときの、ストレージリモートがつながる倉庫の在庫数(サーバへ問い合わせた答えの写し)
 * (#124)。間隔・寿命・大きさの上限・先読み・フレームの終わりに送る形は、QIO の側({@code emiqio.client.QioRemoteStock})と
 * 同じ値と理由で持つ。
 */
public final class OccRemoteStock {
    static final RemoteStockCache<NetworkListChannel.ItemKey> CACHE =
            RemoteStockTiming.newCache(OccStockPayloads.MAX_KEYS);
    /** 1 回の問いの鍵の大きさの合計の上限(custom payload の 32767 バイトに余裕を持たせる)。 */
    static final int QUERY_BUDGET_BYTES = 24000;
    /** 1 品の鍵の大きさの上限(これを越える品は、在庫数を出さない)。 */
    static final int KEY_LIMIT_BYTES = 4000;
    private static final Set<NetworkListChannel.ItemKey> TOO_BIG = Collections.synchronizedSet(new HashSet<>());
    private static ClientPacketListener connection;

    private OccRemoteStock() {
    }

    /** 描画から: 品の数(知らなければ null)。知らない・古い品は次の問い合わせに入る。 */
    static StockIndex.Stock get(NetworkListChannel.ItemKey key, long now) {
        if (TOO_BIG.contains(key)) {
            return null;
        }
        return CACHE.get(key, now);
    }

    /** 品の答えが来ているか(数が無い答え・届かない答えを含む)。来ていなければ、後の仕組みは描かずに待つ(StockClaims)。 */
    static boolean answered(NetworkListChannel.ItemKey key, long now) {
        return TOO_BIG.contains(key) || CACHE.answered(key, now);
    }

    /** 描画から: すぐ見えそうな品(前後のページ)を先読みに溜める。 */
    static void prefetch(NetworkListChannel.ItemKey key, long now) {
        if (key != null && !TOO_BIG.contains(key)) {
            CACHE.prefetch(key, now);
        }
    }

    static void clear() {
        CACHE.clear();
        TOO_BIG.clear();
    }

    /** サーバがこの Mod の問い合わせの口を持つか。 */
    static boolean serverAnswers() {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        return current != null && current.hasChannel(OccStockPayloads.Query.TYPE);
    }

    /** フレームの終わりに: 溜まった品を、間隔が来ていれば送る。サーバにこの Mod の口が無ければ何もしない。 */
    static void flush(long now) {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            // 入り直した・別のサーバへ移った: 前の答えを捨てる
            clear();
            connection = current;
        }
        if (current == null || !current.hasChannel(OccStockPayloads.Query.TYPE)) {
            return;
        }
        // 端末を手に入れた・持ち替えたら、届かないの答えの後の待ちを解いて、すぐ問う(HeldItems)
        CACHE.held(HeldItems.signature(), now);
        List<NetworkListChannel.ItemKey> keys = CACHE.takeDue(now);
        if (keys.isEmpty()) {
            return;
        }
        List<NetworkListChannel.ItemKey> send = new ArrayList<>(keys.size());
        List<NetworkListChannel.ItemKey> later = new ArrayList<>();
        int total = 0;
        for (NetworkListChannel.ItemKey key : keys) {
            int size = encodedSize(key, current);
            if (size > KEY_LIMIT_BYTES) {
                TOO_BIG.add(key);
            } else if (total + size > QUERY_BUDGET_BYTES) {
                later.add(key);
            } else {
                send.add(key);
                total += size;
            }
        }
        CACHE.putBack(later);
        if (!send.isEmpty()) {
            PacketDistributor.sendToServer(new OccStockPayloads.Query(send));
        }
    }

    private static int encodedSize(NetworkListChannel.ItemKey key, ClientPacketListener connection) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), connection.registryAccess());
        try {
            OccStockPayloads.KEY.encode(buf, key);
            return buf.writerIndex();
        } finally {
            buf.release();
        }
    }

    /** サーバの答え(NeoForge は既定で主の糸へ回してから呼ぶ)。 */
    public static void accept(OccStockPayloads.Reply reply) {
        long now = Util.getMillis();
        if (!reply.reachable()) {
            CACHE.unreachable(now);
            return;
        }
        for (OccStockPayloads.Entry entry : reply.entries()) {
            if (entry.key() != null) {
                CACHE.put(entry.key(), new StockIndex.Stock(entry.stored(), false), now);
            }
        }
    }
}
