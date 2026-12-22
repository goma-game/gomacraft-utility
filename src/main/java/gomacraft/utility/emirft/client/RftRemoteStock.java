package gomacraft.utility.emirft.client;

import gomacraft.utility.emiae.RemoteStockCache;
import gomacraft.utility.emiae.RemoteStockTiming;
import gomacraft.utility.emiae.StockIndex;
import gomacraft.utility.emiae.client.HeldItems;
import gomacraft.utility.emirft.RftReplyGate;
import gomacraft.utility.emirft.net.RftStockPayloads;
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
 * RFTools Storage のスキャナーの在庫数(サーバへ問い合わせた答えの写し。#132)。間隔・寿命・大きさの上限・先読み・
 * フレームの終わりに送る形は、Refined Storage の側({@code emirs.client.RsRemoteStock})と同じ値と理由で持つ。
 */
public final class RftRemoteStock {
    static final RemoteStockCache<RftStockPayloads.Key> CACHE = RemoteStockTiming.newCache(RftStockPayloads.MAX_KEYS);
    /** 1 回の問いの鍵の大きさの合計の上限(custom payload の 32767 バイトに余裕を持たせる)。 */
    static final int QUERY_BUDGET_BYTES = 24000;
    /** 1 品の鍵の大きさの上限(これを越える品は、在庫数を出さない)。 */
    static final int KEY_LIMIT_BYTES = 4000;
    private static final Set<RftStockPayloads.Key> TOO_BIG = Collections.synchronizedSet(new HashSet<>());
    private static final RftReplyGate REPLY_GATE = new RftReplyGate(
            RemoteStockTiming.SERVER_MIN_INTERVAL_MS, RemoteStockTiming.REPLY_TIMEOUT_MS);
    private static ClientPacketListener connection;

    private RftRemoteStock() {
    }

    /** 描画から: 品の数(知らなければ null)。知らない・古い品は次の問い合わせに入る。 */
    static StockIndex.Stock get(RftStockPayloads.Key key, long now) {
        if (TOO_BIG.contains(key)) {
            return null;
        }
        return CACHE.get(key, now);
    }

    /** 描画から: すぐ見えそうな品(前後のページ)を先読みに溜める。 */
    static void prefetch(RftStockPayloads.Key key, long now) {
        if (key != null && !TOO_BIG.contains(key)) {
            CACHE.prefetch(key, now);
        }
    }

    /**
     * その品の答えを知っているか(Alt + クリックが、在庫に無いのか、まだ問うている途中なのかを分ける)。サーバが届かないと
     * 答えている間は偽(写しの {@code answered} は真を返すが、在庫に無いとは分からない)。鍵が大きすぎて問わない品は、答えを
     * 知っている扱い(数は出さない —— Refined Storage の側 {@code RsRemoteStock} と同じ。待たせ続けない)。
     */
    static boolean answered(RftStockPayloads.Key key, long now) {
        return key != null && !unreachable && (TOO_BIG.contains(key) || CACHE.answered(key, now));
    }

    /** サーバが最後に、届くスキャナーが無いと答えたか(次の届く答え・捨てるまで)。 */
    static boolean unreachable() {
        return unreachable;
    }

    private static volatile boolean unreachable;

    static void clear() {
        CACHE.clear();
        TOO_BIG.clear();
        unreachable = false;
        REPLY_GATE.onClear();
    }

    /** サーバがこの Mod の問い合わせの口を持つか。 */
    static boolean serverAnswers() {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        return current != null && current.hasChannel(RftStockPayloads.Query.TYPE);
    }

    /** フレームの終わりに: 溜まった品を、間隔が来ていれば送る。サーバにこの Mod の口が無ければ何もしない。 */
    static void flush(long now) {
        ClientPacketListener current = Minecraft.getInstance().getConnection();
        if (current != connection) {
            // 入り直した・別のサーバへ移った: 前の答えを捨てる
            clear();
            REPLY_GATE.reset();
            connection = current;
        }
        if (current == null || !current.hasChannel(RftStockPayloads.Query.TYPE)) {
            return;
        }
        // 端末を手に入れた・持ち替えたら、届かないの答えの後の待ちを解いて、すぐ問う(HeldItems)
        CACHE.held(HeldItems.signature(), now);
        if (!REPLY_GATE.canSend(now)) {
            return;
        }
        List<RftStockPayloads.Key> keys = CACHE.takeDue(now);
        if (keys.isEmpty()) {
            return;
        }
        List<RftStockPayloads.Key> send = new ArrayList<>(keys.size());
        List<RftStockPayloads.Key> later = new ArrayList<>();
        int total = 0;
        for (RftStockPayloads.Key key : keys) {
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
            PacketDistributor.sendToServer(new RftStockPayloads.Query(send));
            REPLY_GATE.onSend(now);
        }
    }

    private static int encodedSize(RftStockPayloads.Key key, ClientPacketListener connection) {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), connection.registryAccess());
        try {
            RftStockPayloads.Key.CODEC.encode(buf, key);
            return buf.writerIndex();
        } finally {
            buf.release();
        }
    }

    /** サーバの答え(NeoForge は既定で主の糸へ回してから呼ぶ)。 */
    public static void accept(RftStockPayloads.Reply reply) {
        long now = Util.getMillis();
        if (!REPLY_GATE.acceptReply(now)) {
            return;
        }
        if (!reply.reachable()) {
            CACHE.unreachable(now);
            unreachable = true;
            return;
        }
        unreachable = false;
        for (RftStockPayloads.Entry entry : reply.entries()) {
            if (entry.key() != null) {
                CACHE.put(entry.key(), new StockIndex.Stock(entry.stored(), entry.craftable()), now);
            }
        }
    }
}
