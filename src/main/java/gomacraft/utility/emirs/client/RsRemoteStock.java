package gomacraft.utility.emirs.client;

import com.refinedmods.refinedstorage.common.api.support.resource.PlatformResourceKey;
import gomacraft.utility.emiae.RemoteStockCache;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.HeldItems;
import gomacraft.utility.emirs.net.RsStockPayloads;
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
 * 格子の端末を閉じているときの Refined Storage の在庫数(サーバへ問い合わせた答えの写し)。間隔・寿命・大きさの上限・
 * 先読み・フレームの終わりに送る形は、AE2 の側({@code emiae.client.RemoteStock})と同じ値と理由で持つ。
 */
public final class RsRemoteStock {
    static final RemoteStockCache<PlatformResourceKey> CACHE = RemoteStockTiming.newCache(RsStockPayloads.MAX_KEYS);
    /** 1 回の問いの鍵の大きさの合計の上限(custom payload の 32767 バイトに余裕を持たせる)。 */
    static final int QUERY_BUDGET_BYTES = 24000;
    /** 1 品の鍵の大きさの上限(これを越える品は、在庫数を出さない)。 */
    static final int KEY_LIMIT_BYTES = 4000;
    private static final Set<PlatformResourceKey> TOO_BIG = Collections.synchronizedSet(new HashSet<>());
    private static ClientPacketListener connection;

    private RsRemoteStock() {
    }

    /** 描画から: 品の数(知らなければ null)。知らない・古い品は次の問い合わせに入る。 */
    static StockIndex.Stock get(PlatformResourceKey key, long now) {
        if (TOO_BIG.contains(key)) {
            return null;
        }
        return CACHE.get(key, now);
    }

    /** サーバがこの Mod の問い合わせの口を持つか(持たなければ問わないので、答えも来ない)。 */
    static boolean serverAnswers() {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        return current != null && current.hasChannel(RsStockPayloads.Query.TYPE);
    }

    /** 品の答えが来ているか(数が無い答え・届かない答えを含む)。来ていなければ、後の仕組みは描かずに待つ(StockClaims)。 */
    static boolean answered(PlatformResourceKey key, long now) {
        return TOO_BIG.contains(key) || CACHE.answered(key, now);
    }

    /** 描画から: すぐ見えそうな品(前後のページ)を先読みに溜める。 */
    static void prefetch(PlatformResourceKey key, long now) {
        if (key != null && !TOO_BIG.contains(key)) {
            CACHE.prefetch(key, now);
        }
    }

    static void clear() {
        CACHE.clear();
        TOO_BIG.clear();
    }

    /** フレームの終わりに: 溜まった品を、間隔が来ていれば送る。サーバにこの Mod の口が無ければ何もしない。 */
    static void flush(long now) {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            // 入り直した・別のサーバへ移った: 前の答えを捨てる
            clear();
            connection = current;
        }
        if (current == null || !current.hasChannel(RsStockPayloads.Query.TYPE)) {
            return;
        }
        // 端末を手に入れた・持ち替えたら、届かないの答えの後の待ちを解いて、すぐ問う(HeldItems)
        CACHE.held(HeldItems.signature(), now);
        List<PlatformResourceKey> keys = CACHE.takeDue(now);
        if (keys.isEmpty()) {
            return;
        }
        List<PlatformResourceKey> send = new ArrayList<>(keys.size());
        List<PlatformResourceKey> later = new ArrayList<>();
        int total = 0;
        for (PlatformResourceKey key : keys) {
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
            PacketDistributor.sendToServer(new RsStockPayloads.Query(send));
        }
    }

    private static int encodedSize(PlatformResourceKey key, ClientPacketListener connection) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), connection.registryAccess());
        try {
            RsStockPayloads.KEY.encode(buf, key);
            return buf.writerIndex();
        } finally {
            buf.release();
        }
    }

    /** サーバの答え(NeoForge は既定で主の糸へ回してから呼ぶ)。 */
    public static void accept(RsStockPayloads.Reply reply) {
        long now = Util.getMillis();
        if (!reply.reachable()) {
            CACHE.unreachable(now);
            return;
        }
        for (RsStockPayloads.Entry entry : reply.entries()) {
            if (entry.key() != null) {
                CACHE.put(entry.key(), new StockIndex.Stock(entry.stored(), entry.craftable()), now);
            }
        }
    }
}
