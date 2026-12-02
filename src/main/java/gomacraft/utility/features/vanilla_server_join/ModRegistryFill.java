package gomacraft.utility.features.vanilla_server_join;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import gomacraft.utility.GomacraftUtility;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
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
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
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
 *   <li>読めない項目は外して読み直し、それでも通らなければ登録ごとに足して通る登録だけを残す({@link #load})。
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
     * 置き場)を全部選んで開く。閉じるのは呼び手。
     */
    public static CloseableResourceManager openLocalData() {
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        repository.reload();
        repository.setSelected(repository.getAvailableIds());
        return new MultiPackResourceManager(PackType.SERVER_DATA, repository.openAllSelected());
    }

    /** 手元の Mod のデータを開いて {@link #load} を回し、閉じる。 */
    @Nullable
    public static RegistryAccess.Frozen loadWithLocalData(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries, Loader loader) {
        long start = System.nanoTime();
        try (CloseableResourceManager local = openLocalData()) {
            return load(elements, provider, registries, local, loader, start);
        }
    }

    /**
     * サーバの一覧({@code elements})に手元の Mod の項目を足して読む。足すものが無い・どう足しても読めないときは {@code null}
     * (呼び手が元の読み込みを回す)。{@code loader} の例外は受ける(元の読み込みの例外は、呼び手が元のとおり出す)。
     *
     * <p>順に狭める:
     * <ol>
     *   <li>全部の登録の項目を足して読む。読めなかった項目(読み解けない・JSON でない)は外して読み直す。</li>
     *   <li>それでも通らない(外す項目を名指しできない —— 足した項目が、読み込みに無い項目を id で直に指していて、
     *       登録を固める所で落ちるなど)ときは、登録ごとに 1 つずつ足して、通る登録だけを残す(登録の並びの順。後の登録を
     *       指す登録のために、外れた登録をもう一周試す)。</li>
     * </ol>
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
        Set<ResourceKey<?>> dropped = new LinkedHashSet<>();
        Attempt all = attempt(elements, provider, registries, local, loader, extras, dropped);
        if (all.loaded() != null) {
            logLoaded(all.loaded(), all.tried(), dropped, List.of(), start);
            return all.loaded();
        }
        LOGGER.warn("gomacraft_utility: vanilla_server_join: Mod の登録の項目を全部足すと読み込みが通らないので、登録ごとに"
                + "試す({})", all.error());
        Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> accepted = new HashMap<>();
        List<ResourceKey<? extends Registry<?>>> pending = new ArrayList<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            if (extras.containsKey(data.key())) {
                pending.add(data.key());
            }
        }
        Attempt last = null;
        for (int pass = 0; pass < 2 && !pending.isEmpty(); pass++) {
            List<ResourceKey<? extends Registry<?>>> rejected = new ArrayList<>();
            for (ResourceKey<? extends Registry<?>> registry : pending) {
                Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> candidate = new HashMap<>(accepted);
                candidate.put(registry, extras.get(registry));
                Attempt one = attempt(elements, provider, registries, local, loader, candidate, dropped);
                if (one.loaded() != null) {
                    accepted = candidate;
                    last = one;
                } else {
                    rejected.add(registry);
                }
            }
            if (rejected.size() == pending.size()) {
                break;
            }
            pending = rejected;
        }
        if (last == null) {
            LOGGER.warn("gomacraft_utility: vanilla_server_join: どの登録に Mod の項目を足しても読み込みが通らないので、"
                    + "足さずに読む(外した項目 {} 件)", dropped.size());
            return null;
        }
        logLoaded(last.loaded(), last.tried(), dropped, pending, start);
        return last.loaded();
    }

    /** 1 回の試し(足した形で読めたもの、試した項目、読めなかったときの理由)。 */
    private record Attempt(@Nullable RegistryAccess.Frozen loaded, Collection<ResourceKey<?>> tried, String error) {
    }

    /** {@code extras} を足して読む。読めなかった項目を外して、外す項目が増える間だけ読み直す({@code dropped} に書き足す)。 */
    private static Attempt attempt(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            ResourceProvider provider, List<RegistryDataLoader.RegistryData<?>> registries, ResourceManager local,
            Loader loader, Map<ResourceKey<? extends Registry<?>>, List<ResourceLocation>> extras,
            Set<ResourceKey<?>> dropped) {
        String error = "";
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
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
    private static void logLoaded(RegistryAccess loaded, Collection<ResourceKey<?>> tried, Set<ResourceKey<?>> dropped,
            List<ResourceKey<? extends Registry<?>>> skippedRegistries, long start) {
        List<ResourceKey<?>> added = tried.stream()
                .filter(k -> loaded.registry(k.registryKey()).map(r -> r.containsKey(k.location())).orElse(false))
                .toList();
        Map<String, Long> byRegistry = added.stream().collect(Collectors.groupingBy(
                k -> k.registry().getPath(), TreeMap::new, Collectors.counting()));
        String dropSample = dropped.stream().limit(8).map(k -> k.registry().getPath() + " " + k.location())
                .collect(Collectors.joining(", "));
        String skipped = skippedRegistries.stream().map(k -> k.location().toString()).collect(Collectors.joining(", "));
        LOGGER.info("gomacraft_utility: vanilla_server_join: NeoForge でないサーバの登録に、手元の Mod の項目を {} 件足した"
                        + "({})。読めずに外した: {} 件{}。足せなかった登録: {}。{} ms",
                added.size(), byRegistry, dropped.size(), dropped.isEmpty() ? "" : "(" + dropSample
                        + (dropped.size() > 8 ? ", …" : "") + ")",
                skipped.isEmpty() ? "無し" : skipped, (System.nanoTime() - start) / 1_000_000);
    }
}
