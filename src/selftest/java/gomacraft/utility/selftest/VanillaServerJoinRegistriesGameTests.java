package gomacraft.utility.selftest;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.ModRegistryFill;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 機能 {@code vanilla_server_join} の、登録の補い方({@link ModRegistryFill})の自己検査(配る jar には入らない)。
 * クライアントの接続は CI で作れないので、素のサーバが送る一覧(バニラの項目だけ、サーバの番号の順、中身は既知のパック)を
 * このサーバの登録から作り、クライアントと同じ読み込み({@code RegistryDataLoader} の network の読み込み)へ通す。
 *
 * <p>手元の Mod の項目として、自己検査のデータ({@code data/gomacraft_utility/} の {@code enchantment}・
 * {@code worldgen/biome}・{@code wolf_variant} の {@code selftest_probe.json}。wolf_variant の {@code selftest_probe} は、
 * 足さない biome を id で直に指す。同じ登録に通る {@code selftest_probe_ok_a}・{@code _b} を並べる)と、わざと読めない
 * 項目(この試験の中だけで足す)を使う。
 */
@GameTestHolder(GomacraftUtility.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VanillaServerJoinRegistriesGameTests {
    private static final ResourceLocation PROBE = ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "selftest_probe");
    private static final ResourceLocation PROBE_OK_A =
            ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "selftest_probe_ok_a");
    private static final ResourceLocation PROBE_OK_B =
            ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "selftest_probe_ok_b");
    private static final ResourceLocation UNREADABLE =
            ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "selftest_unreadable");
    private static final ResourceLocation UNREADABLE_FILE =
            ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "enchantment/selftest_unreadable.json");

    private VanillaServerJoinRegistriesGameTests() {
    }

    @GameTest(template = "empty")
    public static void modEntriesAreAppendedAfterTheServerEntries(GameTestHelper helper) {
        List<RegistryDataLoader.RegistryData<?>> registries = RegistryDataLoader.SYNCHRONIZED_REGISTRIES;
        RegistryAccess server = helper.getLevel().registryAccess();
        // 素のサーバが送る一覧: バニラの項目だけを、サーバの番号の順に、中身なし(既知のパックから読む形)で
        Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements = new HashMap<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            server.registry(data.key()).ifPresent(registry -> elements.put(data.key(), vanillaOnly(registry)));
        }
        RegistryAccess staticAccess = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        RegistryAccess.Frozen loaded;
        try (CloseableResourceManager vanilla = open(List.of("vanilla"));
                CloseableResourceManager mods = ModRegistryFill.openLocalData()) {
            ResourceManager local = withUnreadableEnchantment(mods);
            loaded = ModRegistryFill.load(elements, vanilla, registries, local,
                    (e, p, r) -> RegistryDataLoader.load(e, p, staticAccess, r), System.nanoTime());
        }
        helper.assertTrue(loaded != null, "足して読めなかった(null)");

        // 手元の Mod の項目が在る
        Registry<?> enchantments = loaded.registryOrThrow(Registries.ENCHANTMENT);
        helper.assertTrue(enchantments.containsKey(PROBE), "手元の Mod のエンチャント " + PROBE + " が無い");
        // 読めない項目は外れて、読み込みは通る
        helper.assertTrue(!enchantments.containsKey(UNREADABLE), "読めない項目 " + UNREADABLE + " が入っている");
        // サーバの項目の番号は、サーバの送った順のまま(足したものは後ろ)
        for (Map.Entry<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> e : elements.entrySet()) {
            Registry<?> registry = loaded.registryOrThrow(e.getKey());
            List<RegistrySynchronization.PackedRegistryEntry> sent = e.getValue();
            for (int i = 0; i < sent.size(); i++) {
                int id = idOf(registry, sent.get(i).id());
                helper.assertTrue(id == i, e.getKey().location() + " の " + sent.get(i).id() + " の番号が " + id + "(サーバでは " + i + ")");
            }
        }
        helper.assertTrue(idOf(enchantments, PROBE) >= elements.get(Registries.ENCHANTMENT).size(),
                "足した項目がサーバの項目より前に在る");
        // 足さない biome を id で直に指す項目(登録を固める所で落ちる —— 名指しで外せない)は、その 1 件だけを外し、
        // 同じ登録のほかの項目は残す(1 件で、その登録の Mod の項目が全部消えないこと)
        helper.assertTrue(server.registryOrThrow(Registries.WOLF_VARIANT).containsKey(PROBE), "前提: 自己検査の wolf_variant が無い");
        helper.assertTrue(!loaded.registryOrThrow(Registries.WOLF_VARIANT).containsKey(PROBE),
                "足さない biome を指す wolf_variant " + PROBE + " が入っている");
        for (ResourceLocation ok : List.of(PROBE_OK_A, PROBE_OK_B)) {
            helper.assertTrue(server.registryOrThrow(Registries.WOLF_VARIANT).containsKey(ok), "前提: 自己検査の wolf_variant " + ok + " が無い");
            helper.assertTrue(loaded.registryOrThrow(Registries.WOLF_VARIANT).containsKey(ok),
                    "同じ登録の通る wolf_variant " + ok + " まで外れた");
        }
        // biome は足さない(このサーバには自己検査の Mod の biome が在る)
        helper.assertTrue(server.registryOrThrow(Registries.BIOME).containsKey(PROBE), "前提: 自己検査の biome が無い");
        helper.assertTrue(loaded.registryOrThrow(Registries.BIOME).keySet().stream()
                        .allMatch(id -> "minecraft".equals(id.getNamespace())),
                "biome に Mod の項目が足された");
        helper.succeed();
    }

    private static <T> List<RegistrySynchronization.PackedRegistryEntry> vanillaOnly(Registry<T> registry) {
        List<RegistrySynchronization.PackedRegistryEntry> out = new ArrayList<>();
        for (int i = 0; i < registry.size(); i++) {
            ResourceLocation id = registry.getKey(registry.byId(i));
            if (id != null && "minecraft".equals(id.getNamespace())) {
                out.add(new RegistrySynchronization.PackedRegistryEntry(id, Optional.empty()));
            }
        }
        return out;
    }

    private static <T> int idOf(Registry<T> registry, ResourceLocation id) {
        T value = registry.get(id);
        return value == null ? -1 : registry.getId(value);
    }

    private static CloseableResourceManager open(List<String> packs) {
        PackRepository repository = ServerPacksSource.createVanillaTrustedRepository();
        repository.reload();
        repository.setSelected(packs);
        return new MultiPackResourceManager(PackType.SERVER_DATA, repository.openAllSelected());
    }

    /** 手元のデータに、JSON として読めないエンチャントを 1 つ足して見せる(読めない項目を外すことの確かめ)。 */
    private static ResourceManager withUnreadableEnchantment(ResourceManager base) {
        PackResources pack = base.listPacks().findFirst().orElseThrow();
        Resource unreadable = new Resource(pack,
                () -> new ByteArrayInputStream("{ not json".getBytes(StandardCharsets.UTF_8)));
        return new ResourceManager() {
            @Override
            public Set<String> getNamespaces() {
                return base.getNamespaces();
            }

            @Override
            public List<Resource> getResourceStack(ResourceLocation location) {
                return UNREADABLE_FILE.equals(location) ? List.of(unreadable) : base.getResourceStack(location);
            }

            @Override
            public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
                Map<ResourceLocation, Resource> out = new HashMap<>(base.listResources(path, filter));
                if (UNREADABLE_FILE.getPath().startsWith(path + "/") && filter.test(UNREADABLE_FILE)) {
                    out.put(UNREADABLE_FILE, unreadable);
                }
                return out;
            }

            @Override
            public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
                return base.listResourceStacks(path, filter);
            }

            @Override
            public Stream<PackResources> listPacks() {
                return base.listPacks();
            }

            @Override
            public Optional<Resource> getResource(ResourceLocation location) {
                return UNREADABLE_FILE.equals(location) ? Optional.of(unreadable) : base.getResource(location);
            }
        };
    }
}
