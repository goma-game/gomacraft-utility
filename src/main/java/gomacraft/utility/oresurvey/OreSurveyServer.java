package gomacraft.utility.oresurvey;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * サーバの側: 読み込まれたチャンクを 1 tick に 1 つまで数えて溜め、入った人へ渡す。
 *
 * <ul>
 *   <li>数えるためにチャンクを読み込んだり作ったりはしない(人や Mod が読み込んだものだけを見る)。
 *   <li>人が長くいたチャンク({@link #MAX_INHABITED})は数えない(掘った跡・置いた鉱石が混ざる)。
 *   <li>溜めた数は、ワールドの中ではなくゲームのフォルダの {@code gomacraft_utility/ore_survey/<ワールド>.json} に置く
 *       (ワールドのデータを足さない。消せば数え直す)。
 * </ul>
 */
public final class OreSurveyServer {
    /** 人がいた時間(tick)がこれより長いチャンクは数えない。 */
    static final long MAX_INHABITED = 20L * 60;
    /** 数えたチャンクがこれより少ないディメンションは渡さない(少なすぎて当てにならない)。 */
    static final int MIN_CHUNKS = 32;
    /** 待たせておくチャンクの上限。溢れた分は捨てる(次に読み込まれたときに数える)。 */
    private static final int MAX_QUEUE = 256;
    private static final int SAVE_TICKS = 20 * 60 * 5;
    /** 落とす物を調べるときに引く回数(出ないことのある物を拾う)。 */
    private static final int DROP_ROLLS = 4;

    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private record Candidate(ResourceKey<Level> dimension, long chunk) {
    }

    // チャンクの読み込みの event は、ほかの Mod がサーバの thread の外から起こすこともある。待たせる所だけ thread をまたげる形にする
    private static final ArrayBlockingQueue<Candidate> QUEUE = new ArrayBlockingQueue<>(MAX_QUEUE);
    private static final Map<Block, List<ResourceLocation>> DROPS = new HashMap<>();
    private static final Object FILE_LOCK = new Object();
    private static OreTally tally = new OreTally();
    private static Path file;
    private static int ticks;

    private OreSurveyServer() {
    }

    static void init() {
        var bus = NeoForge.EVENT_BUS;
        // 始めと終わりは、遊んでいる間に止めてあっても走らせる(止めたまま終わると、溜めた数を書かずに失う・
        // 前のワールドの数が次のワールドに混ざる)
        bus.addListener(ServerAboutToStartEvent.class, event ->
                Features.registry().guardLoaded(OreSurvey.ID, () -> open(event.getServer())));
        bus.addListener(ServerStoppingEvent.class, event ->
                Features.registry().guardLoaded(OreSurvey.ID, () -> save(true)));
        bus.addListener(ServerStoppedEvent.class, event ->
                Features.registry().guardLoaded(OreSurvey.ID, OreSurveyServer::close));
        bus.addListener(TagsUpdatedEvent.class, event -> Features.registry().guardLoaded(OreSurvey.ID, () -> {
            if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
                DROPS.clear();
            }
        }));
        bus.addListener(ChunkEvent.Load.class, event -> Features.guard(OreSurvey.ID, () -> {
            if (event.getLevel() instanceof ServerLevel level && event.getChunk() instanceof LevelChunk chunk
                    && chunk.getInhabitedTime() <= MAX_INHABITED) {
                // 満杯なら入らないだけ
                QUEUE.offer(new Candidate(level.dimension(), chunk.getPos().toLong()));
            }
        }));
        bus.addListener(ServerTickEvent.Post.class, event ->
                Features.guard(OreSurvey.ID, () -> tick(event.getServer())));
        bus.addListener(OnDatapackSyncEvent.class, event -> Features.guard(OreSurvey.ID, () -> {
            OreSurveyPayload payload = null;
            for (var player : event.getRelevantPlayers().toList()) {
                if (player.connection.hasChannel(OreSurveyPayload.TYPE)) {
                    if (payload == null) {
                        payload = payload(event.getPlayerList().getServer());
                    }
                    PacketDistributor.sendToPlayer(player, payload);
                }
            }
        }));
    }

    private static void open(MinecraftServer server) {
        close();
        Path name = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        file = FMLPaths.GAMEDIR.get().resolve(GomacraftUtility.MOD_ID).resolve(OreSurvey.ID)
                .resolve((name == null ? "world" : name) + ".json");
        if (!Files.exists(file)) {
            return;
        }
        try {
            tally = OreTally.fromJson(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("gomacraft_utility: 数えた鉱石の記録を読めないので、数え直す: {}", e.toString());
        }
    }

    private static void close() {
        QUEUE.clear();
        DROPS.clear();
        tally = new OreTally();
        file = null;
        ticks = 0;
    }

    private static void tick(MinecraftServer server) {
        Candidate next;
        while ((next = QUEUE.poll()) != null) {
            String dimension = next.dimension().location().toString();
            ServerLevel level = server.getLevel(next.dimension());
            if (level == null || !tally.wants(dimension, next.chunk())) {
                continue;
            }
            // もう読み込まれていなければ null(読み込ませない)
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(next.chunk()), ChunkPos.getZ(next.chunk()));
            if (chunk != null) {
                tally.add(dimension, next.chunk(), count(chunk));
                break;
            }
        }
        if (++ticks >= SAVE_TICKS) {
            ticks = 0;
            save(false);
        }
    }

    /** 1 つのチャンクの鉱石を数える(ブロックの id → 高さの段 → 数)。 */
    public static Map<String, Map<Integer, Integer>> count(LevelChunk chunk) {
        Map<BlockState, Map<Integer, Integer>> found = new HashMap<>();
        for (int i = 0; i < chunk.getSectionsCount(); i++) {
            LevelChunkSection section = chunk.getSection(i);
            // 先に並びの種類だけを見て、鉱石の無い所を飛ばす
            if (section.hasOnlyAir() || !section.maybeHas(OreSurveyServer::isOre)) {
                continue;
            }
            int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int y = 0; y < 16; y++) {
                Integer bin = Math.floorDiv(base + y, OreTally.BIN);
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (isOre(state)) {
                            found.computeIfAbsent(state, k -> new HashMap<>()).merge(bin, 1, Integer::sum);
                        }
                    }
                }
            }
        }
        // 同じブロックの別の状態(光っているレッドストーン鉱石など)を合わせる
        Map<String, Map<Integer, Integer>> out = new HashMap<>();
        found.forEach((state, bins) -> {
            Map<Integer, Integer> into = out.computeIfAbsent(
                    BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), k -> new HashMap<>());
            bins.forEach((bin, n) -> into.merge(bin, n, Integer::sum));
        });
        return out;
    }

    private static boolean isOre(BlockState state) {
        return state.is(Tags.Blocks.ORES);
    }

    private static OreSurveyPayload payload(MinecraftServer server) {
        List<OreSurveyPayload.Dim> dims = new ArrayList<>();
        tally.dimensions().forEach((id, d) -> {
            ResourceLocation dimension = ResourceLocation.tryParse(id);
            if (dimension == null || d.chunks() < MIN_CHUNKS || dims.size() >= OreTally.MAX_DIMENSIONS) {
                return;
            }
            List<OreSurveyPayload.Ore> ores = new ArrayList<>();
            d.ores().forEach((name, bins) -> {
                ResourceLocation key = ResourceLocation.tryParse(name);
                // 外した Mod のブロック(記録にだけ残る)は渡さない
                if (key == null || !BuiltInRegistries.BLOCK.containsKey(key) || bins.isEmpty()
                        || ores.size() >= OreSurveyPayload.MAX_ORES) {
                    return;
                }
                int first = bins.firstKey();
                int size = bins.lastKey() - first + 1;
                if (size > OreSurveyPayload.MAX_BINS) {
                    return;
                }
                ores.add(new OreSurveyPayload.Ore(key, drops(server, BuiltInRegistries.BLOCK.get(key)), first,
                        perChunk(bins, d.chunks())));
            });
            if (!ores.isEmpty()) {
                dims.add(new OreSurveyPayload.Dim(dimension, (int) Math.round(d.chunks()), ores));
            }
        });
        return new OreSurveyPayload(dims);
    }

    static List<Float> perChunk(TreeMap<Integer, Double> bins, double chunks) {
        List<Float> out = new ArrayList<>();
        for (int bin = bins.firstKey(); bin <= bins.lastKey(); bin++) {
            out.add((float) (bins.getOrDefault(bin, 0.0) / chunks));
        }
        return out;
    }

    /** ネザライトのツルハシで掘ったときに落とす物(粗鉱などから、この分類へ来られるように)。 */
    private static List<ResourceLocation> drops(MinecraftServer server, Block block) {
        return DROPS.computeIfAbsent(block, b -> {
            List<ResourceLocation> out = new ArrayList<>();
            try {
                ItemStack tool = new ItemStack(Items.NETHERITE_PICKAXE);
                for (int i = 0; i < DROP_ROLLS; i++) {
                    for (ItemStack stack : Block.getDrops(b.defaultBlockState(), server.overworld(), BlockPos.ZERO,
                            null, null, tool)) {
                        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                        if (!stack.isEmpty() && !out.contains(id) && out.size() < OreSurveyPayload.MAX_DROPS) {
                            out.add(id);
                        }
                    }
                }
            } catch (RuntimeException e) {
                // 1 つの Mod の戦利品表の都合で、ほかの鉱石まで出なくしない
                LOGGER.debug("gomacraft_utility: 落とす物を引けない: {}", b, e);
            }
            return List.copyOf(out);
        });
    }

    private static void save(boolean now) {
        if (file == null || !tally.dirty()) {
            return;
        }
        String text = tally.toJson();
        Path to = file;
        tally.written();
        if (now) {
            write(to, text);
        } else {
            Util.ioPool().execute(() -> write(to, text));
        }
    }

    private static void write(Path to, String text) {
        synchronized (FILE_LOCK) {
            try {
                Files.createDirectories(to.getParent());
                Path temp = to.resolveSibling(to.getFileName() + ".tmp");
                Files.writeString(temp, text, StandardCharsets.UTF_8);
                Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                LOGGER.warn("gomacraft_utility: 数えた鉱石の記録を書けない: {}", e.toString());
            }
        }
    }
}
