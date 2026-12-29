package gomacraft.utility.oresurvey;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.regex.Pattern;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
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
 * サーバの側: 新しく作られたチャンクを少しずつ数えて溜め、入った人へ渡す。
 *
 * <ul>
 *   <li>数えるのは、新しく作られたチャンクだけ。前から在るチャンクは、人や採掘機が掘った後かを見分けられない
 *       (人がいた時間は、離れて動く採掘機では増えない)。
 *   <li>数えるためにチャンクを作ったり読み込んだりはしない。
 *   <li>溜めた数は、ワールドの中ではなくゲームのフォルダの {@code gomacraft_utility/ore_survey/<ワールド>.json} に置く
 *       (ワールドのデータを足さない。消せば数え直す)。同じ名前で作り直したワールドは、種のハッシュで見分ける。
 * </ul>
 */
public final class OreSurveyServer {
    /** 数えたチャンクがこれより少ないディメンションは渡さない(少なすぎて当てにならない)。 */
    static final int MIN_CHUNKS = 32;
    /** 1 tick に数える区画(16 段)の上限。 */
    private static final int SECTIONS_PER_TICK = 8;
    /** 待たせておくチャンクの上限。溢れた分は数えない(標本が減るだけ)。 */
    private static final int MAX_QUEUE = 256;
    private static final int SAVE_TICKS = 20 * 60 * 5;
    /** 落とす物を調べるときに引く回数(出ないことのある物を拾う)。 */
    private static final int DROP_ROLLS = 4;
    /** 1 回に渡す大きさの上限の見積もり(byte)。通信の 1 つの上限(1 MiB)の半分。 */
    private static final int MAX_BYTES = 512 * 1024;
    /** 人の UUID を含む名前(人ごとに作られるディメンション)。 */
    private static final Pattern UUID_IN_NAME = Pattern.compile("[0-9a-f]{8}([-_]?)[0-9a-f]{4}\\1[0-9a-f]{4}\\1[0-9a-f]{4}\\1[0-9a-f]{12}");

    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    private record Candidate(ResourceKey<Level> dimension, long chunk) {
    }

    // チャンクの読み込みの event は、ほかの Mod がサーバの thread の外から起こすこともある。待たせる所だけ thread をまたげる形にする
    private static final ArrayBlockingQueue<Candidate> QUEUE = new ArrayBlockingQueue<>(MAX_QUEUE);
    private static final Map<Block, List<ResourceLocation>> DROPS = new HashMap<>();
    /** 鉱石の状態(同一性で引く)。タグが替わったら作り直す。 */
    private static volatile Set<BlockState> oreStates;
    private static OreTally tally = new OreTally("");
    private static Path file;
    private static int ticks;
    private static Candidate countingAt;
    private static Counting counting;

