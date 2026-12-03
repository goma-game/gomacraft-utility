package gomacraft.utility.selftest;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.features.vanilla_server_join.ModRegistryFill;
import gomacraft.utility.features.vanilla_server_join.ModRegistryTags;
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
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.animal.WolfVariant;
import net.minecraft.world.item.enchantment.Enchantment;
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
            ResourceManager local = withExtraFiles(mods, Map.of(UNREADABLE_FILE, "{ not json"));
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

    /**
     * 前の登録(wolf_variant)に通らない項目が多くても、並びで後ろの登録(enchantment)の Mod の項目が足されること(#158)。
     * 同じ登録の通る項目({@code selftest_probe_ok_a}・{@code _b})も足されること。
     *
     * <p>通らない項目は 2 種類を足す。足さない biome(自己検査の biome)を id で指すもの 12 件は、先に分けて後に回す側が
     * 受け持つ(後に回さずに二分すると、通る項目に届く前に回数を使い切り、{@code _ok_a}・{@code _b} が落ちる —— 手元で
     * 確かめた)。どこにも無い biome を指すもの 6 件は名指しで外せず、通らない登録の二分が受け持つ(直す前の、登録を
     * 1 つずつ深く二分する形では、並びで後ろの enchantment が試されずに落ちる —— 手元で確かめた)。
     *
     * <p>⚠ 見ていないこと: 登録を半分ずつまとめて試す狭め方だけを、登録を 1 つずつ試す形に戻しても、この試験は落ちない
     * (この場面の登録の数では、回数が足りる)。その狭め方が減らすのは、登録の多いパックでの読み込みの回数。
     */
    @GameTest(template = "empty")
    public static void laterRegistriesSurviveManyFailingEntries(GameTestHelper helper) {
        List<RegistryDataLoader.RegistryData<?>> registries = RegistryDataLoader.SYNCHRONIZED_REGISTRIES;
        RegistryAccess server = helper.getLevel().registryAccess();
        Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements = new HashMap<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            server.registry(data.key()).ifPresent(registry -> elements.put(data.key(), vanillaOnly(registry)));
        }
        Map<ResourceLocation, String> bad = new HashMap<>();
        for (int i = 0; i < 12; i++) {
            bad.put(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID,
                    String.format("wolf_variant/selftest_skipped_biome_%02d.json", i)), wolfVariant(PROBE.toString()));
        }
        for (int i = 0; i < 6; i++) {
            bad.put(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID,
                    String.format("wolf_variant/selftest_absent_biome_%02d.json", i)),
                    wolfVariant(GomacraftUtility.MOD_ID + ":selftest_absent"));
        }
        RegistryAccess staticAccess = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        RegistryAccess.Frozen loaded;
        try (CloseableResourceManager vanilla = open(List.of("vanilla"));
                CloseableResourceManager mods = ModRegistryFill.openLocalData()) {
            loaded = ModRegistryFill.load(elements, vanilla, registries, withExtraFiles(mods, bad),
                    (e, p, r) -> RegistryDataLoader.load(e, p, staticAccess, r), System.nanoTime());
        }
        helper.assertTrue(loaded != null, "足して読めなかった(null)");
        helper.assertTrue(registries.indexOf(registryData(registries, Registries.WOLF_VARIANT))
                        < registries.indexOf(registryData(registries, Registries.ENCHANTMENT)),
                "前提: wolf_variant が enchantment より前に読まれる");
        helper.assertTrue(loaded.registryOrThrow(Registries.ENCHANTMENT).containsKey(PROBE),
                "前の登録の通らない項目のせいで、後ろの登録の Mod のエンチャント " + PROBE + " が足されなかった");
        for (ResourceLocation ok : List.of(PROBE_OK_A, PROBE_OK_B)) {
            helper.assertTrue(loaded.registryOrThrow(Registries.WOLF_VARIANT).containsKey(ok),
                    "同じ登録の通る wolf_variant " + ok + " まで外れた");
        }
        for (ResourceLocation file : bad.keySet()) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(file.getNamespace(),
                    file.getPath().substring("wolf_variant/".length(), file.getPath().length() - ".json".length()));
            helper.assertTrue(!loaded.registryOrThrow(Registries.WOLF_VARIANT).containsKey(id), "通らない項目 " + id + " が入っている");
        }
        helper.succeed();
    }

    /**
     * サーバが送らなかった登録(ここでは wolf_variant を送らない形にする。Mod の項目だけで出来る)に、手元のタグが付くこと
     * (#164)。項目の無い id を指す要素は外れてタグは残り、{@code #} の先も解け、サーバが送った同じ key のタグは上書き
     * しない(中身の無いまま作られていたタグには付ける)。サーバが送った登録(enchantment)には付けない。タグのファイルは合成で見せる(本物のデータに置くと、この
     * サーバ自身のタグの読み込みが、項目の無い id でエラーを出す)。
     */
    @GameTest(template = "empty")
    public static void modRegistryTagsAreBoundWhereTheServerSentNothing(GameTestHelper helper) {
        List<RegistryDataLoader.RegistryData<?>> registries = RegistryDataLoader.SYNCHRONIZED_REGISTRIES;
        RegistryAccess server = helper.getLevel().registryAccess();
        Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements = new HashMap<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            if (!data.key().equals(Registries.WOLF_VARIANT)) {
                server.registry(data.key()).ifPresent(registry -> elements.put(data.key(), vanillaOnly(registry)));
            }
        }
        String ns = GomacraftUtility.MOD_ID;
        Map<ResourceLocation, String> tags = Map.of(
                file("tags/wolf_variant/selftest_start.json"),
                values("\"" + PROBE_OK_A + "\"", "\"" + ns + ":selftest_absent\""),
                file("tags/wolf_variant/selftest_all.json"),
                values("\"#" + ns + ":selftest_start\"", "\"" + PROBE_OK_B + "\"", "\"#" + ns + ":selftest_absent_tag\""),
                file("tags/wolf_variant/selftest_server.json"), values("\"" + PROBE_OK_A + "\""),
                file("tags/enchantment/selftest_not_bound.json"), values("\"" + PROBE + "\""));
        RegistryAccess staticAccess = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        try (CloseableResourceManager vanilla = open(List.of("vanilla"));
                CloseableResourceManager mods = ModRegistryFill.openLocalData()) {
            ResourceManager local = withExtraFiles(mods, tags);
            RegistryAccess.Frozen loaded = ModRegistryFill.load(elements, vanilla, registries, local,
                    (e, p, r) -> RegistryDataLoader.load(e, p, staticAccess, r), System.nanoTime());
            helper.assertTrue(loaded != null, "足して読めなかった(null)");
            Registry<WolfVariant> wolves = loaded.registryOrThrow(Registries.WOLF_VARIANT);
            helper.assertTrue(wolves.containsKey(PROBE_OK_A) && wolves.containsKey(PROBE_OK_B),
                    "前提: 送らなかった wolf_variant に Mod の項目が足されていない");
            // サーバが同じ key のタグを送っていた形(上書きしないこと)
            wolves.bindTags(Map.of(wolfTag("selftest_server"),
                    List.of(wolves.getHolderOrThrow(ResourceKey.create(Registries.WOLF_VARIANT, PROBE_OK_B)))));
            // 登録の読み込みが、項目から # で指されたタグを中身の無いまま作った形(これには付けること)
            wolves.getOrCreateTag(wolfTag("selftest_start"));

            ModRegistryTags.bind(ModRegistryTags.collect(elements, registries, loaded, local));

            helper.assertTrue(List.of(PROBE_OK_A).equals(ModRegistryTags.contents(wolves, wolfTag("selftest_start"))),
                    "selftest_start が [ok_a] でない(項目の無い id で外れた?): " + ModRegistryTags.contents(wolves, wolfTag("selftest_start")));
            List<ResourceLocation> all = ModRegistryTags.contents(wolves, wolfTag("selftest_all"));
            helper.assertTrue(all != null && all.size() == 2 && all.containsAll(List.of(PROBE_OK_A, PROBE_OK_B)),
                    "selftest_all が # の先を解いた [ok_a, ok_b] でない: " + all);
            helper.assertTrue(List.of(PROBE_OK_B).equals(ModRegistryTags.contents(wolves, wolfTag("selftest_server"))),
                    "サーバが送った selftest_server を手元のタグで上書きした: " + ModRegistryTags.contents(wolves, wolfTag("selftest_server")));
            Registry<Enchantment> enchantments = loaded.registryOrThrow(Registries.ENCHANTMENT);
            helper.assertTrue(ModRegistryTags.contents(enchantments,
                            TagKey.create(Registries.ENCHANTMENT, ResourceLocation.fromNamespaceAndPath(ns, "selftest_not_bound"))) == null,
                    "サーバが送った登録(enchantment)に手元のタグを付けた");
        }
        helper.succeed();
    }

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, path);
    }

    private static String values(String... entries) {
        return "{\"values\": [" + String.join(", ", entries) + "]}";
    }

    private static TagKey<WolfVariant> wolfTag(String path) {
        return TagKey.create(Registries.WOLF_VARIANT, ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, path));
    }

    private static RegistryDataLoader.RegistryData<?> registryData(List<RegistryDataLoader.RegistryData<?>> registries,
            ResourceKey<? extends Registry<?>> key) {
        return registries.stream().filter(d -> d.key().equals(key)).findFirst().orElseThrow();
    }

    private static String wolfVariant(String biome) {
        return "{\"wild_texture\": \"minecraft:entity/wolf/wolf\", \"tame_texture\": \"minecraft:entity/wolf/wolf_tame\", "
                + "\"angry_texture\": \"minecraft:entity/wolf/wolf_angry\", \"biomes\": \"" + biome + "\"}";
    }

    /**
     * 手元のデータに、合成のファイルを足して見せる(本物のデータに置くと、このサーバ自身の読み込みが通らなくなるものを、
     * 補いの読み込みにだけ見せる)。
     */
    private static ResourceManager withExtraFiles(ResourceManager base, Map<ResourceLocation, String> files) {
        PackResources pack = base.listPacks().findFirst().orElseThrow();
        Map<ResourceLocation, Resource> extra = new HashMap<>();
        files.forEach((file, text) -> extra.put(file,
                new Resource(pack, () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)))));
        return new ResourceManager() {
            @Override
            public Set<String> getNamespaces() {
                return base.getNamespaces();
            }

            @Override
            public List<Resource> getResourceStack(ResourceLocation location) {
                Resource r = extra.get(location);
                return r != null ? List.of(r) : base.getResourceStack(location);
            }

            @Override
            public Map<ResourceLocation, Resource> listResources(String path, Predicate<ResourceLocation> filter) {
                Map<ResourceLocation, Resource> out = new HashMap<>(base.listResources(path, filter));
                extra.forEach((file, r) -> {
                    if (file.getPath().startsWith(path + "/") && filter.test(file)) {
                        out.put(file, r);
                    }
                });
                return out;
            }

            @Override
            public Map<ResourceLocation, List<Resource>> listResourceStacks(String path, Predicate<ResourceLocation> filter) {
                Map<ResourceLocation, List<Resource>> out = new HashMap<>(base.listResourceStacks(path, filter));
                extra.forEach((file, r) -> {
                    if (file.getPath().startsWith(path + "/") && filter.test(file)) {
                        out.put(file, List.of(r));
                    }
                });
                return out;
            }

            @Override
            public Stream<PackResources> listPacks() {
                return base.listPacks();
            }

            @Override
            public Optional<Resource> getResource(ResourceLocation location) {
                Resource r = extra.get(location);
                return r != null ? Optional.of(r) : base.getResource(location);
            }
        };
    }
}
