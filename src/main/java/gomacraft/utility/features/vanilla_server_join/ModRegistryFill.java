package gomacraft.utility.features.vanilla_server_join;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import gomacraft.utility.GomacraftUtility;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.world.flag.FeatureFlags;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 同期される登録に、手元の Mod の項目を足して読む(理由は {@link VanillaServerJoin})。クライアントのクラスに依らない
 * (起動の自己検査のサーバで、同じ道を試す)。
 *
 * <p>決まり:
 * <ul>
 *   <li>足すのは、サーバの送った一覧の<b>後ろ</b>だけ。サーバの項目の番号は動かさない(通信は番号で項目を指す)。</li>
 *   <li>{@code minecraft} の名前空間は足さない(バニラの項目はサーバの言うまま)。サーバの送った項目も足さない。</li>
 *   <li>biome は足さない({@link #SKIPPED})。</li>
 *   <li>足す項目は中身を持たせず(「既知のパック」の項目と同じ形)、読み込みが手元のデータから読む。手元のデータは、
 *       NeoForge がクライアントの「信頼するパック」に入れている Mod のデータ({@link #openLocalData})。</li>
 *   <li>読めない項目は外して読み直し、それでも通らなければ、登録を半分ずつまとめて試して通る登録を受け入れ、通らない登録
 *       だけを項目で二分して外す。足さない biome を id で指す項目は後に回し、登録ごとに 1 回だけ試す({@link #load})。
 *       どう足しても通らなければ、何も足さずに諦める({@code null} を返し、呼び手は元の読み込みをそのまま回す ——
 *       今までの動き)。</li>
 * </ul>
 */
public final class ModRegistryFill {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final String VANILLA = "minecraft";
    /** 読めない項目を外して読み直す回数の上限(外す項目が増えない限り、読み直さない)。 */
    private static final int MAX_ATTEMPTS = 3;

    /**
     * 足さない登録。biome: 区画の biome の並び(global palette)の幅は、受け手の登録の大きさから決まる
     * ({@code PalettedContainer.Strategy.SECTION_BIOMES})。Mod の biome を足すとサーバの幅とずれ、区画の biome を読み違える。
     */
    public static final Set<ResourceKey<? extends Registry<?>>> SKIPPED = Set.of(Registries.BIOME);

    /** この thread で読む登録に、手元の Mod の項目を足すか(設定の段の終わりの間だけ立てる)。 */
    private static final ThreadLocal<Boolean> WANTED = new ThreadLocal<>();

    private ModRegistryFill() {
    }

    public static void setWanted(boolean wanted) {
        if (wanted) {
            WANTED.set(Boolean.TRUE);
        } else {
            WANTED.remove();
        }
    }

    public static boolean isWanted() {
        return Boolean.TRUE.equals(WANTED.get());
    }

    /** 補いの途中の不具合で、足さずに元の読み込みへ戻すときの 1 行(入る処理は止めない)。 */
    public static void logGaveUp(Throwable e) {
        LOGGER.warn("gomacraft_utility: vanilla_server_join: Mod の登録の項目を足せなかったので、足さずに読む", e);
    }

    /** 読み込み(元の {@code RegistryDataLoader.load} を、渡した一覧・手元・登録の並びで呼ぶもの)。 */
    @FunctionalInterface
    public interface Loader {
        RegistryAccess.Frozen load(Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
                ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries);
    }

    /**
     * 手元の Mod のデータ(NeoForge がクライアントの「信頼するパック」に入れるもの —— バニラの {@code KnownPacksManager} と同じ
     * 置き場)を開く。選ぶのは、新しいワールドで既定で入るパックだけ({@link #enabledByDefault})。閉じるのは呼び手。
     */
    public static CloseableResourceManager openLocalData() {
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        repository.reload();
        List<String> selected = new ArrayList<>();
        for (Pack pack : repository.getAvailablePacks()) {
            if (enabledByDefault(pack)) {
                selected.add(pack.getId());
            }
        }
        repository.setSelected(selected);
        return new MultiPackResourceManager(PackType.SERVER_DATA, repository.openAllSelected());
    }

    /**
     * 新しいワールドで既定で入るパックか(バニラの {@code MinecraftServer#configurePackRepository} と同じ決め方: 必須か、
     * 自動で足す出どころで、要る feature flag が既定の範囲に収まるもの)。既定で切れているパック(実験的な機能のパック、
     * Mod の選んで入れるパックなど)の項目は足さない(NeoForge のサーバでも、入れていなければ届かない)。
     */
    static boolean enabledByDefault(Pack pack) {
        return pack.isRequired() || (pack.getPackSource().shouldAddAutomatically()
                && pack.getRequestedFeatures().isSubsetOf(FeatureFlags.DEFAULT_FLAGS));
    }

    /**
     * 手元の Mod のデータを開いて {@link #load} を回し、閉じる。足して読めたら、閉じる前に、サーバが送らなかった登録の
     * 手元のタグも読んでおく({@link ModRegistryTags#read})。「付ける前」に置くのは閉じ終えてから(閉じる所で投げると、
     * 呼び手は補いを諦めて元の読み込みを回すので、捨てられた登録を指したまま残さない)。付けるのはタグを当てる所。
     */
    @Nullable
    public static RegistryAccess.Frozen loadWithLocalData(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries, Loader loader) {
        long start = System.nanoTime();
        RegistryAccess.Frozen loaded;
        List<ModRegistryTags.Bound<?>> tags = null;
        try (CloseableResourceManager local = openLocalData()) {
            loaded = load(elements, provider, registries, local, loader, start);
            if (loaded != null) {
                tags = ModRegistryTags.read(elements, registries, loaded, local);
            }
        }
        ModRegistryTags.setPending(tags);
        return loaded;
    }

    /**
     * サーバの一覧({@code elements})に手元の Mod の項目を足して読む。足すものが無い・どう足しても読めないときは {@code null}
     * (呼び手が元の読み込みを回す)。{@code loader} の例外は受ける(元の読み込みの例外は、呼び手が元のとおり出す)。
     *
     * <p>順に狭める:
     * <ol>
     *   <li>全部の登録の項目を足して読む。読めなかった項目(読み解けない・JSON でない)は外して読み直す。</li>
     *   <li>それでも通らない(外す項目を名指しできない —— 足した項目が、読み込みに無い項目を id で直に指していて、
     *       登録を固める所で落ちるなど)ときは、足さない biome を id で指す項目(ほぼ通らない)を後に回し、ほかの項目から
     *       足す。足すときは、登録ごとのまとめを半分ずつ試して通る登録を先に受け入れ、通らない登録だけを項目で二分して、
     *       通らない項目だけを外す(二分は段ごとに全部の登録を回し、回数を登録の間で分け合う)。後に回した項目は、登録ごとに
     *       1 回だけ試す。後の項目を指す項目のために、通らなかった後に何かを受け入れたときだけ、外れた項目を登録ごとにもう
     *       1 回試す。1 件の通らない項目で、その登録の
     *       Mod の項目が全部消えないようにする(enchantment で起きると、補う前の落ち方がそのまま戻る)。1 つの登録の二分が
     *       回数を使い切って、並びで後ろの登録が試されずに外れることもないようにする(#158。外れた登録の項目を、Mod が毎 tick
     *       決め打ちの key で引いて落ちた)。</li>
     * </ol>
     * 読み直しは main の thread で重いので、読み込みの回数に上限({@link #MAX_LOADS})を持つ。使い切ったら、まだ試して
     * いない項目は足さない。2 回目からの読み込みは、バニラの読み込みのエラーの塊をログに出さない({@link #isQuiet}。何を
     * 外したかは最後の 1 行にまとめる)。
     */
    @Nullable
    public static RegistryAccess.Frozen load(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries, ResourceManager local,
            Loader loader, long start) {
        Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> extras = extras(elements, registries, local);
        if (extras.isEmpty()) {
            LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバの登録に足す Mod の項目が無い");
            return null;
        }
        Session session = new Session(elements, provider, registries, local, loader);
        try {
            Attempt all = session.attempt(extras);
            if (all.loaded() != null) {
                logLoaded(all.loaded(), all.tried(), session, List.of(), start);
                return all.loaded();
            }
            LOGGER.warn("gomacraft_utility: vanilla_server_join: Mod の登録の項目を全部足すと読み込みが通らないので、登録を"
                    + "分けて試す({})", all.error());
            Set<ResourceLocation> unsentBiomes = unsentBiomes(elements, local);
            List<ResourceKey<?>> first = new ArrayList<>();
            List<ResourceKey<?>> later = new ArrayList<>();
            for (RegistryDataLoader.RegistryData<?> data : registries) {
                FileToIdConverter files = FileToIdConverter.json(Registries.elementsDirPath(data.key()));
                for (ResourceLocation id : extras.getOrDefault(data.key(), List.of())) {
                    ResourceKey<?> key = ResourceKey.create(castRegistry(data.key()), id);
                    (pointsToAny(local, files.idToFile(id), unsentBiomes) ? later : first).add(key);
                }
            }
            session.deferred = later.size();
            // 足さない biome を id で指す項目(ほぼ通らない)は後に回し、ほかの項目を先に足す(回数を先に使わせない)。
            // 後に回す項目が無ければ、ほかの項目の全部は 1 回目と同じ形なので、まとめて読み直さずに半分から始める
            Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted = new HashMap<>();
            List<ResourceKey<?>> rejected = new ArrayList<>();
            session.fill(accepted, first, rejected, !later.isEmpty());
            // 後に回した項目は、登録ごとに 1 回だけ試す(項目の二分はしない —— 1 件ずつ全部通らない形で、回数を使い切る)
            for (List<ResourceKey<?>> group : byRegistry(later)) {
                session.tryOnce(accepted, group, rejected);
            }
            // 後の項目を指す項目のために、通らなかった項目を登録ごとにもう 1 回だけ試す(通らなかった後に何かを受け入れたときだけ)
            if (!rejected.isEmpty() && session.accepts > session.acceptsAtFirstReject) {
                List<ResourceKey<?>> again = new ArrayList<>();
                for (List<ResourceKey<?>> group : byRegistry(rejected)) {
                    session.retry(accepted, group, again);
                }
                rejected = again;
            }
            if (session.last == null) {
                LOGGER.warn("gomacraft_utility: vanilla_server_join: どの登録に Mod の項目を足しても読み込みが通らないので、"
                        + "足さずに読む(読み込み {} 回)", session.loads);
                return null;
            }
            logLoaded(session.last.loaded(), session.last.tried(), session, rejected, start);
            return session.last.loaded();
        } finally {
            QUIET.remove();
        }
    }

    /**
     * 読み込みの回数の上限(全部を足す 1 回目・読めない項目を外す読み直し・登録を半分ずつ試す狭め・通らない登録の二分・後に
     * 回した項目の試し・もう一周を合わせて)。
     */
    static final int MAX_LOADS = 24;

    /** この thread の読み込みのエラーの塊をログに出さないか(狭める途中の試しの間だけ立つ)。 */
    private static final ThreadLocal<Boolean> QUIET = new ThreadLocal<>();

    public static boolean isQuiet() {
        return Boolean.TRUE.equals(QUIET.get());
    }

    /** 同じ登録の項目を、並んだ順のまとまりに分ける(登録の並びの順は {@code keys} の順のまま)。 */
    private static List<List<ResourceKey<?>>> byRegistry(List<ResourceKey<?>> keys) {
        Map<ResourceLocation, List<ResourceKey<?>>> groups = new LinkedHashMap<>();
        for (ResourceKey<?> key : keys) {
            groups.computeIfAbsent(key.registry(), k -> new ArrayList<>()).add(key);
        }
        return new ArrayList<>(groups.values());
    }

    /** 1 回の試し(足した形で読めたもの、試した項目、読めなかったときの理由)。 */
    private record Attempt(@Nullable RegistryAccess.Frozen loaded, Collection<ResourceKey<?>> tried, String error) {
    }

    /** 1 回の足し方の結果(通った・読んで通らなかった・回数が尽きて読まなかった)。 */
    private enum Result { ACCEPTED, FAILED, NOT_RUN }

    /** 1 回の補いの間の状態(読めずに外した項目・読み込みの回数・最後に通った試し)。 */
    private static final class Session {
        private final Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements;
        private final ResourceProvider provider;
        private final List<RegistryDataLoader.RegistryData<?>> registries;
        private final ResourceManager local;
        private final Loader loader;
        /** 読み解けない・JSON でないので外した項目(名指しで外せたもの)。 */
        final Set<ResourceKey<?>> dropped = new LinkedHashSet<>();
        int loads;
        @Nullable
        Attempt last;

        Session(Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
                ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries, ResourceManager local,
                Loader loader) {
            this.elements = elements;
            this.provider = provider;
            this.registries = registries;
            this.local = local;
            this.loader = loader;
        }

        /** 回数の上限で試せなかった項目(試して通らなかった項目とは分けて出す)。 */
        final Set<ResourceKey<?>> untried = new LinkedHashSet<>();
        /** 足さない biome を id で指すので後に回した項目の数。 */
        int deferred;
        /** 受け入れた(通った)試しの数と、最初に項目を通らずに外した時点のその数(もう一周の要否に使う)。 */
        int accepts;
        int acceptsAtFirstReject = -1;

        boolean outOfBudget() {
            return loads >= MAX_LOADS;
        }

        /**
         * {@code keys} を {@code accepted} に足す。登録ごとにまとめ、まとめを半分ずつ試して通る登録を先に受け入れ
         * ({@link #narrow})、通らない登録だけを項目で二分する({@link #bisect})。{@code tryWhole} が偽なら、全部のまとめは
         * 通らないと分かっている(読み直さずに半分から始める)。
         *
         * <p>⚠ 登録を 1 つずつ試すと、登録の数だけ読み込みが要り、1 つの登録の二分が回数を使い切ると、並びで後ろの登録が
         * 1 度も試されずに外れる(#158)。
         */
        void fill(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted, List<ResourceKey<?>> keys,
                List<ResourceKey<?>> rejectedOut, boolean tryWhole) {
            if (keys.isEmpty()) {
                return;
            }
            List<List<ResourceKey<?>>> groups = byRegistry(keys);
            List<List<ResourceKey<?>>> failing = new ArrayList<>();
            if (tryWhole || groups.size() == 1) {
                narrow(accepted, groups, failing, tryWhole);
            } else {
                int half = groups.size() / 2;
                narrow(accepted, new ArrayList<>(groups.subList(0, half)), failing, true);
                narrow(accepted, new ArrayList<>(groups.subList(half, groups.size())), failing, true);
            }
            bisect(accepted, failing, rejectedOut);
        }

        /**
         * {@code groups}(登録ごとのまとめ)をまとめて試し、通れば受け入れ、通らなければ半分ずつ試す。1 つで通らないまとめは
         * {@code failingOut} へ(そのまとめだけで通らないと分かっている)。{@code tryIt} が偽なら、まとめは試し済みで通らない。
         */
        void narrow(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted,
                List<List<ResourceKey<?>>> groups, List<List<ResourceKey<?>>> failingOut, boolean tryIt) {
            if (outOfBudget()) {
                groups.forEach(untried::addAll);
                return;
            }
            if (tryIt) {
                Result result = tryAdd(accepted, groups);
                if (result != Result.FAILED) {
                    if (result == Result.NOT_RUN) {
                        groups.forEach(untried::addAll);
                    }
                    return;
                }
            }
            if (groups.size() == 1) {
                failingOut.addAll(groups);
                return;
            }
            int half = groups.size() / 2;
            narrow(accepted, new ArrayList<>(groups.subList(0, half)), failingOut, true);
            narrow(accepted, new ArrayList<>(groups.subList(half, groups.size())), failingOut, true);
        }

        /**
         * 通らないと分かっている登録のまとめ({@code failing}。どれも、それだけで通らない)を、項目で二分して、通らない項目だけを
         * {@code rejectedOut} へ外す。段ごとに全部の登録を順に回し(小さい登録から)、回数を登録の間で分け合う(深さ優先だと、
         * 前の登録の二分が回数を使い切り、後ろの登録が 1 度も試されない)。試す前に回数が尽きた項目は {@link #untried} へ。
         */
        void bisect(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted,
                List<List<ResourceKey<?>>> failing, List<ResourceKey<?>> rejectedOut) {
            ArrayDeque<List<ResourceKey<?>>> queue = new ArrayDeque<>();
            List<List<ResourceKey<?>>> sorted = new ArrayList<>(failing);
            sorted.sort(Comparator.comparingInt(List::size));
            for (List<ResourceKey<?>> group : sorted) {
                splitInto(group, queue, rejectedOut);
            }
            while (!queue.isEmpty()) {
                List<ResourceKey<?>> piece = queue.poll();
                if (outOfBudget()) {
                    untried.addAll(piece);
                    continue;
                }
                Result result = tryAdd(accepted, List.of(piece));
                if (result == Result.NOT_RUN) {
                    untried.addAll(piece);
                } else if (result == Result.FAILED) {
                    splitInto(piece, queue, rejectedOut);
                }
            }
        }

        /** 通らないと分かった {@code piece} を半分ずつ列に積む。1 件なら、その項目を外す。 */
        private void splitInto(List<ResourceKey<?>> piece, ArrayDeque<List<ResourceKey<?>>> queue,
                List<ResourceKey<?>> rejectedOut) {
            if (piece.size() == 1) {
                reject(piece, rejectedOut);
                return;
            }
            int half = piece.size() / 2;
            queue.add(new ArrayList<>(piece.subList(0, half)));
            queue.add(new ArrayList<>(piece.subList(half, piece.size())));
        }

        /** 後に回した項目を、登録ごとに 1 回だけ試す。通らなければ全部を外す(二分しない)。 */
        void tryOnce(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted, List<ResourceKey<?>> group,
                List<ResourceKey<?>> rejectedOut) {
            if (outOfBudget()) {
                untried.addAll(group);
                return;
            }
            Result result = tryAdd(accepted, List.of(group));
            if (result == Result.NOT_RUN) {
                untried.addAll(group);
            } else if (result == Result.FAILED) {
                reject(group, rejectedOut);
            }
        }

        /** 通らずに外した項目を、もう 1 回だけまとめて試す。試せない・通らないなら外したまま({@code stillOut})。 */
        void retry(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted, List<ResourceKey<?>> group,
                List<ResourceKey<?>> stillOut) {
            if (outOfBudget() || tryAdd(accepted, List.of(group)) != Result.ACCEPTED) {
                stillOut.addAll(group);
            }
        }

        private void reject(List<ResourceKey<?>> keys, List<ResourceKey<?>> rejectedOut) {
            if (acceptsAtFirstReject < 0) {
                acceptsAtFirstReject = accepts;
            }
            rejectedOut.addAll(keys);
        }

        /** {@code accepted} に {@code groups} を足して試し、通れば {@code accepted} を置き換える。 */
        private Result tryAdd(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted,
                List<List<ResourceKey<?>>> groups) {
            Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> candidate = withGroups(accepted, groups);
            int before = loads;
            Attempt one = attempt(candidate);
            if (one.loaded() != null) {
                accepted.clear();
                accepted.putAll(candidate);
                last = one;
                accepts++;
                return Result.ACCEPTED;
            }
            return loads == before ? Result.NOT_RUN : Result.FAILED;
        }

        /** {@code extras} を足して読む。読めなかった項目を外して、外す項目が増える間だけ読み直す。 */
        Attempt attempt(Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> extras) {
            String error = "読み込みの回数の上限";
            for (int attempt = 1; attempt <= MAX_ATTEMPTS && !outOfBudget(); attempt++) {
                Recorder recorder = new Recorder();
                Map<ResourceLocation, ResourceKey<?>> extraFiles = new HashMap<>();
                Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> augmented =
                        augment(elements, extras, dropped, extraFiles);
                ResourceProvider composite = file -> {
                    ResourceKey<?> key = extraFiles.get(file);
                    if (key == null) {
                        return provider.getResource(file);
                    }
                    Optional<Resource> resource = local.getResource(file);
                    recorder.served(key);
                    return resource;
                };
                List<RegistryDataLoader.RegistryData<?>> recording = new ArrayList<>(registries.size());
                for (RegistryDataLoader.RegistryData<?> data : registries) {
                    recording.add(recording(data, recorder));
                }
                // 2 回目からは、バニラの読み込みのエラーの塊を出さない(1 回目は出す —— 何が通らないかの手がかり)
                if (loads > 0) {
                    QUIET.set(Boolean.TRUE);
                }
                loads++;
                try {
                    return new Attempt(loader.load(augmented, composite, recording), extraFiles.values(), "");
                } catch (RuntimeException e) {
                    error = e.toString();
                    Set<ResourceKey<?>> bad = recorder.failedOrUnfinished();
                    bad.removeAll(dropped);
                    if (bad.isEmpty()) {
                        break;
                    }
                    dropped.addAll(bad);
                }
            }
            return new Attempt(null, List.of(), error);
        }
    }

    /** {@code accepted} の写しに、{@code groups} の項目を登録ごとに後ろへ足したもの。 */
    private static Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> withGroups(
            Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted, List<List<ResourceKey<?>>> groups) {
        Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> candidate = new HashMap<>();
        accepted.forEach((registry, ids) -> candidate.put(registry, new ArrayList<>(ids)));
        for (List<ResourceKey<?>> group : groups) {
            for (ResourceKey<?> key : group) {
                candidate.computeIfAbsent(registryOf(key), k -> new ArrayList<>()).add(key.location());
            }
        }
        return candidate;
    }

    @SuppressWarnings("unchecked")
    private static ResourceKey<? extends Registry<?>> registryOf(ResourceKey<?> key) {
        return (ResourceKey<? extends Registry<?>>) (Object) key.registryKey();
    }

    /** 引用符で囲んだ名前空間付きの id(JSON の文字列の値。タグの {@code "#…"} は当たらない)。 */
    private static final Pattern QUOTED_ID = Pattern.compile("\"([a-z0-9_.-]+:[a-z0-9_./-]+)\"");

    /**
     * 手元のデータに在って、サーバが送らなかった biome の id(足さない biome —— {@link #SKIPPED})。これを id で直に指す項目は、
     * 登録を固める所で「Unbound values」として落ち、どの項目のせいかを名指しできない。
     */
    static Set<ResourceLocation> unsentBiomes(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceManager local) {
        Set<ResourceLocation> sent = new HashSet<>();
        for (RegistrySynchronization.PackedRegistryEntry entry : elements.getOrDefault(Registries.BIOME, List.of())) {
            sent.add(entry.id());
        }
        FileToIdConverter files = FileToIdConverter.json(Registries.elementsDirPath(Registries.BIOME));
        Set<ResourceLocation> out = new HashSet<>();
        for (ResourceLocation file : files.listMatchingResources(local).keySet()) {
            ResourceLocation id = files.fileToId(file);
            if (!sent.contains(id)) {
                out.add(id);
            }
        }
        return out;
    }

    /**
     * 手元のファイル {@code file} の中身が、{@code ids} のどれかを引用符つきの文字列で持つか。中身を読めないときは false
     * (読めない項目は、読み込みが名指しで外す)。
     */
    static boolean pointsToAny(ResourceManager local, ResourceLocation file, Set<ResourceLocation> ids) {
        if (ids.isEmpty()) {
            return false;
        }
        Optional<Resource> resource = local.getResource(file);
        if (resource.isEmpty()) {
            return false;
        }
        try (BufferedReader reader = resource.get().openAsReader()) {
            Matcher m = QUOTED_ID.matcher(reader.lines().collect(Collectors.joining("\n")));
            while (m.find()) {
                ResourceLocation id = ResourceLocation.tryParse(m.group(1));
                if (id != null && ids.contains(id)) {
                    return true;
                }
            }
            return false;
        } catch (IOException | UncheckedIOException e) {
            return false;
        }
    }

    /**
     * 足す項目: 並べた登録ごとに、手元の Mod のデータに在って、サーバが送っておらず、{@code minecraft} の名前空間でないもの
     * (id の順)。{@link #SKIPPED} の登録は見ない。
     */
    static Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> extras(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            List<RegistryDataLoader.RegistryData<?>> registries, ResourceManager local) {
        Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> out = new HashMap<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            ResourceKey<? extends Registry<?>> key = data.key();
            if (SKIPPED.contains(key)) {
                continue;
            }
            Set<ResourceLocation> sent = new HashSet<>();
            for (RegistrySynchronization.PackedRegistryEntry entry : elements.getOrDefault(key, List.of())) {
                sent.add(entry.id());
            }
            FileToIdConverter files = FileToIdConverter.json(Registries.elementsDirPath(key));
            Map<ResourceLocation, Resource> found = files.listMatchingResources(local);
            List<ResourceLocation> ids = new ArrayList<>();
            for (ResourceLocation file : new TreeMap<>(found).keySet()) {
                ResourceLocation id = files.fileToId(file);
                if (!VANILLA.equals(id.getNamespace()) && !sent.contains(id)) {
                    ids.add(id);
                }
            }
            if (!ids.isEmpty()) {
                out.put(key, ids);
            }
        }
        return out;
    }

    /** サーバの一覧の写しの後ろに、外したもの以外の足す項目を中身なしで並べる。足した項目のファイルを {@code extraFiles} に書く。 */
    static Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> augment(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> extras, Set<ResourceKey<?>> dropped,
            Map<ResourceLocation, ResourceKey<?>> extraFiles) {
        Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> out = new HashMap<>();
        elements.forEach((key, list) -> out.put(key, new ArrayList<>(list)));
        extras.forEach((registry, ids) -> {
            FileToIdConverter files = FileToIdConverter.json(Registries.elementsDirPath(registry));
            for (ResourceLocation id : ids) {
                ResourceKey<?> key = ResourceKey.create(castRegistry(registry), id);
                if (dropped.contains(key)) {
                    continue;
                }
                out.computeIfAbsent(registry, k -> new ArrayList<>())
                        .add(new RegistrySynchronization.PackedRegistryEntry(id, Optional.empty()));
                extraFiles.put(files.idToFile(id), key);
            }
        });
        return out;
    }

    @SuppressWarnings("unchecked")
    private static ResourceKey<? extends Registry<Object>> castRegistry(ResourceKey<? extends Registry<?>> registry) {
        return (ResourceKey<? extends Registry<Object>>) registry;
    }

    /**
     * 中身を読み解く部品を包み、足した項目が読めなかったことを書き留める。足した項目は、手元から読んだ直後に読み解かれる
     * ({@code RegistryDataLoader#loadElementFromResource})ので、手元から出した項目({@link Recorder#served})を、次の読み解きの
     * 対象と見る。登録が違えば見ない(前の登録で条件により読み解かれなかった項目を、次の登録の失敗のせいにしない)。
     */
    private static <T> RegistryDataLoader.RegistryData<T> recording(RegistryDataLoader.RegistryData<T> data, Recorder recorder) {
        Codec<T> inner = data.elementCodec();
        Decoder<T> decoder = new Decoder<>() {
            @Override
            public <I> DataResult<Pair<T, I>> decode(DynamicOps<I> ops, I input) {
                ResourceKey<?> current = recorder.take(data.key());
                try {
                    DataResult<Pair<T, I>> result = inner.decode(ops, input);
                    if (current != null && result.isError()) {
                        recorder.failed(current);
                    }
                    return result;
                } catch (RuntimeException e) {
                    if (current != null) {
                        recorder.failed(current);
                    }
                    throw e;
                }
            }
        };
        return new RegistryDataLoader.RegistryData<>(data.key(), Codec.of(inner, decoder), data.requiredNonEmpty(),
                data.registryBuilderConsumer());
    }

    /** 1 回の読み込みで、手元から出した項目と、読めなかった項目。 */
    private static final class Recorder {
        private final Set<ResourceKey<?>> unfinished = new LinkedHashSet<>();
        private final Set<ResourceKey<?>> failed = new LinkedHashSet<>();
        @Nullable
        private ResourceKey<?> current;

        void served(ResourceKey<?> key) {
            current = key;
            unfinished.add(key);
        }

        /** 今の読み解きの対象(同じ登録の、手元から出した項目)。取ったら消す。 */
        @Nullable
        ResourceKey<?> take(ResourceKey<? extends Registry<?>> registry) {
            ResourceKey<?> key = current;
            current = null;
            if (key == null || !key.isFor(registry)) {
                return null;
            }
            unfinished.remove(key);
            return key;
        }

        void failed(ResourceKey<?> key) {
            failed.add(key);
        }

        /** 読めなかった項目と、手元から出したが読み解きまで届かなかった項目(中身が JSON として読めないなど)。 */
        Set<ResourceKey<?>> failedOrUnfinished() {
            Set<ResourceKey<?>> out = new LinkedHashSet<>(failed);
            out.addAll(unfinished);
            return out;
        }
    }

    /** 足した項目(条件で読み飛ばされたものは数えない)を、登録ごとの件数で 1 行に出す。 */
    private static void logLoaded(RegistryAccess loaded, Collection<ResourceKey<?>> tried, Session session,
            List<ResourceKey<?>> notAdded, long start) {
        List<ResourceKey<?>> added = tried.stream()
                .filter(k -> loaded.registry(k.registryKey()).map(r -> r.containsKey(k.location())).orElse(false))
                .toList();
        Map<String, Long> byRegistry = added.stream().collect(Collectors.groupingBy(
                k -> k.registry().toString(), TreeMap::new, Collectors.counting()));
        // 足せなかった登録: Mod の項目を 1 件も足せなかった登録(受入では、ここに enchantment が出ないことを見る)
        List<ResourceKey<?>> missing = new ArrayList<>(notAdded);
        missing.addAll(session.untried);
        String skipped = missing.stream().map(k -> k.registry().toString()).filter(r -> !byRegistry.containsKey(r))
                .distinct().collect(Collectors.joining(", "));
        LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバの登録に、手元の Mod の項目を {} 件足した"
                        + "({})。読めずに外した: {}。通らずに外した: {}。回数の上限で試せなかった: {}。"
                        + "足さない biome を指すので後に回した: {} 件。足せなかった登録: {}。読み込み {} 回、{} ms",
                added.size(), byRegistry, sample(session.dropped), sample(notAdded), sample(session.untried),
                session.deferred, skipped.isEmpty() ? "無し" : skipped, session.loads,
                (System.nanoTime() - start) / 1_000_000);
    }

    private static String sample(Collection<ResourceKey<?>> keys) {
        if (keys.isEmpty()) {
            return "0 件";
        }
        return keys.size() + " 件(" + keys.stream().limit(8).map(k -> k.registry().getPath() + " " + k.location())
                .collect(Collectors.joining(", ")) + (keys.size() > 8 ? ", …" : "") + ")";
    }
}
