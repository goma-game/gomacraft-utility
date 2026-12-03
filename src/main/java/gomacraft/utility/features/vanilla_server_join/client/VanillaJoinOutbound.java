package gomacraft.utility.features.vanilla_server_join.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.VanillaRecipeBook;
import io.netty.channel.Channel;
import io.netty.util.AttributeKey;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundRecipeBookChangeSettingsPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NeoForge でないサーバとの接続で、相手の知らない物を送らないための絞り(理由は {@code VanillaServerJoin})。
 *
 * <p>NeoForge の断りを通した接続に印を付け({@link #mark})、印の在る接続でだけ絞る。⚠ 印は接続が切れるまで残し、
 * 機能を設定で切った・FAILED になった後も絞り続ける。絞りを止めると、Mod の通信が NeoForge の例外で呼び手ごと落ち、
 * Mod の物が相手へ届いて切断される(入った時点で、すでに NeoForge の守りの外にいるため)。だからこの絞りは
 * {@code Features.guard} を通さず、自分で例外を受けて 1 行出す。
 *
 * <p>絞るのは、NeoForge が接続に付けた種類({@link ChannelAttributes#getConnectionType})が「NeoForge でない」間だけ。
 * プロキシの中で NeoForge のサーバへ移れば、設定の段のやり直しで種類が付け直され、ここは何もしない。
 */
public final class VanillaJoinOutbound {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final String VANILLA = "minecraft";
    private static final AttributeKey<Boolean> BYPASSED = AttributeKey.valueOf("gomacraft_utility:vanilla_server_join");
    /** 名前空間付きの id の形(Mod の物の参照を、物の中身を符号にした結果から拾う)。 */
    private static final Pattern ID = Pattern.compile("!?([a-z0-9_.-]+):[a-z0-9_./-]+");
    /** 捨てた口・物を 1 度だけログに出す(同じものを毎 tick 送る Mod で、ログを埋めない)。上限を持つ。 */
    private static final Set<String> LOGGED = ConcurrentHashMap.newKeySet();
    private static final int LOGGED_MAX = 256;

    private VanillaJoinOutbound() {
    }

    /** 相手が NeoForge でない接続へ入るとき、断りを通すか(機能が有効か)を接続に書く。設定の段のやり直しごとに書き直す。 */
    public static void mark(Connection connection, boolean bypassed) {
        Channel channel = connection.channel();
        if (channel != null) {
            channel.attr(BYPASSED).set(bypassed);
        }
    }

    /** NeoForge の断りを通した接続か(接続が切れるまで、機能を切っても印は残る)。送るたびに呼ぶので軽く、投げない。 */
    public static boolean isMarked(Connection connection) {
        return isMarked(connection.channel());
    }

    /** {@link #isMarked(Connection)} の通信の層から問う形(符号にする所は接続ではなく channel を持つ)。 */
    public static boolean isMarked(Channel channel) {
        return channel != null && Boolean.TRUE.equals(channel.attr(BYPASSED).get());
    }

    /**
     * 送る前の絞り。そのまま送るなら {@code packet}、送らないなら {@code null}、Mod の物を抜いて送るなら作り直した
     * packet を返す。例外は投げない(判定が落ちたら 1 行出して、通信の口なら捨て、それ以外はそのまま送る)。
     */
    public static Packet<?> filter(ClientCommonPacketListener listener, Connection connection, Packet<?> packet) {
        try {
            if (ChannelAttributes.getConnectionType(connection) != ConnectionType.OTHER) {
                return packet;
            }
            if (packet instanceof ServerboundCustomPayloadPacket custom) {
                if (VanillaJoinPayloadFailures.hasFailedEncode(connection.channel(), custom.payload().type().id())) {
                    // この接続で符号にできなかった口(#169)。送り直しても直らないので、符号にする前に捨てる
                    return null;
                }
                return filterPayload(listener, custom);
            }
            if (packet instanceof ServerboundSetCreativeModeSlotPacket creative) {
                if (isVanilla(listener, creative.itemStack())) {
                    return packet;
                }
                logOnce("creative:" + itemId(creative.itemStack()),
                        "NeoForge でないサーバへ、クリエイティブの欄の Mod の物 {} を送らない", itemId(creative.itemStack()));
                return null;
            }
            if (packet instanceof ServerboundContainerClickPacket click) {
                return filterClick(listener, click);
            }
            if (packet instanceof ServerboundRecipeBookChangeSettingsPacket recipeBook
                    && !VanillaRecipeBook.isVanillaType(recipeBook.getBookType())) {
                // 種類は enum の番号で送る。Mod が足した種類の番号は、相手が読めずに切断する(#155)
                logOnce("recipe_book:" + recipeBook.getBookType(),
                        "NeoForge でないサーバへ、Mod のレシピ帳の種類 {} の設定を送らない", recipeBook.getBookType());
                return null;
            }
            return packet;
        } catch (RuntimeException e) {
            logOnce("error:" + packet.getClass().getName(), "送る前の絞りが落ちた({})", e.toString());
            // 通信の口は、そのまま送ると NeoForge が例外を投げて呼び手が落ちるので捨てる。ほかは元のとおり送る
            return packet instanceof ServerboundCustomPayloadPacket ? null : packet;
        }
    }

    private static Packet<?> filterPayload(ClientCommonPacketListener listener, ServerboundCustomPayloadPacket custom) {
        try {
            // NeoForge と同じ判定を使う(組み込みの口・minecraft の口・開いている口は通す)
            NetworkRegistry.checkPacket(custom, listener);
            return custom;
        } catch (UnsupportedOperationException e) {
            ResourceLocation id = custom.payload().type().id();
            logOnce("payload:" + id, "NeoForge でないサーバへ、開いていない通信の口 {} を送らずに捨てる", id);
            return null;
        }
    }

    /**
     * 入れ物の操作。Mod の物(持っている物・変わった欄)は空にして送る。サーバは操作を自分で計算し直し、手元の見込みと
     * 違う欄は正しい中身を送り返すので、操作そのものは通り、手元の Mod の物は消える。
     */
    private static Packet<?> filterClick(ClientCommonPacketListener listener, ServerboundContainerClickPacket click) {
        boolean changed = false;
        ItemStack carried = click.getCarriedItem();
        if (!isVanilla(listener, carried)) {
            logOnce("click:" + itemId(carried), "NeoForge でないサーバへ、入れ物の操作で Mod の物 {} を送らない", itemId(carried));
            carried = ItemStack.EMPTY;
            changed = true;
        }
        Int2ObjectMap<ItemStack> slots = new Int2ObjectOpenHashMap<>(click.getChangedSlots());
        for (Int2ObjectMap.Entry<ItemStack> entry : slots.int2ObjectEntrySet()) {
            if (!isVanilla(listener, entry.getValue())) {
                logOnce("click:" + itemId(entry.getValue()),
                        "NeoForge でないサーバへ、入れ物の操作で Mod の物 {} を送らない", itemId(entry.getValue()));
                entry.setValue(ItemStack.EMPTY);
                changed = true;
            }
        }
        if (!changed) {
            return click;
        }
        return new ServerboundContainerClickPacket(click.getContainerId(), click.getStateId(), click.getSlotNum(),
                click.getButtonNum(), click.getClickType(), carried, slots);
    }

    /**
     * バニラのサーバが番号を知っている物か。item が Mod の物でなく、data component の種類も中身の参照(Mod の potion・
     * 入れ物の中の Mod の物など)も Mod のものを含まないとき true。中身は、保存の形(NBT)へ符号にして、名前空間付きの
     * id を拾って見る(component ごとの中身の形を並べない)。符号にできない・判定できないときは false(送らない側に倒す)。
     */
    static boolean isVanilla(ClientCommonPacketListener listener, ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (!VANILLA.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
            return false;
        }
        DataComponentPatch patch = stack.getComponentsPatch();
        if (patch.isEmpty()) {
            return true;
        }
        for (Map.Entry<DataComponentType<?>, ?> entry : patch.entrySet()) {
            ResourceLocation key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(entry.getKey());
            if (key == null || !VANILLA.equals(key.getNamespace())) {
                return false;
            }
        }
        if (!(listener instanceof ClientPacketListener play)) {
            return false;
        }
        try {
            RegistryAccess access = play.registryAccess();
            Tag encoded = DataComponentPatch.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, access), patch)
                    .getOrThrow();
            return !hasModdedId(encoded);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** 符号にした中身に、minecraft でない名前空間の id が在るか(map の鍵も見る)。 */
    static boolean hasModdedId(Tag tag) {
        if (tag instanceof StringTag string) {
            return isModdedId(string.getAsString());
        }
        if (tag instanceof CompoundTag compound) {
            for (String key : compound.getAllKeys()) {
                if (isModdedId(key) || hasModdedId(compound.get(key))) {
                    return true;
                }
            }
            return false;
        }
        if (tag instanceof ListTag list) {
            for (Tag child : list) {
                if (hasModdedId(child)) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean isModdedId(String value) {
        var m = ID.matcher(value);
        return m.matches() && !VANILLA.equals(m.group(1));
    }

    private static ResourceLocation itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    /**
     * NeoForge の断りを通したときの 1 行(どの口を持たないまま入ったか)。あわせて、このあと NeoForge がサーバへまとめて
     * 名乗る optional の口の数を出す(サーバの側の「1 人が名乗れる口」の上限 —— Paper は既定 128 —— を越えるかを見るため)。
     * ⚠ ログが落ちても判定は変えない(例外は飲まずに 1 行出す)。
     */
    public static void logBypass(String what, Map<ResourceLocation, Component> reasons) {
        try {
            String sample = reasons.keySet().stream().limit(8).map(ResourceLocation::toString)
                    .collect(Collectors.joining(", "));
            int announced = NetworkRegistry.getCommonPlayChannels(PacketFlow.CLIENTBOUND).size();
            LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ入る({} を持たないまま続ける。{} 件: {}{}。"
                            + "サーバへ名乗る optional の口: {} 本)",
                    what, reasons.size(), sample, reasons.size() > 8 ? ", …" : "", announced);
        } catch (RuntimeException e) {
            LOGGER.warn("gomacraft_utility: vanilla_server_join: 断りを通した 1 行を書けなかった(接続は続ける)", e);
        }
    }

    /** NeoForge の確かめを飛ばしたときの 1 行(当たったかどうかは問わない —— 元の確かめは当たると切断まで済ませる)。 */
    public static void logBypass(String what) {
        LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバへ入る({} を飛ばす)", what);
    }

    private static void logOnce(String key, String message, Object arg) {
        if (LOGGED.size() < LOGGED_MAX && LOGGED.add(key)) {
            LOGGER.info("gomacraft_utility: vanilla_server_join: " + message, arg);
        }
    }
}