    private static final Object FILE_LOCK = new Object();
    /** 書き出しの番号。遅れて走った前の書き出しが、後の書き出しを上書きしないように。 */
    private static volatile long latestWrite;
    private static long lastWritten;
    /** 頼んだ書き出しが、まだ済んでいない(失敗した場合を含む)。 */
    private static volatile boolean unwritten;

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
                oreStates = null;
                DROPS.clear();
            }
        }));
        bus.addListener(ChunkEvent.Load.class, event -> Features.guard(OreSurvey.ID, () -> {
            if (event.isNewChunk() && event.getLevel() instanceof ServerLevel level
                    && event.getChunk() instanceof LevelChunk chunk && shared(level)) {
                // 満杯なら入らないだけ
                QUEUE.offer(new Candidate(level.dimension(), chunk.getPos().toLong()));
            }
        }));
        bus.addListener(ServerTickEvent.Post.class, event ->
                Features.guard(OreSurvey.ID, () -> tick(event.getServer())));
        // 渡すのは、止めてあっても続ける(シングルプレイで、止めたまま入って後から動かし直したときに出せるように。
        // 出すかどうかは画面の側が決める)
        bus.addListener(OnDatapackSyncEvent.class, event -> Features.registry().guardLoaded(OreSurvey.ID, () -> {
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

    /**
     * みんなで使うディメンションか。遊んでいる間に作られたもの(登録に無い)と、名前に人の UUID を含むものは、数えも
     * 渡しもしない(名前が全員に渡ってしまう)。
     */
    private static boolean shared(ServerLevel level) {
        ResourceLocation id = level.dimension().location();
        return !personal(id.toString()) && level.getServer().registryAccess().registry(Registries.LEVEL_STEM)
                .map(stems -> stems.containsKey(id)).orElse(false);
    }

    static boolean personal(String dimension) {
        return UUID_IN_NAME.matcher(dimension).find();
    }

    private static void open(MinecraftServer server) {
        close();
        // 種そのものは書かない(クライアントへ渡るのと同じハッシュ)
        String world = Long.toHexString(BiomeManager.obfuscateSeed(server.getWorldData().worldGenOptions().seed()));
        tally = new OreTally(world);
        Path name = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName();
        file = FMLPaths.GAMEDIR.get().resolve(GomacraftUtility.MOD_ID).resolve(OreSurvey.ID)
                .resolve((name == null ? "world" : name) + ".json");
        if (!Files.exists(file)) {
            return;
        }
        try {
            OreTally before = OreTally.fromJson(Files.readString(file, StandardCharsets.UTF_8));
            if (before.world().equals(world)) {
                tally = before;
            } else {
                LOGGER.info("gomacraft_utility: 数えた鉱石の記録は、同じ名前の別のワールドのもの。数え直す");
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("gomacraft_utility: 数えた鉱石の記録を読めないので、数え直す: {}", e.toString());
        }
    }

    private static void close() {
        QUEUE.clear();
        DROPS.clear();
        counting = null;
        countingAt = null;
        tally = new OreTally("");
        file = null;
        ticks = 0;
        unwritten = false;
    }

    private static void tick(MinecraftServer server) {
        if (counting == null) {
            next(server);
        }
        if (counting != null && counting.step(SECTIONS_PER_TICK)) {
            tally.add(countingAt.dimension().location().toString(), countingAt.chunk(), counting.result());
            counting = null;
            countingAt = null;
        }
        if (++ticks >= SAVE_TICKS) {
            ticks = 0;
            save(false);
        }
    }

    private static void next(MinecraftServer server) {
        Candidate at;
        while ((at = QUEUE.poll()) != null) {
            ServerLevel level = server.getLevel(at.dimension());
            if (level == null || !tally.wants(at.dimension().location().toString(), at.chunk())) {
                continue;
            }
            // もう読み込まれていなければ null(読み込ませない)
            LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(at.chunk()), ChunkPos.getZ(at.chunk()));
            if (chunk != null) {
                countingAt = at;
                counting = new Counting(chunk);
                return;
            }
        }
    }

    private static Set<BlockState> oreStates() {
        Set<BlockState> states = oreStates;
        if (states == null) {
            states = Collections.newSetFromMap(new IdentityHashMap<>());
            // 親の c:ores に入れず、c:ores/<種類> だけに入れる Mod がある(Allthemodium の 3 種)ので、子のタグも見る
            for (Holder<Block> block : BuiltInRegistries.BLOCK.holders().toList()) {
                if (block.tags().anyMatch(tag -> isOres(tag.location()))) {
                    states.addAll(block.value().getStateDefinition().getPossibleStates());
                }
            }
            oreStates = states;
        }
        return states;
    }

    private static boolean isOres(ResourceLocation tag) {
        return tag.getNamespace().equals("c") && (tag.getPath().equals("ores") || tag.getPath().startsWith("ores/"));
    }

    /** 1 つのチャンクの数えかけ。 */
    private static final class Counting {
        private final LevelChunk chunk;
        private final Set<BlockState> ores = oreStates();
        private final Map<Block, Map<Integer, Integer>> found = new HashMap<>();
        private int section;

        Counting(LevelChunk chunk) {
            this.chunk = chunk;
        }

        /** {@code budget} 個までの区画を数える。終わったら true。空の区画は数に入れない。 */
        boolean step(int budget) {
            while (section < chunk.getSectionsCount()) {
                int i = section;
                LevelChunkSection blocks = chunk.getSection(i);
                // 先に区画の持つ種類だけを見て、鉱石の無い所を飛ばす
                if (blocks.hasOnlyAir() || !blocks.maybeHas(ores::contains)) {
                    section++;
                    continue;
                }
                if (budget-- <= 0) {
                    return false;
                }
                section++;
                int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
                BlockState last = null;
                boolean lastIsOre = false;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = blocks.getBlockState(x, y, z);
                            // 地形は同じ石が続くので、替わったときだけ引く
                            if (state != last) {
                                last = state;
                                lastIsOre = ores.contains(state);
                            }
                            if (lastIsOre) {
                                found.computeIfAbsent(state.getBlock(), k -> new HashMap<>())
                                        .merge(Math.floorDiv(base + y, OreTally.BIN), 1, Integer::sum);
                            }
                        }
                    }
                }
            }
            return true;
        }

        Map<String, Map<Integer, Integer>> result() {
            Map<String, Map<Integer, Integer>> out = new HashMap<>();
            found.forEach((block, bins) -> out.put(BuiltInRegistries.BLOCK.getKey(block).toString(), bins));
            return out;
        }
    }

    /** 1 つのチャンクの鉱石を一度に数える(ブロックの id → 高さの段 → 数)。自己検査が使う。 */
    public static Map<String, Map<Integer, Integer>> count(LevelChunk chunk) {
        Counting all = new Counting(chunk);
        all.step(Integer.MAX_VALUE);
        return all.result();
    }

    private static OreSurveyPayload payload(MinecraftServer server) {
        List<Map.Entry<String, OreTally.Dimension>> order = new ArrayList<>(tally.dimensions().entrySet());
        // 大きさの上限に当たったら、標本の少ないディメンションから落とす
        order.sort((a, b) -> Double.compare(b.getValue().chunks(), a.getValue().chunks()));
        List<OreSurveyPayload.Dim> dims = new ArrayList<>();
        int bytes = 0;
        for (Map.Entry<String, OreTally.Dimension> e : order) {
            OreTally.Dimension d = e.getValue();
            ResourceLocation dimension = ResourceLocation.tryParse(e.getKey());
            if (dimension == null || d.chunks() < MIN_CHUNKS) {
                continue;
            }
            List<OreSurveyPayload.Ore> ores = new ArrayList<>();
            int size = e.getKey().length() + 16;
            for (Map.Entry<String, TreeMap<Integer, Double>> ore : d.ores().entrySet()) {
                TreeMap<Integer, Double> bins = ore.getValue();
                ResourceLocation key = ResourceLocation.tryParse(ore.getKey());
                // 外した Mod のブロック(記録にだけ残る)は渡さない
                if (key == null || !BuiltInRegistries.BLOCK.containsKey(key) || bins.isEmpty()
                        || bins.lastKey() - bins.firstKey() + 1 > OreSurveyPayload.MAX_BINS
                        || ores.size() >= OreSurveyPayload.MAX_ORES) {
                    continue;
                }
                OreSurveyPayload.Ore out = new OreSurveyPayload.Ore(key,
                        drops(server, BuiltInRegistries.BLOCK.get(key)), bins.firstKey(), perChunk(bins, d.chunks()));
                ores.add(out);
                size += ore.getKey().length() + 16 + out.perChunk().size() * Float.BYTES;
                for (ResourceLocation drop : out.drops()) {
                    size += drop.toString().length() + 2;
                }
            }
            if (ores.isEmpty()) {
                continue;
            }
            if (bytes + size > MAX_BYTES) {
                LOGGER.warn("gomacraft_utility: 数えた鉱石が多いので、{} から先のディメンションは渡さない", dimension);
                break;
            }
            bytes += size;
            dims.add(new OreSurveyPayload.Dim(dimension, (int) Math.round(d.chunks()), ores));
        }
        LOGGER.debug("gomacraft_utility: 数えた鉱石を渡す: ディメンション {}・およそ {} byte", dims.size(), bytes);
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

    /** @param now 終わるとき。この thread で書き終える(まだ済んでいない前の書き出しの分も含めて) */
    private static void save(boolean now) {
        if (file == null || !tally.dirty() && !unwritten) {
            return;
        }
        Path to = file;
        long number = ++latestWrite;
        tally.written();
        unwritten = true;
        if (now) {
            write(to, tally, number);
        } else {
            // 文字にするのは重いので、写しを渡して別の thread で行う
            OreTally copy = tally.copy();
            Util.ioPool().execute(() -> write(to, copy, number));
        }
    }

    private static void write(Path to, OreTally what, long number) {
        synchronized (FILE_LOCK) {
            if (number < lastWritten) {
                return;
            }
            try {
                Files.createDirectories(to.getParent());
                Path temp = to.resolveSibling(to.getFileName() + ".tmp");
                Files.writeString(temp, what.toJson(), StandardCharsets.UTF_8);
                Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING);
                lastWritten = number;
                if (number == latestWrite) {
                    unwritten = false;
                }
            } catch (IOException e) {
                LOGGER.warn("gomacraft_utility: 数えた鉱石の記録を書けない: {}", e.toString());
            }
        }
    }
}
