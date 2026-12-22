package gomacraft.utility.emiae.client;

import appeng.api.stacks.AEKey;
import gomacraft.utility.emiae.RemoteStockCache;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.net.StockPayloads;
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
 * 端末を閉じているときの在庫数(サーバへ問い合わせた答えの写し)。
 *
 * <p>問うのは一覧に見えている品と、その前後のページの品だけ。描画で求められた品を溜め、1 フレームに 1 回
 * ({@link StockBadges} がフレームの終わりに呼ぶ)、間隔が来ていれば送る。間隔の決まりは {@link RemoteStockTiming}
 * (まだ数を出せない品が見えていれば短く —— #107)。サーバが届かないと答えたら、しばらく問わない。
 * ⚠ ここでも EMI の手持ちには何も入れない。
 *
 * <p>⚠ 画面 → サーバの payload には大きさの上限がある(Minecraft の custom payload は 32767 バイト。越えると送る側で
 * 組み立てに失敗し、接続ごと切れうる)。品の鍵は成分(エンチャント・中身など)で大きくなるので、1 回の問いは
 * {@link #QUERY_BUDGET_BYTES} に収まる分だけ送り、残りは次の回へ回す。1 品で {@link #KEY_LIMIT_BYTES} を越える品は問わない。
 */
public final class RemoteStock {
    static final RemoteStockCache<AEKey> CACHE = RemoteStockTiming.newCache(StockPayloads.MAX_KEYS);
    /** 1 回の問いの鍵の大きさの合計の上限(32767 バイトの上限に、数え方の違いの余裕を持たせる)。 */
    static final int QUERY_BUDGET_BYTES = 24000;
    /** 1 品の鍵の大きさの上限(これを越える品は、在庫数を出さない)。 */
    static final int KEY_LIMIT_BYTES = 4000;
    /** 大きすぎて問わない品(つながりが変わったら捨てる)。 */
    private static final Set<AEKey> TOO_BIG = Collections.synchronizedSet(new HashSet<>());
    private static ClientPacketListener connection;

    private RemoteStock() {
    }

    /** 描画から: 品の数(知らなければ null)。知らない・古い品は次の問い合わせに入る。 */
    static StockIndex.Stock get(AEKey key, long now) {
        if (TOO_BIG.contains(key)) {
            return null;
        }
        return CACHE.get(key, now);
    }

    /** 描画から: すぐ見えそうな品(前後のページ)を先読みに溜める。 */
    static void prefetch(AEKey key, long now) {
        if (key != null && !TOO_BIG.contains(key)) {
            CACHE.prefetch(key, now);
        }
    }

    /**
     * その品について、待っても答えが変わらないか(#89 の描き分け): 大きすぎて問わない品、サーバにこの Mod の口が無い、
     * サーバが届かないと答えた、または答えを知っている。
     */
    static boolean answered(AEKey key, long now) {
        if (TOO_BIG.contains(key)) {
            return true;
        }
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current == null || current != connection || !current.hasChannel(StockPayloads.Query.TYPE)) {
            // 口が無い。つながりが替わった直後(まだ一度も flush していない)も、待たない
            return true;
        }
        return CACHE.answered(key, now);
    }

    /** フレームの終わりに: 溜まった品を、間隔が来ていれば送る。サーバにこの Mod の口が無ければ何もしない。 */
    static void flush(long now) {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            // 入り直した・別のサーバへ移った: 前の答えを捨てる
            CACHE.clear();
            TOO_BIG.clear();
            connection = current;
        }
        if (current == null || !current.hasChannel(StockPayloads.Query.TYPE)) {
            return;
        }
        // 端末を手に入れた・持ち替えたら、届かないの答えの後の待ちを解いて、すぐ問う(HeldItems)
        CACHE.held(HeldItems.signature(), now);
        List<AEKey> keys = CACHE.takeDue(now);
        if (keys.isEmpty()) {
            return;
        }
        List<AEKey> send = new ArrayList<>(keys.size());
        List<AEKey> later = new ArrayList<>();
        int total = 0;
        for (AEKey key : keys) {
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
            PacketDistributor.sendToServer(new StockPayloads.Query(send));
        }
    }

    private static int encodedSize(AEKey key, ClientPacketListener connection) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), connection.registryAccess());
        try {
            AEKey.writeKey(buf, key);
            return buf.writerIndex();
        } finally {
            buf.release();
        }
    }

    /** サーバの答え(通信の糸から呼ばれる。NeoForge は既定で主の糸へ回してから呼ぶ)。 */
    public static void accept(StockPayloads.Reply reply) {
        long now = Util.getMillis();
        if (!reply.reachable()) {
            CACHE.unreachable(now);
            return;
        }
        for (StockPayloads.Entry entry : reply.entries()) {
            if (entry.key() != null) {
                CACHE.put(entry.key(), new StockIndex.Stock(entry.stored(), entry.craftable()), now);
            }
        }
    }
}
